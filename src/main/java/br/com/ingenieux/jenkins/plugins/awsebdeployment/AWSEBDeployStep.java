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

import edu.umd.cs.findbugs.annotations.NonNull;
import hudson.AbortException;
import hudson.Extension;
import hudson.FilePath;
import hudson.Launcher;
import hudson.model.Item;
import hudson.model.Run;
import hudson.model.TaskListener;
import hudson.util.FormValidation;
import hudson.util.ListBoxModel;
import jenkins.model.Jenkins;
import org.jenkinsci.plugins.workflow.steps.Step;
import org.jenkinsci.plugins.workflow.steps.StepContext;
import org.jenkinsci.plugins.workflow.steps.StepDescriptor;
import org.jenkinsci.plugins.workflow.steps.StepExecution;
import org.jenkinsci.plugins.workflow.steps.SynchronousNonBlockingStepExecution;
import org.kohsuke.stapler.AncestorInPath;
import org.kohsuke.stapler.DataBoundConstructor;
import org.kohsuke.stapler.DataBoundSetter;
import org.kohsuke.stapler.QueryParameter;
import org.kohsuke.stapler.verb.POST;

import java.util.Map;
import java.util.Set;

import static org.apache.commons.lang3.StringUtils.isNotBlank;

/**
 * <code>awsebDeploy</code>: the same deployment as the <code>awsebDeployment</code> build step, for
 * Pipeline. It returns what it deployed (see {@link br.com.ingenieux.jenkins.plugins.awsebdeployment.cmd.DeploymentResult#toMap()}),
 * and with <code>versionLabel</code> it deploys an application version that already exists, so the
 * version that passed in one environment can be promoted to the next without being rebuilt.
 */
public class AWSEBDeployStep extends Step {

    private final AWSEBDeploymentConfig config = new AWSEBDeploymentConfig();

    private String versionLabel;

    @DataBoundConstructor
    public AWSEBDeployStep() {
    }

    AWSEBDeploymentConfig getConfig() {
        return config;
    }

    /**
     * An existing application version to deploy, instead of packaging and uploading a new one
     */
    @DataBoundSetter
    public void setVersionLabel(String versionLabel) {
        this.versionLabel = versionLabel;
    }

    public String getVersionLabel() {
        return versionLabel;
    }

    // FIELDLIST CHECK
    @DataBoundSetter
    public void setCredentialId(String credentialId) {
        config.setCredentialId(credentialId);
    }

    public String getCredentialId() {
        return config.getCredentialId();
    }

    @DataBoundSetter
    public void setAwsRegion(String awsRegion) {
        config.setAwsRegion(awsRegion);
    }

    public String getAwsRegion() {
        return config.getAwsRegion();
    }

    @DataBoundSetter
    public void setApplicationName(String applicationName) {
        config.setApplicationName(applicationName);
    }

    public String getApplicationName() {
        return config.getApplicationName();
    }

    @DataBoundSetter
    public void setEnvironmentName(String environmentName) {
        config.setEnvironmentName(environmentName);
    }

    public String getEnvironmentName() {
        return config.getEnvironmentName();
    }

    @DataBoundSetter
    public void setBucketName(String bucketName) {
        config.setBucketName(bucketName);
    }

    public String getBucketName() {
        return config.getBucketName();
    }

    @DataBoundSetter
    public void setKeyPrefix(String keyPrefix) {
        config.setKeyPrefix(keyPrefix);
    }

    public String getKeyPrefix() {
        return config.getKeyPrefix();
    }

    @DataBoundSetter
    public void setVersionLabelFormat(String versionLabelFormat) {
        config.setVersionLabelFormat(versionLabelFormat);
    }

    public String getVersionLabelFormat() {
        return config.getVersionLabelFormat();
    }

    @DataBoundSetter
    public void setVersionDescriptionFormat(String versionDescriptionFormat) {
        config.setVersionDescriptionFormat(versionDescriptionFormat);
    }

    public String getVersionDescriptionFormat() {
        return config.getVersionDescriptionFormat();
    }

    @DataBoundSetter
    public void setRootObject(String rootObject) {
        config.setRootObject(rootObject);
    }

    public String getRootObject() {
        return config.getRootObject();
    }

    @DataBoundSetter
    public void setIncludes(String includes) {
        config.setIncludes(includes);
    }

    public String getIncludes() {
        return config.getIncludes();
    }

    @DataBoundSetter
    public void setExcludes(String excludes) {
        config.setExcludes(excludes);
    }

    public String getExcludes() {
        return config.getExcludes();
    }

    @DataBoundSetter
    public void setZeroDowntime(boolean zeroDowntime) {
        config.setZeroDowntime(zeroDowntime);
    }

    public boolean isZeroDowntime() {
        return config.isZeroDowntime();
    }

    @DataBoundSetter
    public void setSleepTime(Integer sleepTime) {
        config.setSleepTime(sleepTime);
    }

    public Integer getSleepTime() {
        return config.getSleepTime();
    }

    @DataBoundSetter
    public void setCheckHealth(boolean checkHealth) {
        config.setCheckHealth(checkHealth);
    }

    public boolean isCheckHealth() {
        return config.isCheckHealth();
    }

    @DataBoundSetter
    public void setMaxAttempts(Integer maxAttempts) {
        config.setMaxAttempts(maxAttempts);
    }

    public Integer getMaxAttempts() {
        return config.getMaxAttempts();
    }

    @DataBoundSetter
    public void setSkipEnvironmentUpdates(boolean skipEnvironmentUpdates) {
        config.setSkipEnvironmentUpdates(skipEnvironmentUpdates);
    }

    public boolean isSkipEnvironmentUpdates() {
        return config.isSkipEnvironmentUpdates();
    }

    @Override
    public StepExecution start(StepContext context) throws Exception {
        return new Execution(this, context);
    }

    Map<String, Object> deploy(Run<?, ?> run, FilePath workspace, Launcher launcher, TaskListener listener)
            throws Exception {
        String existing = null;

        if (isNotBlank(versionLabel)) {
            if (isNotBlank(config.getVersionLabelFormat())) {
                throw new AbortException("Set either versionLabel (deploy an existing version) or versionLabelFormat (create one), not both");
            }

            existing = versionLabel.trim();
        }

        return new DeployerRunner(run, workspace, launcher, listener, config, existing).perform().toMap();
    }

    private static class Execution extends SynchronousNonBlockingStepExecution<Map<String, Object>> {
        private static final long serialVersionUID = 1L;

        private final transient AWSEBDeployStep step;

        Execution(AWSEBDeployStep step, StepContext context) {
            super(context);
            this.step = step;
        }

        @Override
        protected Map<String, Object> run() throws Exception {
            StepContext context = getContext();

            return step.deploy(context.get(Run.class), context.get(FilePath.class), context.get(Launcher.class),
                    context.get(TaskListener.class));
        }
    }

    /**
     * The form, its validation and its help are the build step's.
     */
    @Extension
    public static class DescriptorImpl extends StepDescriptor {
        @Override
        public String getFunctionName() {
            return "awsebDeploy";
        }

        @NonNull
        @Override
        public String getDisplayName() {
            return "Deploy to AWS Elastic Beanstalk";
        }

        @Override
        public Set<? extends Class<?>> getRequiredContext() {
            return Set.of(Run.class, FilePath.class, Launcher.class, TaskListener.class);
        }

        @Override
        public String getHelpFile(String fieldName) {
            String own = super.getHelpFile(fieldName);

            return null != own ? own : builder().getHelpFile(fieldName);
        }

        private static AWSEBDeploymentBuilder.DescriptorImpl builder() {
            return Jenkins.get().getDescriptorByType(AWSEBDeploymentBuilder.DescriptorImpl.class);
        }

        public ListBoxModel doFillCredentialIdItems(@AncestorInPath Item owner, @QueryParameter String credentialId) {
            return AWSEBDeploymentBuilder.DescriptorImpl.credentialItems(owner, credentialId);
        }

        public FormValidation doCheckAwsRegion(@QueryParameter String value) {
            return builder().doCheckAwsRegion(value);
        }

        public FormValidation doCheckApplicationName(@QueryParameter String value) {
            return builder().doCheckApplicationName(value);
        }

        public FormValidation doCheckEnvironmentName(@QueryParameter String value,
                                                     @QueryParameter boolean skipEnvironmentUpdates) {
            return builder().doCheckEnvironmentName(value, skipEnvironmentUpdates);
        }

        @POST
        public FormValidation doValidateCredentials(@AncestorInPath Item item, @QueryParameter String credentialId,
                                                    @QueryParameter String awsRegion) {
            return builder().doValidateCredentials(item, credentialId, awsRegion);
        }

        @POST
        public FormValidation doValidateCoordinates(@AncestorInPath Item item, @QueryParameter String credentialId,
                                                    @QueryParameter String awsRegion,
                                                    @QueryParameter String applicationName,
                                                    @QueryParameter String environmentName,
                                                    @QueryParameter boolean skipEnvironmentUpdates) {
            return builder().doValidateCoordinates(item, credentialId, awsRegion, applicationName, environmentName,
                    skipEnvironmentUpdates);
        }

        @POST
        public FormValidation doValidateUpload(@QueryParameter String applicationName, @QueryParameter String bucketName,
                                               @QueryParameter String keyPrefix,
                                               @QueryParameter String versionLabelFormat) {
            return builder().doValidateUpload(applicationName, bucketName, keyPrefix, versionLabelFormat);
        }
    }
}
