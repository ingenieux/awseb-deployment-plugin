/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

package br.com.ingenieux.jenkins.plugins.awsebdeployment.cmd;

import org.apache.commons.lang3.StringUtils;
import software.amazon.awssdk.services.elasticbeanstalk.model.EnvironmentDescription;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.ListIterator;
import java.util.Set;

/**
 * Represents a chain of responsibility of deployment steps
 */
public class DeployerChain {
    private List<DeployerCommand> commandList;

    private final DeployerContext c;

    public DeployerChain(DeployerContext deployerContext) {
        this.c = deployerContext;
    }

    /**
     * @return what was deployed. A failed deployment throws.
     */
    public DeploymentResult perform() throws Exception {
        buildCommandList();

        try {
            boolean upToDate = run();

            return new DeploymentResult(c, upToDate, describeEnvironments());
        } finally {
            if (null != c.getS3())
                c.getS3().close();

            if (null != c.getAwseb())
                c.getAwseb().close();
        }
    }

    /**
     * @return true when a command found there was nothing (more) to do
     */
    private boolean run() throws Exception {
        ListIterator<DeployerCommand> itCommand = commandList.listIterator();

        boolean abortedOnPerform = false;
        Exception resultingException = null;

        while (itCommand.hasNext()) {
            boolean mustAbort;
            DeployerCommand nextCommand = itCommand.next();

            nextCommand.setDeployerContext(c);

            try {
                mustAbort = nextCommand.perform();
            } catch (Exception exc) {
                mustAbort = true;
                resultingException = exc;
            }

            if (mustAbort) {
                abortedOnPerform = true;
                break;
            }
        }

        while (itCommand.hasPrevious()) {
            DeployerCommand prevCommand = itCommand.previous();

            try {
                prevCommand.release();
            } catch (Exception exc) {
                // The failure that stopped the chain is the one to report
                if (null == resultingException) {
                    resultingException = exc;
                } else {
                    resultingException.addSuppressed(exc);
                }
            }
        }

        if (null != resultingException)
            throw resultingException;

        return abortedOnPerform;
    }

    /**
     * The configured environments once everything (CNAME swap and termination included) is over
     */
    private List<DeploymentResult.Environment> describeEnvironments() {
        if (c.config.isSkipEnvironmentUpdates()) {
            return Collections.emptyList();
        }

        Set<String> names = new HashSet<>();

        for (String name : c.config.getEnvironmentName().replaceAll("\\s", "").split(",")) {
            names.add(name);

            if (c.config.isZeroDowntime()) {
                names.add(ZeroDowntime.alternateName(name));
            }
        }

        List<DeploymentResult.Environment> result = new ArrayList<>();

        try {
            for (EnvironmentDescription environment : c.getAwseb().describeEnvironments(r -> r
                    .applicationName(c.config.getApplicationName())
                    .includeDeleted(false)
            ).environments()) {
                if (names.contains(environment.environmentName())
                        && !StringUtils.startsWith(environment.statusAsString(), "Terminat")) {
                    result.add(new DeploymentResult.Environment(environment));
                }
            }
        } catch (Exception e) {
            // The deployment is over and went through: failing it now would only mislead
            c.getLogger().println(String.format(
                    "Unable to describe the environments for the result (%s): it lists none", e.getMessage()));

            return Collections.emptyList();
        }

        return result;
    }

    private void buildCommandList() {
        this.commandList = new ArrayList<>(Arrays.asList(
                new DeployerCommand.InitLogger(),
                new DeployerCommand.ValidateParameters(),
                new DeployerCommand.InitAWS()
        ));

        if (c.isCreateVersion()) {
            commandList.add(new BuildAndUploadArchive());

            commandList.add(new DeployerCommand.CreateApplicationVersion());
        } else {
            commandList.add(new DeployerCommand.CheckApplicationVersion());
        }

        if (!c.config.isSkipEnvironmentUpdates()) {
            if (c.config.isZeroDowntime()) {
                commandList.add(new ZeroDowntime());
            } else {
                commandList.add(new DeployerCommand.LookupEnvironmentId());

                commandList.add(new DeployerCommand.AbortPendingUpdates());

                commandList.add(new DeployerCommand.WaitForEnvironment(WaitFor.Status).withoutVersionCheck());

                commandList.add(new DeployerCommand.UpdateApplicationVersion());
            }

            // Zero downtime swaps the users over to the clone: it has to be healthy, whatever checkHealth says
            if (c.config.isCheckHealth() || c.config.isZeroDowntime()) {
                commandList.add(new DeployerCommand.WaitForEnvironment(WaitFor.Both));
            } else {
                commandList.add(new DeployerCommand.WaitForEnvironment(WaitFor.Status));
            }

            commandList.add(new DeployerCommand.MarkAsSuccessful());
        }
    }
}
