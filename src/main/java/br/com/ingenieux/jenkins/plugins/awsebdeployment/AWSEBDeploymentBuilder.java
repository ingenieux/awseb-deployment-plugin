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

package br.com.ingenieux.jenkins.plugins.awsebdeployment;

import com.cloudbees.jenkins.plugins.awscredentials.AmazonWebServicesCredentials;
import com.cloudbees.plugins.credentials.common.StandardListBoxModel;
import edu.umd.cs.findbugs.annotations.NonNull;
import hudson.Extension;
import hudson.FilePath;
import hudson.Launcher;
import hudson.Util;
import hudson.model.AbstractProject;
import hudson.model.Item;
import hudson.model.Run;
import hudson.model.TaskListener;
import hudson.security.ACL;
import hudson.tasks.BuildStepDescriptor;
import hudson.tasks.BuildStepMonitor;
import hudson.tasks.Builder;
import hudson.util.FormValidation;
import hudson.util.ListBoxModel;
import jenkins.model.Jenkins;
import jenkins.tasks.SimpleBuildStep;
import org.jenkinsci.Symbol;
import org.kohsuke.stapler.AncestorInPath;
import org.kohsuke.stapler.DataBoundConstructor;
import org.kohsuke.stapler.DataBoundSetter;
import org.kohsuke.stapler.QueryParameter;
import org.kohsuke.stapler.verb.POST;
import software.amazon.awssdk.services.elasticbeanstalk.ElasticBeanstalkClient;
import software.amazon.awssdk.services.elasticbeanstalk.model.ApplicationDescription;
import software.amazon.awssdk.services.elasticbeanstalk.model.EnvironmentDescription;
import software.amazon.awssdk.services.s3.S3Client;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static org.apache.commons.lang3.StringUtils.defaultIfBlank;

/**
 * AWS Elastic Beanstalk Deployment
 */
public class AWSEBDeploymentBuilder extends Builder implements SimpleBuildStep {
    /**
     * Persisted as a nested &lt;config&gt; element since 0.3.20
     */
    private AWSEBDeploymentConfig config;

    /*
     * Up to 0.3.19 the settings were persisted as direct children of the builder element. They are only
     * read here (transient: XStream reads but never writes them) and moved into config by readResolve().
     */
    @Deprecated
    private transient String credentialId;
    @Deprecated
    private transient String awsRegion;
    @Deprecated
    private transient String applicationName;
    @Deprecated
    private transient String environmentName;
    @Deprecated
    private transient String bucketName;
    @Deprecated
    private transient String keyPrefix;
    @Deprecated
    private transient String versionLabelFormat;
    @Deprecated
    private transient String versionDescriptionFormat;
    @Deprecated
    private transient String rootObject;
    @Deprecated
    private transient String includes;
    @Deprecated
    private transient String excludes;
    @Deprecated
    private transient boolean zeroDowntime;
    @Deprecated
    private transient Integer sleepTime;
    @Deprecated
    private transient boolean checkHealth;
    @Deprecated
    private transient Integer maxAttempts;

    @DataBoundConstructor
    public AWSEBDeploymentBuilder() {
        this(null);
    }

    public AWSEBDeploymentBuilder(AWSEBDeploymentConfig config) {
        if (null == config) {
            config = new AWSEBDeploymentConfig();
        }

        this.config = config;
    }

    /**
     * Migrates job configurations saved by 0.3.19 and older
     */
    public AWSEBDeploymentConfig getConfig() {
        return config;
    }

    protected Object readResolve() {
        if (null == config) {
            // FIELDLIST CHECK
            config = AWSEBDeploymentConfig.builder()
                    .credentialId(credentialId)
                    .awsRegion(awsRegion)
                    .applicationName(applicationName)
                    .environmentName(environmentName)
                    .bucketName(bucketName)
                    .keyPrefix(keyPrefix)
                    .versionLabelFormat(versionLabelFormat)
                    .versionDescriptionFormat(versionDescriptionFormat)
                    .rootObject(rootObject)
                    .includes(includes)
                    .excludes(excludes)
                    .zeroDowntime(zeroDowntime)
                    .sleepTime(sleepTime)
                    .checkHealth(checkHealth)
                    .maxAttempts(maxAttempts)
                    .build();
        }

        return this;
    }

    /*
     // FIELDLIST CHECK
     */

    @DataBoundSetter
    public void setSkipEnvironmentUpdates(boolean skipEnvironmentUpdates) {
        config.setSkipEnvironmentUpdates(skipEnvironmentUpdates);
    }

    @DataBoundSetter
    public void setMaxAttempts(Integer maxAttempts) {
        config.setMaxAttempts(maxAttempts);
    }

    @DataBoundSetter
    public void setCheckHealth(boolean checkHealth) {
        config.setCheckHealth(checkHealth);
    }

    @DataBoundSetter
    public void setSleepTime(Integer sleepTime) {
        config.setSleepTime(sleepTime);
    }

    @DataBoundSetter
    public void setZeroDowntime(boolean zeroDowntime) {
        config.setZeroDowntime(zeroDowntime);
    }

    @DataBoundSetter
    public void setExcludes(String excludes) {
        config.setExcludes(excludes);
    }

    @DataBoundSetter
    public void setIncludes(String includes) {
        config.setIncludes(includes);
    }

    @DataBoundSetter
    public void setRootObject(String rootObject) {
        config.setRootObject(rootObject);
    }

    @DataBoundSetter
    public void setVersionDescriptionFormat(String versionDescriptionFormat) {
        config.setVersionDescriptionFormat(versionDescriptionFormat);
    }

    @DataBoundSetter
    public void setVersionLabelFormat(String versionLabelFormat) {
        config.setVersionLabelFormat(versionLabelFormat);
    }

    @DataBoundSetter
    public void setKeyPrefix(String keyPrefix) {
        config.setKeyPrefix(keyPrefix);
    }

    @DataBoundSetter
    public void setBucketName(String bucketName) {
        config.setBucketName(bucketName);
    }

    @DataBoundSetter
    public void setEnvironmentName(String environmentName) {
        config.setEnvironmentName(environmentName);
    }

    @DataBoundSetter
    public void setApplicationName(String applicationName) {
        config.setApplicationName(applicationName);
    }

    @DataBoundSetter
    public void setAwsRegion(String awsRegion) {
        config.setAwsRegion(awsRegion);
    }

    @DataBoundSetter
    public void setCredentialId(String credentialId) {
        config.setCredentialId(credentialId);
    }

    public boolean isSkipEnvironmentUpdates() {
        return config.isSkipEnvironmentUpdates();
    }

    public Integer getMaxAttempts() {
        return config.getMaxAttempts();
    }

    public boolean isCheckHealth() {
        return config.isCheckHealth();
    }

    public Integer getSleepTime() {
        return config.getSleepTime();
    }

    public boolean isZeroDowntime() {
        return config.isZeroDowntime();
    }

    public String getExcludes() {
        return config.getExcludes();
    }

    public String getIncludes() {
        return config.getIncludes();
    }

    public String getRootObject() {
        return config.getRootObject();
    }

    public String getVersionDescriptionFormat() {
        return config.getVersionDescriptionFormat();
    }

    public String getVersionLabelFormat() {
        return config.getVersionLabelFormat();
    }

    public String getKeyPrefix() {
        return config.getKeyPrefix();
    }

    public String getBucketName() {
        return config.getBucketName();
    }

    public String getEnvironmentName() {
        return config.getEnvironmentName();
    }

    public String getApplicationName() {
        return config.getApplicationName();
    }

    public String getAwsRegion() {
        return config.getAwsRegion();
    }

    public String getCredentialId() {
        return config.getCredentialId();
    }

    @Override
    public void perform(@NonNull Run<?, ?> build, @NonNull FilePath ws, @NonNull Launcher launcher,
                        @NonNull TaskListener listener) throws InterruptedException, IOException {
        try {
            new DeployerRunner(build, ws, launcher, listener, config, null).perform();
        } catch (InterruptedException | IOException exc) {
            // AbortException included: an expected failure, reported without a stack trace
            throw exc;
        } catch (Exception exc) {
            throw new IOException("Deployment Failure", exc);
        }
    }

    public BuildStepMonitor getRequiredMonitorService() {
        return BuildStepMonitor.NONE;
    }

    // Overridden for better type safety.
    // If your plugin doesn't really define any property on Descriptor,
    // you don't have to do this.
    @Override
    public DescriptorImpl getDescriptor() {
        return (DescriptorImpl) super.getDescriptor();
    }

    @Extension
    @Symbol("awsebDeployment")
    public static final class DescriptorImpl extends BuildStepDescriptor<Builder> {
        @SuppressWarnings("rawtypes")
        @Override
        public boolean isApplicable(Class<? extends AbstractProject> aClass) {
            return true;
        }

        @NonNull
        @Override
        public String getDisplayName() {
            return "AWS Elastic Beanstalk";
        }

        public ListBoxModel doFillCredentialIdItems(@AncestorInPath Item owner,
                                                    @QueryParameter String credentialId) {
            return credentialItems(owner, credentialId);
        }

        static ListBoxModel credentialItems(Item owner, String credentialId) {
            StandardListBoxModel result = new StandardListBoxModel();

            if (owner == null ? !Jenkins.get().hasPermission(Jenkins.ADMINISTER)
                    : !owner.hasPermission(Item.EXTENDED_READ) && !owner.hasPermission(Item.CONFIGURE)) {
                return result.includeCurrentValue(credentialId);
            }

            return result
                    .includeEmptyValue()
                    .includeAs(ACL.SYSTEM2, owner, AmazonWebServicesCredentials.class)
                    .includeCurrentValue(credentialId);
        }

        /**
         * The validation buttons call AWS with the selected credentials: only job configurers may use them
         */
        static void checkConfigurePermission(Item item) {
            if (item == null) {
                Jenkins.get().checkPermission(Jenkins.ADMINISTER);
            } else {
                item.checkPermission(Item.CONFIGURE);
            }
        }

        public FormValidation doCheckAwsRegion(@QueryParameter String value) {
            value = Util.fixNull(value);

            if (value.contains("$")) {
                return FormValidation.warning("Validation skipped due to parameter usage ('$')");
            }

            // us-east-1, us-gov-west-1, us-isob-east-1...
            if (!value.matches("^[a-z]{2}(-[a-z]+)+-\\d+$")) {
                return FormValidation.error("Doesn't look like a region, like {place}-{cardinal}-{number}");
            }
            return FormValidation.ok();
        }

        public FormValidation doCheckApplicationName(@QueryParameter String value) {
            value = Util.fixNull(value);

            if (value.contains("$")) {
                return FormValidation.warning("Validation skipped due to parameter usage ('$')");
            }

            int valueLen = value.length();
            if (valueLen == 0 || valueLen > 100) {
                return FormValidation.error("Application Names must have between 1-100 characters");
            }
            return FormValidation.ok();
        }

        public FormValidation doCheckEnvironmentName(@QueryParameter String value, @QueryParameter boolean skipEnvironmentUpdates) {
            if (skipEnvironmentUpdates) {
                return FormValidation.ok("Environment Updates Skipped");
            }

            value = Util.fixNull(value);

            if (value.contains("$")) {
                return FormValidation.warning("Validation skipped due to parameter usage ('$')");
            }

            if (value.contains(",")) {
                if (!value.matches("^[\\p{Alpha}[\\p{Alnum}\\-]{0,39}]+(,\\p{Space}*[\\p{Alpha}[\\p{Alnum}\\-]{0,39}]+)*$") || value.endsWith("-")) {
                    return FormValidation.error(
                            "Doesn't look like properly comma separated environment names. Each must be from 4 to 40 characters in length. The name can contain only letters, numbers, and hyphens. It cannot start or end with a hyphen");
                }
            } else {
                if (!value.matches("^\\p{Alpha}[\\p{Alnum}\\-]{0,39}$") || value.endsWith("-")) {
                    return FormValidation.error(
                            "Doesn't look like an environment name. Must be from 4 to 40 characters in length. The name can contain only letters, numbers, and hyphens. It cannot start or end with a hyphen");
                }
            }

            return FormValidation.ok();
        }

        @POST
        public FormValidation doValidateCredentials(
                @AncestorInPath Item item,
                @QueryParameter("credentialId") final String credentialId,
                @QueryParameter final String awsRegion) {
            checkConfigurePermission(item);

            for (String value : Arrays.asList(credentialId, awsRegion)) {
                if (Util.fixNull(value).contains("$")) {
                    return FormValidation.warning("Validation skipped due to parameter usage ('$')");
                }
            }

            try {
                AWSClientFactory factory = AWSClientFactory.getClientFactory(credentialId, awsRegion, item);

                try (S3Client s3 = factory.s3(); ElasticBeanstalkClient awseb = factory.elasticBeanstalk()) {
                    return describeAccount(s3, awseb);
                }
            } catch (Exception exc) {
                return FormValidation.error(exc, "Failure");
            }
        }

        static FormValidation describeAccount(S3Client s3, ElasticBeanstalkClient awseb) {
            int buckets = s3.listBuckets().buckets().size();

            List<String> applications = awseb.describeApplications().applications().stream()
                    .map(ApplicationDescription::applicationName)
                    .collect(Collectors.toList());

            // Plain text: Jenkins escapes it and turns the line breaks into <br>
            return FormValidation.ok("Amazon S3: %d buckets found\nAWS Elastic Beanstalk: %d applications found (%s)",
                    buckets, applications.size(), String.join(", ", applications));
        }

        @POST
        public FormValidation doValidateCoordinates(@AncestorInPath Item item,
                                                    @QueryParameter("credentialId") String credentialId,
                                                    @QueryParameter("awsRegion") String awsRegion,
                                                    @QueryParameter("applicationName") String applicationName,
                                                    @QueryParameter("environmentName") String environmentName,
                                                    @QueryParameter("skipEnvironmentUpdates") boolean skipEnvironmentUpdates) {
            checkConfigurePermission(item);

            if (skipEnvironmentUpdates) {
                return FormValidation.ok("Skipping Environment Updates");
            }


            for (String value : Arrays
                    .asList(credentialId, awsRegion, applicationName, environmentName)) {
                if (Util.fixNull(value).contains("$")) {
                    return FormValidation.warning("Validation skipped due to parameter usage ('$')");
                }
            }

            try (ElasticBeanstalkClient awseb =
                         AWSClientFactory.getClientFactory(credentialId, awsRegion, item).elasticBeanstalk()) {
                return findEnvironments(awseb, applicationName, environmentName);
            } catch (Exception exc) {
                return FormValidation.error(exc, "Failure");
            }
        }

        static FormValidation findEnvironments(ElasticBeanstalkClient awseb, String applicationName,
                                               String environmentName) {
            List<String> environmentNames = Arrays.asList(Util.fixNull(environmentName).replaceAll("\\s", "").split(","));

            List<String> environmentIds = awseb.describeEnvironments(r -> r
                            .applicationName(applicationName)
                            .includeDeleted(false)
                            .environmentNames(environmentNames))
                    .environments().stream()
                    .map(EnvironmentDescription::environmentId)
                    .collect(Collectors.toList());

            if (environmentIds.size() != environmentNames.size()) {
                return FormValidation.error("Found %d of %d environments (environmentIds: %s)",
                        environmentIds.size(), environmentNames.size(), String.join(", ", environmentIds));
            }

            return FormValidation.ok("Environment found (environmentIds: %s)", String.join(", ", environmentIds));
        }

        @POST
        public FormValidation doValidateUpload(@QueryParameter("applicationName") String applicationName,
                                               @QueryParameter("bucketName") String bucketName,
                                               @QueryParameter("keyPrefix") String keyPrefix,
                                               @QueryParameter("versionLabelFormat") String versionLabelFormat) {

            String objectKey = Utils.formatPath("%s/%s-%s.zip",
                    defaultIfBlank(keyPrefix, "<ERROR: MISSING KEY PREFIX>"),
                    defaultIfBlank(applicationName, "<ERROR: MISSING APPLICATION NAME>"),
                    defaultIfBlank(versionLabelFormat, "<ERROR: MISSING VERSION LABEL FORMAT>"));

            // Plain text on purpose: Jenkins escapes it, so nothing typed in the form ends up as markup
            return FormValidation.ok("Your object will be uploaded to S3 as: s3://%s/%s (note replacements will apply)",
                    defaultIfBlank(bucketName, "[default account bucket for region]"), objectKey);
        }
    }

}
