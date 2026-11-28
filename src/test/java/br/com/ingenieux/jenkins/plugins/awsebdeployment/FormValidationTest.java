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

package br.com.ingenieux.jenkins.plugins.awsebdeployment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.ingenieux.jenkins.plugins.awsebdeployment.cmd.FakeBeanstalk;
import hudson.util.FormValidation;
import hudson.util.FormValidation.Kind;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.Bucket;
import software.amazon.awssdk.services.s3.model.ListBucketsRequest;
import software.amazon.awssdk.services.s3.model.ListBucketsResponse;

/** The form checks, without Jenkins and without AWS */
class FormValidationTest {

    private final AWSEBDeploymentBuilder.DescriptorImpl descriptor = new AWSEBDeploymentBuilder.DescriptorImpl();

    private final FakeBeanstalk awseb = new FakeBeanstalk();

    private static String text(FormValidation validation) {
        return validation.getMessage();
    }

    @Test
    void parametersSkipValidation() {
        assertEquals(Kind.WARNING, descriptor.doCheckAwsRegion("${REGION}").kind);
        assertEquals(Kind.WARNING, descriptor.doCheckApplicationName("${APP}").kind);
        assertEquals(Kind.WARNING, descriptor.doCheckEnvironmentName("${ENV}", false).kind);
    }

    @Test
    void applicationName() {
        assertEquals(Kind.OK, descriptor.doCheckApplicationName("my-app").kind);
        assertEquals(Kind.ERROR, descriptor.doCheckApplicationName("").kind);
        assertEquals(Kind.ERROR, descriptor.doCheckApplicationName(null).kind);
        assertEquals(Kind.ERROR, descriptor.doCheckApplicationName("a".repeat(101)).kind);
    }

    @Test
    void environmentName() {
        assertEquals(Kind.OK, descriptor.doCheckEnvironmentName("my-env", false).kind);
        assertEquals(Kind.OK, descriptor.doCheckEnvironmentName("env-a, env-b", false).kind);
        assertEquals(Kind.OK, descriptor.doCheckEnvironmentName("", true).kind);
        assertEquals(Kind.ERROR, descriptor.doCheckEnvironmentName("", false).kind);
        assertEquals(Kind.ERROR, descriptor.doCheckEnvironmentName("my-env-", false).kind);
        assertEquals(Kind.ERROR, descriptor.doCheckEnvironmentName("env-a,env-b-", false).kind);
        assertEquals(Kind.ERROR, descriptor.doCheckEnvironmentName("1env", false).kind);
    }

    @Test
    void describeAccountCountsBucketsAndApplications() {
        awseb.applications.add("app-a");
        awseb.applications.add("app-b");

        S3Client s3 = new S3Client() {
            @Override
            public String serviceName() {
                return "s3";
            }

            @Override
            public void close() {
            }

            @Override
            public ListBucketsResponse listBuckets(ListBucketsRequest request) {
                return ListBucketsResponse.builder()
                        .buckets(Bucket.builder().name("one").build(), Bucket.builder().name("two").build())
                        .build();
            }
        };

        FormValidation result = AWSEBDeploymentBuilder.DescriptorImpl.describeAccount(s3, awseb);

        assertEquals(Kind.OK, result.kind);
        assertTrue(text(result).contains("2 buckets"), text(result));
        assertTrue(text(result).contains("2 applications found (app-a, app-b)"), text(result));
    }

    @Test
    void findEnvironmentsWantsEveryOne() {
        awseb.add("e-1", "env-a", "v1");
        awseb.add("e-2", "env-b", "v1");

        FormValidation both = AWSEBDeploymentBuilder.DescriptorImpl.findEnvironments(awseb, "my-app", "env-a, env-b");
        assertEquals(Kind.OK, both.kind);
        assertTrue(text(both).contains("e-1, e-2"), text(both));

        FormValidation partial = AWSEBDeploymentBuilder.DescriptorImpl.findEnvironments(awseb, "my-app", "env-a,env-c");
        assertEquals(Kind.ERROR, partial.kind);
        assertTrue(text(partial).contains("Found 1 of 2"), text(partial));
    }
}
