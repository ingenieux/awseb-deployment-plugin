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

import org.junit.jupiter.api.Test;

class AWSEBDeploymentConfigTest {

    /** A replacer that only tags what it was asked to expand */
    private static class TaggingReplacer extends Utils.Replacer {
        TaggingReplacer() {
            super(null, null, null);
        }

        @Override
        public String r(String value) {
            return null == value ? null : "[" + value + "]";
        }
    }

    @Test
    void replacedCopyExpandsTextFieldsAndKeepsEverythingElse() throws Exception {
        AWSEBDeploymentConfig config = AWSEBDeploymentConfig.builder()
                .credentialId("cred").awsRegion("region").applicationName("app").environmentName("env")
                .bucketName("bucket").keyPrefix("prefix").versionLabelFormat("label")
                .versionDescriptionFormat("description").rootObject("root").includes("inc").excludes("exc")
                .zeroDowntime(true).sleepTime(7).checkHealth(true).maxAttempts(3).skipEnvironmentUpdates(true)
                .build();

        AWSEBDeploymentConfig expected = AWSEBDeploymentConfig.builder()
                .credentialId("[cred]").awsRegion("[region]").applicationName("[app]").environmentName("[env]")
                .bucketName("[bucket]").keyPrefix("[prefix]").versionLabelFormat("[label]")
                .versionDescriptionFormat("[description]").rootObject("[root]").includes("[inc]").excludes("[exc]")
                .zeroDowntime(true).sleepTime(7).checkHealth(true).maxAttempts(3).skipEnvironmentUpdates(true)
                .build();

        assertEquals(expected, config.replacedCopy(new TaggingReplacer()));
    }

    @Test
    void equalityCoversEveryField() {
        AWSEBDeploymentConfig base = AWSEBDeploymentConfig.builder().applicationName("app").sleepTime(1).build();

        assertEquals(base, AWSEBDeploymentConfig.builder().applicationName("app").sleepTime(1).build());
        assertEquals(base.hashCode(), AWSEBDeploymentConfig.builder().applicationName("app").sleepTime(1).build().hashCode());
        org.junit.jupiter.api.Assertions.assertNotEquals(base, AWSEBDeploymentConfig.builder().applicationName("app").build());
        org.junit.jupiter.api.Assertions.assertNotEquals(base,
                AWSEBDeploymentConfig.builder().applicationName("app").sleepTime(1).zeroDowntime(true).build());
        org.junit.jupiter.api.Assertions.assertNotEquals(base, "app");
        org.junit.jupiter.api.Assertions.assertTrue(base.toString().contains("applicationName=app"));
    }

    /** What a Pipeline call that only names the application gets */
    @Test
    void replacedCopyFillsInDefaults() throws Exception {
        AWSEBDeploymentConfig copy =
                AWSEBDeploymentConfig.builder().applicationName("app").build().replacedCopy(new TaggingReplacer());

        assertEquals("[.]", copy.getRootObject());
        assertEquals("[]", copy.getKeyPrefix());
        assertEquals("[${BUILD_TAG}]", copy.getVersionLabelFormat());
        assertEquals(null, copy.getBucketName());
    }
}
