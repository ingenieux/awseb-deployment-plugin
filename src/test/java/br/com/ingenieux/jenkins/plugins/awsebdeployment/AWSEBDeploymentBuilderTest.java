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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cloudbees.jenkins.plugins.awscredentials.AWSCredentialsImpl;
import com.cloudbees.plugins.credentials.CredentialsScope;
import com.cloudbees.plugins.credentials.SystemCredentialsProvider;
import hudson.model.FreeStyleProject;
import hudson.model.Item;
import hudson.model.Result;
import hudson.model.User;
import hudson.security.ACL;
import hudson.security.ACLContext;
import hudson.security.AccessDeniedException3;
import hudson.util.ListBoxModel;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import jenkins.model.Jenkins;
import org.jenkinsci.plugins.workflow.cps.CpsFlowDefinition;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.jenkinsci.plugins.workflow.job.WorkflowRun;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.MockAuthorizationStrategy;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

@WithJenkins
class AWSEBDeploymentBuilderTest {

    private JenkinsRule j;

    @BeforeEach
    void setUp(JenkinsRule j) {
        this.j = j;
    }

    private static AWSEBDeploymentConfig config(String credentialId, String rootObject) {
        return AWSEBDeploymentConfig.builder()
                .credentialId(credentialId)
                .awsRegion("eu-west-1")
                .applicationName("my-app")
                .environmentName("my-env")
                .bucketName("my-bucket")
                .keyPrefix("builds")
                .versionLabelFormat("${BUILD_NUMBER}")
                .versionDescriptionFormat("Build ${BUILD_NUMBER}")
                .rootObject(rootObject)
                .includes("**/*")
                .excludes("**/*.tmp")
                .zeroDowntime(true)
                .sleepTime(1)
                .checkHealth(true)
                .maxAttempts(2)
                .skipEnvironmentUpdates(true)
                .build();
    }

    private void addAwsCredential(String id) throws Exception {
        SystemCredentialsProvider.getInstance().getCredentials().add(
                new AWSCredentialsImpl(CredentialsScope.GLOBAL, id, "AKIAEXAMPLE", "secret", "test credential"));
        SystemCredentialsProvider.getInstance().save();
    }

    private FreeStyleProject projectFromBuilderXml(String name, String builderXml) throws Exception {
        String xml = "<?xml version='1.1' encoding='UTF-8'?>\n<project>\n  <builders>\n" + builderXml
                + "\n  </builders>\n</project>\n";

        return (FreeStyleProject) j.jenkins.createProjectFromXML(name,
                new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void configRoundTrip() throws Exception {
        addAwsCredential("aws");
        FreeStyleProject project = j.createFreeStyleProject();
        AWSEBDeploymentConfig before = config("aws", "target/app.zip");
        project.getBuildersList().add(new AWSEBDeploymentBuilder(before));

        project = j.configRoundtrip(project);

        assertEquals(before, project.getBuildersList().get(AWSEBDeploymentBuilder.class).getConfig());
    }

    /** Job configurations written by 0.3.19 and older: settings directly under the builder element (#98) */
    @Test
    void migratesFlatConfigurationFrom0319() throws Exception {
        FreeStyleProject project = projectFromBuilderXml("legacy",
                "    <br.com.ingenieux.jenkins.plugins.awsebdeployment.AWSEBDeploymentBuilder plugin=\"awseb-deployment-plugin@0.3.19\">\n"
                        + "      <credentialId>aws</credentialId>\n"
                        + "      <awsRegion>us-west-2</awsRegion>\n"
                        + "      <applicationName>legacy-app</applicationName>\n"
                        + "      <environmentName>legacy-env</environmentName>\n"
                        + "      <bucketName>legacy-bucket</bucketName>\n"
                        + "      <keyPrefix>legacy</keyPrefix>\n"
                        + "      <versionLabelFormat>${BUILD_TAG}</versionLabelFormat>\n"
                        + "      <versionDescriptionFormat>desc</versionDescriptionFormat>\n"
                        + "      <rootObject>target/legacy.war</rootObject>\n"
                        + "      <includes>**/*</includes>\n"
                        + "      <excludes></excludes>\n"
                        + "      <zeroDowntime>true</zeroDowntime>\n"
                        + "      <sleepTime>45</sleepTime>\n"
                        + "      <checkHealth>true</checkHealth>\n"
                        + "      <maxAttempts>12</maxAttempts>\n"
                        + "    </br.com.ingenieux.jenkins.plugins.awsebdeployment.AWSEBDeploymentBuilder>");

        AWSEBDeploymentBuilder builder = project.getBuildersList().get(AWSEBDeploymentBuilder.class);

        assertNotNull(builder, "builder was dropped while loading");
        assertEquals("aws", builder.getCredentialId());
        assertEquals("us-west-2", builder.getAwsRegion());
        assertEquals("legacy-app", builder.getApplicationName());
        assertEquals("legacy-env", builder.getEnvironmentName());
        assertEquals("legacy-bucket", builder.getBucketName());
        assertEquals("legacy", builder.getKeyPrefix());
        assertEquals("${BUILD_TAG}", builder.getVersionLabelFormat());
        assertEquals("desc", builder.getVersionDescriptionFormat());
        assertEquals("target/legacy.war", builder.getRootObject());
        assertEquals("**/*", builder.getIncludes());
        assertTrue(builder.isZeroDowntime());
        assertEquals(45, builder.getSleepTime());
        assertTrue(builder.isCheckHealth());
        assertEquals(12, builder.getMaxAttempts());
        assertFalse(builder.isSkipEnvironmentUpdates());

        // ...and it is written back in the current (nested) format only
        project.save();
        String saved = project.getConfigFile().asString();
        assertTrue(saved.contains("<config>"), saved);
        assertEquals(1, saved.split("<awsRegion>", -1).length - 1, saved);
    }

    /** Job configurations written by 0.3.20 / 0.3.21: nested config element */
    @Test
    void loadsNestedConfigurationFrom0321() throws Exception {
        FreeStyleProject project = projectFromBuilderXml("nested",
                "    <br.com.ingenieux.jenkins.plugins.awsebdeployment.AWSEBDeploymentBuilder plugin=\"awseb-deployment-plugin@0.3.21\">\n"
                        + "      <config>\n"
                        + "        <credentialId>aws</credentialId>\n"
                        + "        <awsRegion>sa-east-1</awsRegion>\n"
                        + "        <applicationName>nested-app</applicationName>\n"
                        + "        <environmentName>nested-env</environmentName>\n"
                        + "        <rootObject>.</rootObject>\n"
                        + "        <zeroDowntime>false</zeroDowntime>\n"
                        + "        <sleepTime>90</sleepTime>\n"
                        + "        <checkHealth>true</checkHealth>\n"
                        + "        <maxAttempts>30</maxAttempts>\n"
                        + "        <skipEnvironmentUpdates>true</skipEnvironmentUpdates>\n"
                        + "      </config>\n"
                        + "    </br.com.ingenieux.jenkins.plugins.awsebdeployment.AWSEBDeploymentBuilder>");

        AWSEBDeploymentBuilder builder = project.getBuildersList().get(AWSEBDeploymentBuilder.class);

        assertNotNull(builder, "builder was dropped while loading");
        assertEquals("sa-east-1", builder.getAwsRegion());
        assertEquals("nested-app", builder.getApplicationName());
        assertEquals(30, builder.getMaxAttempts());
        assertTrue(builder.isSkipEnvironmentUpdates());
    }

    /**
     * The whole chain runs on the agent, where there is no Jenkins instance: the credential has to be
     * resolved on the controller first (#96). The step then stops at parameter validation, before any
     * call to AWS.
     */
    @Test
    void pipelineStepRunsOnAgentAndStopsBeforeCallingAws() throws Exception {
        addAwsCredential("aws");
        j.createOnlineSlave(hudson.model.Label.get("remote"));

        WorkflowJob job = j.createProject(WorkflowJob.class, "p");
        job.setDefinition(new CpsFlowDefinition(
                "node('remote') {\n"
                        + "  awsebDeployment credentialId: 'aws', awsRegion: 'eu-west-1', applicationName: 'my-app',\n"
                        + "    environmentName: 'my-env', bucketName: 'my-bucket', keyPrefix: 'builds',\n"
                        + "    versionLabelFormat: 'v${BUILD_NUMBER}', rootObject: 'does-not-exist.zip',\n"
                        + "    sleepTime: 1, maxAttempts: 1\n"
                        + "}", true));

        WorkflowRun run = j.buildAndAssertStatus(Result.FAILURE, job);

        j.assertLogContains("AWSEB Deployment Plugin Version", run);
        j.assertLogContains("Root Object doesn't exist", run);
        j.assertLogNotContains("Missing Jenkins Instance", run);
    }

    /**
     * Only what has no sensible default is required. The region is checked last, so getting that far
     * means the label, the key prefix and the root object all had usable defaults.
     */
    @Test
    void pipelineStepNeedsOnlyApplicationEnvironmentAndRegion() throws Exception {
        WorkflowJob job = j.createProject(WorkflowJob.class, "minimal");
        job.setDefinition(new CpsFlowDefinition(
                "node {\n  awsebDeployment applicationName: 'my-app', environmentName: 'my-env'\n}", true));

        WorkflowRun run = j.buildAndAssertStatus(Result.FAILURE, job);

        j.assertLogContains("Empty/blank awsRegion parameter", run);
    }

    @Test
    void unknownCredentialFailsTheBuild() throws Exception {
        FreeStyleProject project = j.createFreeStyleProject();
        project.getBuildersList().add(new AWSEBDeploymentBuilder(config("missing", "app.zip")));

        j.assertLogContains("CredentialNotFoundException: missing", j.buildAndAssertStatus(Result.FAILURE, project));
    }

    /** SECURITY-1769 / CVE-2020-2174: what is typed in the form comes back as text, never as markup */
    @Test
    void validationOutputIsEscaped() {
        AWSEBDeploymentBuilder.DescriptorImpl descriptor =
                j.jenkins.getDescriptorByType(AWSEBDeploymentBuilder.DescriptorImpl.class);

        String html = descriptor.doValidateUpload("<img src=x onerror=alert(1)>", "<script>", "p", "v").renderHtml();

        assertFalse(html.contains("<img"), html);
        assertFalse(html.contains("<script>"), html);
        assertTrue(html.contains("&lt;script&gt;"), html);
    }

    /** Neither button reaches AWS when there is nothing it could check */
    @Test
    void validationButtonsShortCircuit() throws Exception {
        FreeStyleProject project = j.createFreeStyleProject();
        AWSEBDeploymentBuilder.DescriptorImpl descriptor =
                j.jenkins.getDescriptorByType(AWSEBDeploymentBuilder.DescriptorImpl.class);

        assertEquals(hudson.util.FormValidation.Kind.WARNING,
                descriptor.doValidateCredentials(project, "${CRED}", "eu-west-1").kind);
        assertEquals(hudson.util.FormValidation.Kind.WARNING,
                descriptor.doValidateCoordinates(project, "aws", "eu-west-1", "${APP}", "env", false).kind);
        assertEquals(hudson.util.FormValidation.Kind.OK,
                descriptor.doValidateCoordinates(project, "aws", "eu-west-1", "app", "", true).kind);

        // An unknown credential is reported in the form, not thrown
        assertEquals(hudson.util.FormValidation.Kind.ERROR,
                descriptor.doValidateCredentials(project, "missing", "eu-west-1").kind);
        assertEquals(hudson.util.FormValidation.Kind.ERROR,
                descriptor.doValidateCoordinates(project, "missing", "eu-west-1", "app", "env", false).kind);
    }

    @Test
    void regionCheckAcceptsEveryPartition() {
        AWSEBDeploymentBuilder.DescriptorImpl descriptor =
                j.jenkins.getDescriptorByType(AWSEBDeploymentBuilder.DescriptorImpl.class);

        for (String region : new String[] {"us-east-1", "ap-southeast-2", "us-gov-west-1", "cn-north-1", "us-isob-east-1"}) {
            assertEquals(hudson.util.FormValidation.Kind.OK, descriptor.doCheckAwsRegion(region).kind, region);
        }

        assertEquals(hudson.util.FormValidation.Kind.ERROR, descriptor.doCheckAwsRegion("Ireland").kind);
    }

    @Test
    void credentialsAndValidationRequirePermission() throws Exception {
        addAwsCredential("aws");
        FreeStyleProject project = j.createFreeStyleProject("job");
        j.jenkins.setSecurityRealm(j.createDummySecurityRealm());
        j.jenkins.setAuthorizationStrategy(new MockAuthorizationStrategy()
                .grant(Jenkins.READ, Item.READ).everywhere().to("reader")
                .grant(Jenkins.READ, Item.READ, Item.CONFIGURE).everywhere().to("dev"));

        AWSEBDeploymentBuilder.DescriptorImpl descriptor =
                j.jenkins.getDescriptorByType(AWSEBDeploymentBuilder.DescriptorImpl.class);

        try (ACLContext ignored = ACL.as2(User.getById("reader", true).impersonate2())) {
            ListBoxModel items = descriptor.doFillCredentialIdItems(project, "");
            assertEquals(1, items.size(), "only the current (empty) value is exposed");

            assertThrows(AccessDeniedException3.class,
                    () -> descriptor.doValidateCredentials(project, "aws", "eu-west-1"));
            assertThrows(AccessDeniedException3.class,
                    () -> descriptor.doValidateCoordinates(project, "aws", "eu-west-1", "my-app", "my-env", false));
        }

        try (ACLContext ignored = ACL.as2(User.getById("dev", true).impersonate2())) {
            ListBoxModel items = descriptor.doFillCredentialIdItems(project, "");
            assertEquals("aws", items.get(items.size() - 1).value);
        }
    }
}
