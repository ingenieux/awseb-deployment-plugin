/*
 * Copyright 2011 ingenieux Labs
 *
 *    Licensed under the Apache License, Version 2.0 (the "License");
 *    you may not use this file except in compliance with the License.
 *    You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
 *
 *    Unless required by applicable law or agreed to in writing, software
 *    distributed under the License is distributed on an "AS IS" BASIS,
 *    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *    See the License for the specific language governing permissions and
 *    limitations under the License.
 */

package br.com.ingenieux.jenkins.plugins.awsebdeployment.cmd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import br.com.ingenieux.jenkins.plugins.awsebdeployment.AWSEBDeploymentConfig;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentials;
import software.amazon.awssdk.auth.credentials.AwsSessionCredentials;

/** Plain JUnit on purpose: this is what runs on an agent, with no Jenkins instance around */
class DeployerCredentialsTest {

    private static DeployerCredentials roundTrip(DeployerCredentials credentials) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(credentials);
        }

        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            return (DeployerCredentials) in.readObject();
        }
    }

    @Test
    void staticKeysSurviveSerialization() throws Exception {
        AwsCredentials credentials = roundTrip(DeployerCredentials.from(AwsBasicCredentials.create("AKIA", "secret")))
                .toProvider().resolveCredentials();

        assertEquals("AKIA", credentials.accessKeyId());
        assertEquals("secret", credentials.secretAccessKey());
        assertFalse(credentials instanceof AwsSessionCredentials);
    }

    /** Credentials that assume a role carry a session token: dropping it makes every call fail (#78) */
    @Test
    void sessionTokenSurvivesSerialization() throws Exception {
        AwsCredentials credentials =
                roundTrip(DeployerCredentials.from(AwsSessionCredentials.create("ASIA", "secret", "token")))
                        .toProvider().resolveCredentials();

        assertEquals("token", assertInstanceOf(AwsSessionCredentials.class, credentials).sessionToken());
    }

    @Test
    void toStringHidesSecrets() {
        String text = DeployerCredentials.from(AwsSessionCredentials.create("ASIA", "hunter2", "tok3n")).toString();

        assertFalse(text.contains("hunter2"), text);
        assertFalse(text.contains("tok3n"), text);
    }

    @Test
    void initAwsBuildsClientsWithoutJenkins() throws Exception {
        AWSEBDeploymentConfig config = AWSEBDeploymentConfig.builder().awsRegion("eu-west-1").build();
        DeployerContext context = new DeployerContext(config, null, null,
                DeployerCredentials.from(AwsBasicCredentials.create("AKIA", "secret")));
        context.setLogger(System.out);

        DeployerCommand.InitAWS command = new DeployerCommand.InitAWS();
        command.setDeployerContext(context);

        assertFalse(command.perform());
        assertNotNull(context.getS3());
        assertNotNull(context.getAwseb());
        command.release();
    }
}
