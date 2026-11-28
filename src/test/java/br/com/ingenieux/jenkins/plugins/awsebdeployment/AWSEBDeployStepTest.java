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

import hudson.model.Result;
import org.htmlunit.html.HtmlPage;
import org.htmlunit.html.HtmlSelect;
import org.jenkinsci.plugins.workflow.cps.CpsFlowDefinition;
import org.jenkinsci.plugins.workflow.cps.SnippetizerTester;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.jenkinsci.plugins.workflow.job.WorkflowRun;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

@WithJenkins
class AWSEBDeployStepTest {

    private JenkinsRule j;

    @BeforeEach
    void setUp(JenkinsRule j) {
        this.j = j;
    }

    private WorkflowRun run(String script, Result expected) throws Exception {
        WorkflowJob job = j.createProject(WorkflowJob.class);
        job.setDefinition(new CpsFlowDefinition(script, true));

        return j.buildAndAssertStatus(expected, job);
    }

    @Test
    void snippetRoundTrip() throws Exception {
        AWSEBDeployStep step = new AWSEBDeployStep();
        step.setAwsRegion("us-east-1");
        step.setApplicationName("my-app");
        step.setEnvironmentName("my-app-prod");
        step.setVersionLabel("v42");
        step.setZeroDowntime(true);
        step.setMaxAttempts(10);

        new SnippetizerTester(j).assertRoundTrip(step,
                "awsebDeploy applicationName: 'my-app', awsRegion: 'us-east-1', environmentName: 'my-app-prod', "
                        + "maxAttempts: 10, versionLabel: 'v42', zeroDowntime: true");
    }

    @Test
    void everyParameterRoundTrips() throws Exception {
        AWSEBDeployStep step = new AWSEBDeployStep();
        step.setCredentialId("aws");
        step.setAwsRegion("us-east-1");
        step.setApplicationName("app");
        step.setEnvironmentName("env");
        step.setBucketName("bucket");
        step.setKeyPrefix("prefix");
        step.setVersionLabelFormat("label");
        step.setVersionDescriptionFormat("desc");
        step.setRootObject("target/app.zip");
        step.setIncludes("**/*");
        step.setExcludes("*.tmp");
        step.setZeroDowntime(true);
        step.setSleepTime(5);
        step.setCheckHealth(true);
        step.setMaxAttempts(3);
        step.setSkipEnvironmentUpdates(true);

        AWSEBDeployStep copy = new org.jenkinsci.plugins.structs.describable.DescribableModel<>(AWSEBDeployStep.class)
                .instantiate(org.jenkinsci.plugins.structs.describable.DescribableModel.uninstantiate2_(step).getArguments());

        assertEquals(step.getConfig(), copy.getConfig());
    }

    /** The form is the build step's, with one more field */
    @Test
    void configurationPageRenders() throws Exception {
        try (JenkinsRule.WebClient wc = j.createWebClient()) {
            HtmlPage page = wc.goTo("pipeline-syntax/");
            HtmlSelect select = page.querySelector("select.dropdownList");
            select.setSelectedAttribute(select.getOptionByText("awsebDeploy: Deploy to AWS Elastic Beanstalk"), true);
            wc.waitForBackgroundJavaScript(10_000);

            String form = page.asXml();
            assertEquals(true, form.contains("Existing Version Label"), "own field");
            assertEquals(true, form.contains("Validate Credentials"), "included build step form");
            assertEquals(true, form.contains("AWSEBDeploymentBuilder/help/applicationName"), "help of the build step");
            assertEquals(true, form.contains("AWSEBDeployStep/help/versionLabel"), "own help");
        }
    }

    @Test
    void versionLabelAndVersionLabelFormatExcludeEachOther() throws Exception {
        WorkflowRun run = run("node { awsebDeploy awsRegion: 'us-east-1', applicationName: 'a', environmentName: 'e', "
                + "versionLabel: 'v1', versionLabelFormat: 'v2' }", Result.FAILURE);

        j.assertLogContains("Set either versionLabel", run);
    }

    /** Promoting an existing version needs no workspace content: the check stops later, at the region */
    @Test
    void promotionDoesNotNeedTheRootObject() throws Exception {
        WorkflowRun run = run("node { awsebDeploy applicationName: 'a', environmentName: 'e', versionLabel: 'v1', "
                + "rootObject: 'does-not-exist.zip' }", Result.FAILURE);

        j.assertLogNotContains("Root Object doesn't exist", run);
        j.assertLogContains("Empty/blank awsRegion parameter", run);
    }

    @Test
    void creatingAVersionChecksTheRootObject() throws Exception {
        WorkflowRun run = run("node { awsebDeploy awsRegion: 'us-east-1', applicationName: 'a', environmentName: 'e', "
                + "rootObject: 'does-not-exist.zip' }", Result.FAILURE);

        j.assertLogContains("Root Object doesn't exist", run);
    }

    @Test
    void needsANode() throws Exception {
        WorkflowRun run = run("awsebDeploy applicationName: 'a'", Result.FAILURE);

        j.assertLogContains("Perhaps you forgot to surround the awsebDeploy step with a step that provides this, such as: node", run);
    }
}
