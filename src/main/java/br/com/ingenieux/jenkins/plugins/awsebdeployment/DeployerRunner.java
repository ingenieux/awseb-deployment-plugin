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

import br.com.ingenieux.jenkins.plugins.awsebdeployment.cmd.DeployerContext;
import br.com.ingenieux.jenkins.plugins.awsebdeployment.cmd.DeployerCredentials;
import br.com.ingenieux.jenkins.plugins.awsebdeployment.cmd.DeploymentResult;
import hudson.AbortException;
import hudson.FilePath;
import hudson.Launcher;
import hudson.model.Run;
import hudson.model.TaskListener;
import hudson.remoting.VirtualChannel;

import static org.apache.commons.lang3.StringUtils.isNotBlank;

/**
 * Controller side of a deployment, shared by the build step and the Pipeline step
 */
class DeployerRunner {
    private final Run<?, ?> build;

    private final Launcher launcher;

    private final TaskListener listener;

    private final FilePath workspace;

    private final AWSEBDeploymentConfig config;

    private final String existingVersionLabel;

    /**
     * @param existingVersionLabel an application version to deploy as it is, or null to package and
     *                             upload a new one
     */
    DeployerRunner(Run<?, ?> build, FilePath ws, Launcher launcher, TaskListener listener,
                   AWSEBDeploymentConfig config, String existingVersionLabel) {
        this.build = build;
        this.launcher = launcher;
        this.listener = listener;
        this.workspace = ws;
        this.config = config;
        this.existingVersionLabel = existingVersionLabel;
    }

    DeploymentResult perform() throws Exception {
        AWSEBDeploymentConfig config = this.config.replacedCopy(new Utils.Replacer(build, workspace, listener));

        if (null != existingVersionLabel) {
            config.setVersionLabelFormat(existingVersionLabel);
        }

        FilePath rootFileObject = new FilePath(this.workspace, config.getRootObject());

        // Credentials are resolved here, on the controller: the chain below may run on an agent, where
        // there is no Jenkins instance to look them up in. Blank means "default AWS provider chain of
        // whichever node runs the step".
        DeployerCredentials credentials = null;

        if (isNotBlank(config.getCredentialId())) {
            credentials = DeployerCredentials.from(
                    AWSClientFactory.lookupNamedCredential(config.getCredentialId(), build).resolveCredentials());
        }

        DeployerContext deployerContext = new DeployerContext(config, rootFileObject, listener, credentials);

        deployerContext.setCreateVersion(null == existingVersionLabel);

        VirtualChannel channel = launcher.getChannel();

        if (null == channel)
            throw new AbortException("Agent is offline: no channel to run the deployment on");

        // Rethrows whatever the chain threw on the node, and cancels it there when the build is aborted
        return channel.call(new SlaveDeployerCallable(deployerContext));
    }
}
