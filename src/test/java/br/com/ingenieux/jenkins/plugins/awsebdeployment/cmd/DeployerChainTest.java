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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.ingenieux.jenkins.plugins.awsebdeployment.AWSEBDeploymentConfig;
import hudson.AbortException;
import hudson.FilePath;
import hudson.model.TaskListener;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;

/**
 * Drives the whole chain against an in-memory Elastic Beanstalk. Plain JUnit: this is what runs on an
 * agent, with no Jenkins instance around.
 */
class DeployerChainTest {

    @TempDir
    Path workspace;

    private final FakeBeanstalk awseb = new FakeBeanstalk();

    private final List<String> uploads = new ArrayList<>();

    private final ByteArrayOutputStream log = new ByteArrayOutputStream();

    private final S3Client s3 = new S3Client() {
        @Override
        public String serviceName() {
            return "s3";
        }

        @Override
        public void close() {
        }

        @Override
        public PutObjectResponse putObject(PutObjectRequest request, RequestBody body) {
            uploads.add("s3://" + request.bucket() + "/" + request.key() + " ("
                    + body.optionalContentLength().orElse(-1L) + " bytes)");

            return PutObjectResponse.builder().build();
        }
    };

    @BeforeEach
    void createWorkspace() throws Exception {
        Files.writeString(workspace.resolve("index.html"), "<html/>");
    }

    private AWSEBDeploymentConfig.Builder config() {
        return AWSEBDeploymentConfig.builder()
                .awsRegion("eu-west-1")
                .applicationName("my-app")
                .environmentName("my-env")
                .bucketName("my-bucket")
                .keyPrefix("builds")
                .versionLabelFormat("v2")
                .versionDescriptionFormat("it's v2")
                .rootObject(".")
                .includes("**/*")
                .sleepTime(0)
                .maxAttempts(5);
    }

    /** @return true when everything was already up to date */
    private boolean deploy(AWSEBDeploymentConfig config) throws Exception {
        return deployForResult(config, null).isUpToDate();
    }

    private DeploymentResult deployForResult(AWSEBDeploymentConfig config, String existingVersion) throws Exception {
        // As DeployerRunner does
        FilePath root = new FilePath(workspace.toFile()).child(config.getRootObject());
        DeployerContext context = new DeployerContext(config, root, TaskListener.NULL, null);

        context.setLogger(new PrintStream(log, true, StandardCharsets.UTF_8));
        context.setS3(s3);
        context.setAwseb(awseb);

        if (null != existingVersion) {
            config.setVersionLabelFormat(existingVersion);
            context.setCreateVersion(false);
        }

        return new DeployerChain(context).perform();
    }

    private String log() {
        return log.toString(StandardCharsets.UTF_8);
    }

    private long count(String operation) {
        return awseb.calls.stream().filter(call -> call.startsWith(operation + " ")).count();
    }

    @Test
    void updatesTheEnvironmentAndWaitsForTheNewVersion() throws Exception {
        awseb.add("e-1", "my-env", "v1");

        assertFalse(deploy(config().build()));

        assertEquals(1, uploads.size());
        assertTrue(uploads.get(0).startsWith("s3://my-bucket/builds/my-app-v2.zip ("), uploads.toString());
        assertEquals(List.of(
                "createApplicationVersion v2 s3://my-bucket/builds/my-app-v2.zip",
                "updateEnvironment e-1 v2",
                "close"), awseb.calls);
        assertEquals("v2", awseb.environments.get("e-1").version);

        // The console is plain text, and events show up in it
        assertTrue(log().contains("It's a fake event for 'e-1'"), log());
        assertTrue(log().contains("Deployment marked as 'successful'"), log());
    }

    @Test
    void usesTheDefaultBucketWhenNoneIsConfigured() throws Exception {
        awseb.add("e-1", "my-env", "v1");

        deploy(config().bucketName("").build());

        assertTrue(uploads.get(0).startsWith("s3://default-bucket/builds/my-app-v2.zip"), uploads.toString());
    }

    @Test
    void skipEnvironmentUpdatesOnlyCreatesTheVersion() throws Exception {
        assertFalse(deploy(config().environmentName("").skipEnvironmentUpdates(true).build()));

        assertEquals(List.of("createApplicationVersion v2 s3://my-bucket/builds/my-app-v2.zip", "close"), awseb.calls);
    }

    /** #93, #101: used to end in SUCCESS */
    @Test
    void timeoutFailsTheDeployment() {
        awseb.add("e-1", "my-env", "v1");
        awseb.ending = FakeBeanstalk.Ending.NEVER;

        AbortException failure = assertThrows(AbortException.class, () -> deploy(config().build()));

        assertTrue(failure.getMessage().contains("timed-out after 5 attempts"), failure.getMessage());
        assertFalse(log().contains("marked as 'successful'"), log());
    }

    /** Elastic Beanstalk goes back to 'Ready' with the old version when an update fails */
    @Test
    void rolledBackUpdateFailsTheDeployment() {
        awseb.add("e-1", "my-env", "v1");
        awseb.ending = FakeBeanstalk.Ending.ROLLED_BACK;

        AbortException failure = assertThrows(AbortException.class, () -> deploy(config().build()));

        assertTrue(failure.getMessage().contains("runs version 'v1' instead of 'v2'"), failure.getMessage());
    }

    /** #58, #26: used to log "Skipping Update" and end in SUCCESS */
    @Test
    void missingEnvironmentFailsTheDeployment() {
        awseb.add("e-1", "my-env", "v1");

        AbortException failure = assertThrows(AbortException.class,
                () -> deploy(config().environmentName("my-env, other-env").build()));

        assertTrue(failure.getMessage().contains("other-env"), failure.getMessage());
        assertFalse(failure.getMessage().contains("my-env,"), failure.getMessage());
        assertEquals(0, count("updateEnvironment"));
    }

    @Test
    void environmentAlreadyOnTheVersionIsLeftAlone() throws Exception {
        awseb.add("e-1", "my-env", "v2");

        assertTrue(deploy(config().build()));

        assertEquals(0, count("updateEnvironment"));
    }

    /** The outcome of the last environment used to be the outcome of the deployment */
    @Test
    void everyEnvironmentHasToSucceed() {
        awseb.add("e-1", "env-a", "v1").ending = FakeBeanstalk.Ending.NEVER;
        awseb.add("e-2", "env-b", "v1");

        AbortException failure = assertThrows(AbortException.class,
                () -> deploy(config().environmentName("env-a,env-b").build()));

        assertTrue(failure.getMessage().contains("e-1"), failure.getMessage());
        assertEquals(2, count("updateEnvironment"));
    }

    @Test
    void zeroDowntimeSwapsAndTerminatesTheOldEnvironment() throws Exception {
        awseb.add("e-1", "my-env", "v1");

        assertFalse(deploy(config().zeroDowntime(true).checkHealth(true).build()));

        assertEquals(List.of(
                "createApplicationVersion v2 s3://my-bucket/builds/my-app-v2.zip",
                "createConfigurationTemplate tmp-e-1-v2",
                "createEnvironment my-env-2 v2",
                "swapEnvironmentCNAMEs e-1 e-clone1",
                "deleteConfigurationTemplate tmp-e-1-v2",
                "terminateEnvironment e-1",
                "close"), awseb.calls);
    }

    /** The live environment is whichever of name / name-2 exists */
    @Test
    void zeroDowntimeAlternatesBackToTheConfiguredName() throws Exception {
        awseb.add("e-1", "my-env-2", "v1");

        deploy(config().zeroDowntime(true).build());

        assertTrue(awseb.calls.contains("createEnvironment my-env v2"), awseb.calls.toString());
    }

    @Test
    void zeroDowntimeHandlesSeveralEnvironments() throws Exception {
        awseb.add("e-1", "env-a", "v1");
        awseb.add("e-2", "env-b", "v1");

        deploy(config().environmentName("env-a,env-b").zeroDowntime(true).build());

        assertEquals(2, count("swapEnvironmentCNAMEs"));
        assertEquals(2, count("deleteConfigurationTemplate"));
        assertTrue(awseb.calls.contains("terminateEnvironment e-1"), awseb.calls.toString());
        assertTrue(awseb.calls.contains("terminateEnvironment e-2"), awseb.calls.toString());
    }

    @Test
    void zeroDowntimeRollsBackWhenTheCloneNeverGetsHealthy() {
        awseb.add("e-1", "my-env", "v1");
        awseb.ending = FakeBeanstalk.Ending.NEVER;

        assertThrows(AbortException.class, () -> deploy(config().zeroDowntime(true).build()));

        assertEquals(0, count("swapEnvironmentCNAMEs"));
        assertTrue(awseb.calls.contains("terminateEnvironment e-clone1"), awseb.calls.toString());
        assertTrue(awseb.calls.contains("deleteConfigurationTemplate tmp-e-1-v2"), awseb.calls.toString());
        assertEquals("Ready", awseb.environments.get("e-1").status);
    }

    @Test
    void zeroDowntimeRefusesWorkerEnvironments() {
        awseb.add("e-1", "my-env", "v1").tier = "Worker";

        AbortException failure = assertThrows(AbortException.class, () -> deploy(config().zeroDowntime(true).build()));

        assertTrue(failure.getMessage().contains("Worker"), failure.getMessage());
        assertEquals(0, count("createEnvironment"));
    }

    @Test
    void resultDescribesWhatWasDeployed() throws Exception {
        awseb.add("e-1", "my-env", "v1");

        DeploymentResult result = deployForResult(config().build(), null);

        assertEquals("my-app", result.getApplicationName());
        assertEquals("v2", result.getVersionLabel());
        assertTrue(result.isVersionCreated());
        assertFalse(result.isUpToDate());
        assertEquals("my-bucket", result.getBucketName());
        assertEquals("builds/my-app-v2.zip", result.getObjectKey());
        assertEquals(1, result.getEnvironments().size());

        DeploymentResult.Environment environment = result.getEnvironments().get(0);
        assertEquals("e-1", environment.getId());
        assertEquals("my-env", environment.getName());
        assertEquals("v2", environment.getVersionLabel());
        assertEquals("Ready", environment.getStatus());
        assertEquals("Green", environment.getHealth());
        assertEquals("my-env.eu-west-1.elasticbeanstalk.com", environment.getCname());

        Map<String, Object> map = result.toMap();
        assertEquals("v2", map.get("versionLabel"));
        assertEquals(true, map.get("versionCreated"));
        assertEquals("my-env.eu-west-1.elasticbeanstalk.com",
                ((Map<?, ?>) ((List<?>) map.get("environments")).get(0)).get("cname"));
    }

    /** After the swap, the clone answers on the CNAME the users know, and the old one is gone */
    @Test
    void resultOfZeroDowntimeIsTheCloneOnTheLiveCname() throws Exception {
        awseb.add("e-1", "my-env", "v1");

        DeploymentResult result = deployForResult(config().zeroDowntime(true).build(), null);

        assertEquals(1, result.getEnvironments().size(), result.toMap().toString());
        assertEquals("my-env-2", result.getEnvironments().get(0).getName());
        assertEquals("my-env.eu-west-1.elasticbeanstalk.com", result.getEnvironments().get(0).getCname());
    }

    @Test
    void skippedEnvironmentUpdatesReportNoEnvironment() throws Exception {
        DeploymentResult result = deployForResult(config().environmentName("").skipEnvironmentUpdates(true).build(), null);

        assertTrue(result.getEnvironments().isEmpty());
    }

    /** Promotion: no packaging, no upload, no new version. The root object does not even have to exist. */
    @Test
    void deploysAnExistingVersion() throws Exception {
        awseb.add("e-1", "my-env", "v1");
        awseb.versions.add("v0");

        DeploymentResult result = deployForResult(config().rootObject("does-not-exist").build(), "v0");

        assertTrue(uploads.isEmpty());
        assertEquals(List.of("updateEnvironment e-1 v0", "close"), awseb.calls);
        assertFalse(result.isVersionCreated());
        assertEquals("v0", result.getVersionLabel());
        assertEquals(null, result.getObjectKey());
        assertEquals(null, result.getBucketName());
    }

    @Test
    void missingExistingVersionFailsBeforeTouchingAnything() {
        awseb.add("e-1", "my-env", "v1");

        AbortException failure = assertThrows(AbortException.class, () -> deployForResult(config().build(), "v9"));

        assertTrue(failure.getMessage().contains("has no version 'v9'"), failure.getMessage());
        assertEquals(List.of("close"), awseb.calls);
    }

    /** An update left running by someone else is aborted, and the new one waits for it to settle */
    @Test
    void abortsAPendingUpdateFirst() throws Exception {
        FakeBeanstalk.Env env = awseb.add("e-1", "my-env", "v1");
        env.status = "Updating";
        env.ending = FakeBeanstalk.Ending.NEVER;
        env.abortable = true;

        assertFalse(deploy(config().build()));

        assertEquals(List.of(
                "createApplicationVersion v2 s3://my-bucket/builds/my-app-v2.zip",
                "abortEnvironmentUpdate e-1",
                "updateEnvironment e-1 v2",
                "close"), awseb.calls);
    }

    /** A file as root object is uploaded as it is */
    @Test
    void uploadsAFileAsItIs() throws Exception {
        Path bundle = workspace.resolve("app.zip");
        Files.write(bundle, new byte[1234]);
        awseb.add("e-1", "my-env", "v1");

        deploy(config().rootObject("app.zip").build());

        assertTrue(uploads.get(0).endsWith("(1234 bytes)"), uploads.toString());
        assertTrue(log().contains("Root File Object is a file"), log());
    }

    @Test
    void environmentDisappearingDuringTheWaitFailsTheDeployment() {
        awseb.add("e-1", "my-env", "v1").status = "Terminated";

        DeployerContext context = new DeployerContext(config().build(), new FilePath(workspace.toFile()),
                TaskListener.NULL, null);
        context.setLogger(new PrintStream(log, true, StandardCharsets.UTF_8));
        context.setAwseb(awseb);
        context.setVersionLabel("v2");
        context.setEnvironmentId("e-1");

        DeployerCommand.WaitForEnvironment wait = new DeployerCommand.WaitForEnvironment(WaitFor.Status);
        wait.setDeployerContext(context);

        AbortException failure = assertThrows(AbortException.class, wait::perform);

        assertTrue(failure.getMessage().contains("not found"), failure.getMessage());
    }

    /** checkHealth: Ready on the new version is not enough, it has to be Green too */
    @Test
    void checkHealthWaitsForGreen() {
        awseb.add("e-1", "my-env", "v1");
        awseb.ending = FakeBeanstalk.Ending.UNHEALTHY;

        AbortException failure = assertThrows(AbortException.class, () -> deploy(config().checkHealth(true).build()));

        assertTrue(failure.getMessage().contains("timed-out"), failure.getMessage());
    }

    @Test
    void withoutCheckHealthReadyIsEnough() throws Exception {
        awseb.add("e-1", "my-env", "v1");
        awseb.ending = FakeBeanstalk.Ending.UNHEALTHY;

        assertFalse(deploy(config().build()));
        assertEquals("Red", awseb.environments.get("e-1").health);
    }

    /** Same label is not enough to skip: the update to it may still be running */
    @Test
    void environmentStillUpdatingToTheVersionIsWaitedFor() throws Exception {
        FakeBeanstalk.Env env = awseb.add("e-1", "my-env", "v1");
        env.start("Updating", "v2", 3);
        env.ending = FakeBeanstalk.Ending.OK;

        assertFalse(deploy(config().build()));

        assertEquals(1, count("updateEnvironment"));
        assertEquals("Ready", env.status);
    }

    /** ... and with checkHealth, a Red environment on the version is deployed again */
    @Test
    void unhealthyEnvironmentOnTheVersionIsDeployedAgainWithCheckHealth() throws Exception {
        awseb.add("e-1", "my-env", "v2").health = "Red";

        assertFalse(deploy(config().checkHealth(true).build()));

        assertEquals(1, count("updateEnvironment"));
        assertEquals("Green", awseb.environments.get("e-1").health);
    }

    @Test
    void zeroDowntimeRefusesALiveEnvironmentStillUpdatingToTheVersion() {
        awseb.add("e-1", "my-env", "v1").start("Updating", "v2", 3);

        AbortException failure = assertThrows(AbortException.class, () -> deploy(config().zeroDowntime(true).build()));

        assertTrue(failure.getMessage().contains("is 'Updating' on version 'v2'"), failure.getMessage());
        assertEquals(0, count("createEnvironment"));
    }

    @Test
    void zeroDowntimeSkipsAHealthyLiveEnvironmentOnTheVersion() throws Exception {
        awseb.add("e-1", "my-env", "v2");

        assertTrue(deploy(config().zeroDowntime(true).build()));

        assertEquals(0, count("createEnvironment"));
    }

    /** The users are swapped over to the clone: Red must not be swapped in, even without checkHealth */
    @Test
    void zeroDowntimeNeverSwapsToAnUnhealthyClone() {
        awseb.add("e-1", "my-env", "v1");
        awseb.ending = FakeBeanstalk.Ending.UNHEALTHY;

        AbortException failure = assertThrows(AbortException.class,
                () -> deploy(config().zeroDowntime(true).checkHealth(false).build()));

        assertTrue(failure.getMessage().contains("timed-out"), failure.getMessage());
        assertEquals(0, count("swapEnvironmentCNAMEs"));
        assertTrue(awseb.calls.contains("terminateEnvironment e-clone1"), awseb.calls.toString());
        assertEquals("Ready", awseb.environments.get("e-1").status);
    }

    /**
     * One swap failing: the environment it was for stays live and its clone goes, the others are
     * replaced, and the next deployment does not find both names in use.
     */
    @Test
    void zeroDowntimeFailedSwapLeavesNothingBehind() throws Exception {
        awseb.add("e-1", "env-a", "v1");
        awseb.add("e-2", "env-b", "v1");
        awseb.failSwapFrom = "e-2";

        Exception failure = assertThrows(IllegalStateException.class,
                () -> deploy(config().environmentName("env-a,env-b").zeroDowntime(true).build()));

        assertEquals("swap failed", failure.getMessage());
        assertTrue(awseb.calls.contains("swapEnvironmentCNAMEs e-1 e-clone2"), awseb.calls.toString());
        assertTrue(awseb.calls.contains("terminateEnvironment e-1"), awseb.calls.toString());
        assertTrue(awseb.calls.contains("terminateEnvironment e-clone3"), awseb.calls.toString());
        assertFalse(awseb.calls.contains("terminateEnvironment e-2"), awseb.calls.toString());
        assertEquals(2, count("deleteConfigurationTemplate"));
        assertEquals("Ready", awseb.environments.get("e-2").status);

        // Later, once AWS is done terminating the clone that did not take over
        awseb.environments.get("e-clone3").status = "Terminated";
        awseb.failSwapFrom = null;
        log.reset();

        assertFalse(deploy(config().environmentName("env-a,env-b").zeroDowntime(true).build()));

        assertTrue(log().contains("Environment 'env-a-2' already runs version 'v2'"), log());
        assertTrue(awseb.calls.contains("swapEnvironmentCNAMEs e-2 e-clone4"), awseb.calls.toString());
    }

    /** The clone a previous deployment terminated still holds the name for a while */
    @Test
    void zeroDowntimeWaitsForTheOldNameToBeFree() {
        awseb.add("e-1", "my-env-2", "v1");
        FakeBeanstalk.Env old = awseb.add("e-0", "my-env", "v0");
        old.status = "Terminating";
        old.describesUntilSettled = 100;

        AbortException failure = assertThrows(AbortException.class, () -> deploy(config().zeroDowntime(true).build()));

        assertTrue(failure.getMessage().contains("'my-env' is still terminating"), failure.getMessage());
        assertEquals(0, count("createConfigurationTemplate"));
    }

    /** A rollback that cannot terminate the clone still deletes the template, and says what is left */
    @Test
    void zeroDowntimeRollbackGoesOnWhenTheCloneCannotBeTerminated() {
        awseb.add("e-1", "my-env", "v1");
        awseb.ending = FakeBeanstalk.Ending.NEVER;
        awseb.refuseTerminateWhileLaunching = true;

        AbortException failure = assertThrows(AbortException.class, () -> deploy(config().zeroDowntime(true).build()));

        assertTrue(failure.getMessage().contains("timed-out"), failure.getMessage());
        assertEquals("Environment my-env-2 is launching", failure.getSuppressed()[0].getMessage());
        assertTrue(awseb.calls.contains("deleteConfigurationTemplate tmp-e-1-v2"), awseb.calls.toString());
        assertTrue(log().contains("terminate it by hand"), log());
    }

    /** A failing cleanup must not hide why the deployment failed */
    @Test
    void cleanupFailureDoesNotReplaceTheOriginalOne() {
        awseb.add("e-1", "my-env", "v1");
        awseb.ending = FakeBeanstalk.Ending.NEVER;
        awseb.failTerminate = true;

        AbortException failure = assertThrows(AbortException.class, () -> deploy(config().zeroDowntime(true).build()));

        assertTrue(failure.getMessage().contains("timed-out"), failure.getMessage());
        assertEquals("terminate failed", failure.getSuppressed()[0].getMessage());
    }
}
