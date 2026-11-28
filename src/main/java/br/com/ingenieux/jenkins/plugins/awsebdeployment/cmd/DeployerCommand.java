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

import br.com.ingenieux.jenkins.plugins.awsebdeployment.AWSClientFactory;
import br.com.ingenieux.jenkins.plugins.awsebdeployment.Constants;
import br.com.ingenieux.jenkins.plugins.awsebdeployment.Utils;
import hudson.AbortException;
import org.apache.commons.lang3.Validate;
import software.amazon.awssdk.core.util.VersionInfo;
import software.amazon.awssdk.services.elasticbeanstalk.model.EnvironmentDescription;
import software.amazon.awssdk.services.elasticbeanstalk.model.EventDescription;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * A step of the deployment. A step that cannot go on throws: {@link AbortException} for an expected
 * failure (the build fails with just the message), anything else for an unexpected one.
 */
public class DeployerCommand implements Constants {
    protected DeployerContext c;

    void setDeployerContext(DeployerContext c) {
        this.c = c;
    }

    /**
     * Called on start of chain
     *
     * @return true to stop the chain here with nothing left to do: the deployment is still a success
     * @throws Exception when the deployment failed
     */
    public boolean perform() throws Exception {
        return false;
    }

    /**
     * Called on end of chain, in reverse order, for every command whose perform() was called
     *
     * @throws Exception when the cleanup failed
     */
    public void release() throws Exception {
    }

    protected void log(String message, Object... args) {
        c.getLogger().println(String.format(message, args));
    }

    /**
     * Shortcut for Environment Ids
     */
    Collection<String> getEnvironmentIds() {
        return new LinkedHashSet<>(Arrays.asList(c.getEnvironmentId().split(",")));
    }

    /**
     * Shortcut for Environment Names
     */
    Collection<String> getEnvironmentNames() {
        return new LinkedHashSet<>(Arrays.asList(c.config.getEnvironmentName().replaceAll("\\s", "").split(",")));
    }

    int getSleepSeconds() {
        return c.getConfig().getSleepTime() != null ? c.getConfig().getSleepTime() : SLEEP_TIME;
    }

    /**
     * Represents the logger setup
     */
    public static class InitLogger extends DeployerCommand {
        @Override
        public boolean perform() {
            if (null == c.getLogger())
                c.setLogger(c.getListener().getLogger());

            log("AWSEB Deployment Plugin Version %s (AWS SDK for Java version: %s)", Utils.getVersion(), VersionInfo.SDK_VERSION);

            return false;
        }
    }

    /**
     * Represents the initial validation
     */
    public static class ValidateParameters extends DeployerCommand {
        @Override
        public boolean perform() throws Exception {
            c.setVersionLabel(c.getConfig().getVersionLabelFormat());
            c.setVersionDescription(c.getConfig().getVersionDescriptionFormat());

            if (!c.getConfig().isSkipEnvironmentUpdates()) {
                Validate.notBlank(c.config.getEnvironmentName(), "Empty/blank environmentName parameter");
            }

            Validate.notEmpty(c.config.getApplicationName(), "Empty/blank applicationName parameter");

            Validate.notEmpty(c.getVersionLabel(), "Empty/blank versionLabel parameter");

            if (c.isCreateVersion()) {
                Validate.isTrue(c.getRootFileObject().exists(), "Root Object doesn't exist");
            }

            Validate.notBlank(c.config.getAwsRegion(), "Empty/blank awsRegion parameter");

            return false;
        }
    }

    /**
     * Builds the AWS Clients altogether
     */
    public static class InitAWS extends DeployerCommand {
        @Override
        public boolean perform() {
            log("Using region: '%s'", c.getConfig().getAwsRegion());

            // Runs on the agent: credentials were resolved on the controller (null = default provider chain)
            AWSClientFactory factory = AWSClientFactory.getClientFactory(
                    null == c.getCredentials() ? null : c.getCredentials().toProvider(), c.getConfig().getAwsRegion());

            // Only tests hand in a context that already has clients
            if (null == c.getS3())
                c.setS3(factory.s3());

            if (null == c.getAwseb())
                c.setAwseb(factory.elasticBeanstalk());

            return false;
        }
    }

    /**
     * Instead of creating a version: checks that the one to deploy exists
     */
    public static class CheckApplicationVersion extends DeployerCommand {
        @Override
        public boolean perform() throws Exception {
            if (c.getAwseb().describeApplicationVersions(r -> r
                    .applicationName(c.config.getApplicationName())
                    .versionLabels(c.getVersionLabel())
            ).applicationVersions().isEmpty()) {
                throw new AbortException(String.format("Application '%s' has no version '%s'",
                        c.config.getApplicationName(), c.getVersionLabel()));
            }

            log("Deploying existing version '%s'", c.getVersionLabel());

            return false;
        }
    }

    /**
     * Creates an Application Version
     */
    public static class CreateApplicationVersion extends DeployerCommand {
        @Override
        public boolean perform() {
            log("Creating application version %s for application %s for path %s",
                    c.getVersionLabel(), c.config.getApplicationName(), c.getS3ObjectPath());

            String created = c.getAwseb().createApplicationVersion(r -> r
                    .applicationName(c.config.getApplicationName())
                    .autoCreateApplication(true)
                    .sourceBundle(b -> b.s3Bucket(c.config.getBucketName()).s3Key(c.getObjectKey()))
                    .versionLabel(c.getVersionLabel())
                    .description(c.getVersionDescription())
            ).applicationVersion().versionLabel();

            log("Created version: %s", created);

            return false;
        }
    }

    /**
     * Looks up the ids of the environments to update. Every configured environment has to exist.
     */
    public static class LookupEnvironmentId extends DeployerCommand {
        @Override
        public boolean perform() throws Exception {
            List<EnvironmentDescription> environments = c.getAwseb().describeEnvironments(r -> r
                    .applicationName(c.config.getApplicationName())
                    .environmentNames(getEnvironmentNames())
                    .includeDeleted(false)
            ).environments();

            Set<String> missing = new LinkedHashSet<>(getEnvironmentNames());
            List<String> environmentIds = new ArrayList<>();

            for (EnvironmentDescription environment : environments) {
                missing.remove(environment.environmentName());

                // Only when it is done with it: an update to this version may still be running, or failing
                if (c.getVersionLabel().equals(environment.versionLabel())
                        && STATUS_READY.equals(environment.statusAsString())
                        && (!c.getConfig().isCheckHealth() || GREEN_HEALTH.equals(environment.healthAsString()))) {
                    log("Environment '%s' already runs version '%s'. Skipping it.",
                            environment.environmentName(), c.getVersionLabel());
                    continue;
                }

                log("Using environmentId '%s'", environment.environmentId());
                environmentIds.add(environment.environmentId());
            }

            if (!missing.isEmpty()) {
                throw new AbortException(String.format("Environment(s) not found in application '%s': %s",
                        c.config.getApplicationName(), String.join(", ", missing)));
            }

            if (environmentIds.isEmpty()) {
                log("Nothing to update.");

                return true;
            }

            c.setEnvironmentId(String.join(",", environmentIds));

            return false;
        }
    }

    /**
     * Updates de Application Version
     */
    public static class UpdateApplicationVersion extends DeployerCommand {
        @Override
        public boolean perform() {
            for (String environmentId : getEnvironmentIds()) {
                log("Updating environmentId '%s' with Version Label set to '%s'", environmentId, c.getVersionLabel());

                c.getAwseb().updateEnvironment(r -> r
                        .environmentId(environmentId)
                        .versionLabel(c.getVersionLabel())
                        .description(c.getVersionDescription()));
            }

            return false;
        }
    }

    /**
     * Waits for every environment to reach the wanted state, running the wanted version
     */
    public static class WaitForEnvironment extends DeployerCommand {
        final WaitFor waitFor;

        boolean versionCheck = true;

        WaitForEnvironment(WaitFor waitFor) {
            this.waitFor = waitFor;
        }

        WaitForEnvironment withoutVersionCheck() {
            this.versionCheck = false;

            return this;
        }

        @Override
        public boolean perform() throws Exception {
            for (String environmentId : getEnvironmentIds()) {
                waitFor(environmentId);
            }

            return false;
        }

        private void waitFor(String environmentId) throws Exception {
            int maxAttempts = (c.getConfig().getMaxAttempts() != null) ? c.getConfig().getMaxAttempts() : MAX_ATTEMPTS;

            Instant lastEvent = Instant.now();

            for (int nAttempt = 1; nAttempt <= maxAttempts; nAttempt++) {
                if (nAttempt > 1) {
                    Thread.sleep(TimeUnit.SECONDS.toMillis(getSleepSeconds()));
                }

                log("Checking health/status of environmentId %s attempt %d/%d", environmentId, nAttempt, maxAttempts);

                lastEvent = logEventsSince(environmentId, lastEvent);

                List<EnvironmentDescription> found = c.getAwseb().describeEnvironments(r -> r
                        .environmentIds(environmentId)
                        .includeDeleted(false)
                ).environments();

                if (found.isEmpty()) {
                    throw new AbortException(String.format("Environment w/ environmentId '%s' not found", environmentId));
                }

                EnvironmentDescription environment = found.get(0);

                boolean ready = STATUS_READY.equals(environment.statusAsString());
                boolean healthy = GREEN_HEALTH.equals(environment.healthAsString());

                if (versionCheck && !c.getVersionLabel().equals(environment.versionLabel())) {
                    // Ready on the very first look may just be the update not having started yet
                    if (ready && nAttempt > 1) {
                        throw new AbortException(String.format(
                                "Environment %s is 'Ready' but runs version '%s' instead of '%s': the update did not go through",
                                environmentId, environment.versionLabel(), c.getVersionLabel()));
                    }

                    log("Environment reports version '%s', waiting for '%s'", environment.versionLabel(), c.getVersionLabel());

                    continue;
                }

                boolean done = (waitFor == WaitFor.Health || ready) && (waitFor == WaitFor.Status || healthy);

                if (done) {
                    log("Environment Status is '%s' and Health is '%s'. Moving on.",
                            environment.statusAsString(), environment.healthAsString());

                    return;
                }
            }

            throw new AbortException(String.format("Environment %s update timed-out after %d attempts",
                    environmentId, maxAttempts));
        }

        private Instant logEventsSince(String environmentId, Instant since) {
            List<EventDescription> events = new ArrayList<>(c.getAwseb().describeEvents(r -> r
                    .environmentId(environmentId)
                    .startTime(since)
            ).events());

            // Newest first
            Collections.reverse(events);

            Instant last = since;

            for (EventDescription event : events) {
                if (event.eventDate().isAfter(since)) {
                    log("%s [%s] %s", event.eventDate(), event.severityAsString(), event.message());

                    last = event.eventDate();
                }
            }

            return last;
        }
    }

    /**
     * Marks the deployment as successful
     */
    public static class MarkAsSuccessful extends DeployerCommand {
        @Override
        public boolean perform() {
            log("Deployment marked as 'successful'. Starting post-deployment cleanup.");

            c.setSuccessfulP(true);

            return false;
        }
    }

    /**
     * Abort Pending Environment Updates
     */
    public static class AbortPendingUpdates extends DeployerCommand {
        @Override
        public boolean perform() throws Exception {
            boolean aborted = false;

            for (EnvironmentDescription environment : c.getAwseb().describeEnvironments(r -> r
                    .environmentIds(getEnvironmentIds())
                    .includeDeleted(false)
            ).environments()) {
                if (STATUS_READY.equals(environment.statusAsString())) {
                    log("No pending Environment Updates on '%s'. Proceeding.", environment.environmentId());
                } else if (Boolean.TRUE.equals(environment.abortableOperationInProgress())) {
                    log("AWS Abortable Environment Update Found on '%s'. Calling abort on AWSEB Service",
                            environment.environmentId());

                    c.getAwseb().abortEnvironmentUpdate(r -> r.environmentId(environment.environmentId()));

                    aborted = true;
                }
            }

            if (aborted) {
                log("Environment Update Aborted. Waiting for it to settle.");
            }

            return false;
        }
    }
}
