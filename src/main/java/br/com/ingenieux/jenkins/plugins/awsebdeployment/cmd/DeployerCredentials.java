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

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.AwsSessionCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;

import java.io.Serializable;

/**
 * Snapshot of AWS credentials taken on the controller so they can travel to the agent running the
 * deployment (the AWS SDK credential classes are not Serializable).
 *
 * <p>The session token is kept, so credentials that assume an IAM role keep working. Being a snapshot,
 * it is not refreshed: a deployment that outlives the session fails.
 */
public final class DeployerCredentials implements Serializable {
    private static final long serialVersionUID = 1L;

    private final String accessKeyId;

    private final String secretKey;

    private final String sessionToken;

    private DeployerCredentials(String accessKeyId, String secretKey, String sessionToken) {
        this.accessKeyId = accessKeyId;
        this.secretKey = secretKey;
        this.sessionToken = sessionToken;
    }

    public static DeployerCredentials from(AwsCredentials credentials) {
        String sessionToken = null;

        if (credentials instanceof AwsSessionCredentials) {
            sessionToken = ((AwsSessionCredentials) credentials).sessionToken();
        }

        return new DeployerCredentials(credentials.accessKeyId(), credentials.secretAccessKey(), sessionToken);
    }

    public AwsCredentialsProvider toProvider() {
        if (null != sessionToken) {
            return StaticCredentialsProvider.create(AwsSessionCredentials.create(accessKeyId, secretKey, sessionToken));
        }

        return StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKeyId, secretKey));
    }

    /**
     * Never prints the secrets, whoever logs this object
     */
    @Override
    public String toString() {
        return "DeployerCredentials(accessKeyId=" + accessKeyId + ")";
    }
}
