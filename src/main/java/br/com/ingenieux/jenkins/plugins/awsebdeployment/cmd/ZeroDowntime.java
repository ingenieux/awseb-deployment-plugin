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

import hudson.AbortException;
import org.apache.commons.lang3.StringUtils;
import software.amazon.awssdk.services.elasticbeanstalk.model.EnvironmentDescription;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Blue/green: clones each environment with the new version next to the live one and, once the rest of
 * the chain found the clones healthy, swaps the CNAMEs and terminates the old ones.
 *
 * <p>An environment configured as <code>name</code> lives alternately as <code>name</code> and
 * <code>name-2</code>: whichever exists is the live one, and the clone takes the other name.
 */
public class ZeroDowntime extends DeployerCommand {
    private static final String SUFFIX = "-2";

    /**
     * live environmentId -> clone environmentId
     */
    private final Map<String, String> clones = new LinkedHashMap<>();

    private final List<String> templateNames = new ArrayList<>();

    @Override
    public boolean perform() throws Exception {
        Map<String, EnvironmentDescription> byName = new LinkedHashMap<>();

        for (EnvironmentDescription environment : c.getAwseb().describeEnvironments(r -> r
                .applicationName(c.config.getApplicationName())
                .includeDeleted(false)
        ).environments()) {
            // A previous deployment may still be terminating the environment it replaced
            if (!StringUtils.startsWith(environment.statusAsString(), "Terminat")) {
                byName.put(environment.environmentName(), environment);
            }
        }

        // live environment -> name for its clone. Everything is checked before anything is created.
        Map<EnvironmentDescription, String> plan = new LinkedHashMap<>();

        for (String name : getEnvironmentNames()) {
            String alternateName = alternateName(name);

            EnvironmentDescription named = byName.get(name);
            EnvironmentDescription alternate = byName.get(alternateName);

            if (null == named && null == alternate) {
                throw new AbortException(String.format("Unable to find environment '%s' (or '%s') in application '%s'",
                        name, alternateName, c.config.getApplicationName()));
            }

            if (null != named && null != alternate) {
                throw new AbortException(String.format(
                        "Both '%s' and '%s' exist: terminate the one that is not live before deploying", name, alternateName));
            }

            EnvironmentDescription live = null != named ? named : alternate;

            if (null != live.tier() && WORKER_ENVIRONMENT_TYPE.equals(live.tier().name())) {
                throw new AbortException(String.format("Zero Downtime isn't valid for Worker Environments ('%s')",
                        live.environmentName()));
            }

            if (c.getVersionLabel().equals(live.versionLabel())) {
                log("Environment '%s' already runs version '%s'. Skipping it.", live.environmentName(), c.getVersionLabel());
                continue;
            }

            plan.put(live, null != named ? alternateName : name);
        }

        if (plan.isEmpty()) {
            log("Nothing to update.");

            return true;
        }

        for (Map.Entry<EnvironmentDescription, String> entry : plan.entrySet()) {
            String liveId = entry.getKey().environmentId();
            String templateName = StringUtils.left("tmp-" + liveId + "-" + c.getVersionLabel(), 100);

            log("Creating configuration template '%s' from environment '%s'", templateName, liveId);

            c.getAwseb().createConfigurationTemplate(r -> r
                    .applicationName(c.config.getApplicationName())
                    .environmentId(liveId)
                    .templateName(templateName));

            templateNames.add(templateName);

            log("Creating environment '%s' from version '%s' and configuration template '%s'",
                    entry.getValue(), c.getVersionLabel(), templateName);

            String cloneId = c.getAwseb().createEnvironment(r -> r
                    .applicationName(c.config.getApplicationName())
                    .environmentName(entry.getValue())
                    .versionLabel(c.getVersionLabel())
                    .description(c.getVersionDescription())
                    .templateName(templateName)
            ).environmentId();

            clones.put(liveId, cloneId);

            // What the rest of the chain waits on
            c.setEnvironmentId(String.join(",", clones.values()));

            log("From now on, we'll use '%s' as the environmentId, but once finished, we'll swap and replace '%s'",
                    cloneId, liveId);
        }

        return false;
    }

    @Override
    public void release() throws Exception {
        if (c.isSuccessfulP()) {
            for (Map.Entry<String, String> clone : clones.entrySet()) {
                log("Swapping CNAMEs from environment %s to %s", clone.getKey(), clone.getValue());

                c.getAwseb().swapEnvironmentCNAMEs(r -> r
                        .sourceEnvironmentId(clone.getKey())
                        .destinationEnvironmentId(clone.getValue()));
            }

            // So the CNAMEs will swap
            Thread.sleep(TimeUnit.SECONDS.toMillis(Math.min(getSleepSeconds(), SLEEP_TIME / 6)));
        } else {
            for (String cloneId : clones.values()) {
                log("Rolling back on candidate environmentId '%s'", cloneId);

                terminateEnvironment(cloneId);
            }
        }

        for (String templateName : templateNames) {
            log("Excluding template name '%s'", templateName);

            c.getAwseb().deleteConfigurationTemplate(r -> r
                    .applicationName(c.config.getApplicationName())
                    .templateName(templateName));
        }

        if (c.isSuccessfulP()) {
            for (String liveId : clones.keySet()) {
                terminateEnvironment(liveId);
            }
        }
    }

    /**
     * The other name an environment configured as <code>name</code> lives under
     */
    static String alternateName(String name) {
        return StringUtils.left(name, MAX_ENVIRONMENT_NAME_LENGTH - SUFFIX.length()) + SUFFIX;
    }

    private void terminateEnvironment(String environmentId) {
        if (c.getAwseb().describeEnvironments(r -> r.environmentIds(environmentId).includeDeleted(false))
                .environments().isEmpty()) {
            log("Environment environmentId '%s' was already finished.", environmentId);
            return;
        }

        log("Terminating environment %s", environmentId);

        c.getAwseb().terminateEnvironment(r -> r.environmentId(environmentId));
    }
}
