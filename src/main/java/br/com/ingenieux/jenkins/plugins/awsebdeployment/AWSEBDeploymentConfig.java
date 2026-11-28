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

import org.apache.commons.lang3.StringUtils;
import org.jenkinsci.plugins.tokenmacro.MacroEvaluationException;

import java.io.IOException;
import java.io.Serializable;
import java.util.Objects;

/**
 * Every setting of a deployment. Persisted by XStream as the &lt;config&gt; element of the builder:
 * renaming a field breaks saved jobs.
 */
public class AWSEBDeploymentConfig implements Serializable {
    private static final long serialVersionUID = 1L;

    /**
     * Unique per build, e.g. jenkins-my-job-42
     */
    static final String DEFAULT_VERSION_LABEL_FORMAT = "${BUILD_TAG}";

    /**
     * The workspace
     */
    static final String DEFAULT_ROOT_OBJECT = ".";

    // FIELDLIST CHECK
    /**
     * Credentials id, blank for the default AWS provider chain of the node
     */
    private String credentialId;

    /**
     * AWS Region
     */
    private String awsRegion;

    /**
     * Application Name
     */
    private String applicationName;

    /**
     * Environment Name(s), comma separated
     */
    private String environmentName;

    /**
     * Bucket Name
     */
    private String bucketName;

    /**
     * Key Prefix
     */
    private String keyPrefix;

    /**
     * Version Label Format
     */
    private String versionLabelFormat;

    /**
     * Version Description Format
     */
    private String versionDescriptionFormat;

    /**
     * Root Object
     */
    private String rootObject;

    /**
     * Includes
     */
    private String includes;

    /**
     * Excludes
     */
    private String excludes;

    /**
     * Zero Downtime
     */
    private boolean zeroDowntime;

    /**
     * Deployment Sleep Time
     */
    private Integer sleepTime;

    /**
     * Check Health
     */
    private boolean checkHealth;

    /**
     * Max Number Of Attempts
     */
    private Integer maxAttempts;

    /**
     * Skip Environment Updates?
     */
    private boolean skipEnvironmentUpdates;

    public AWSEBDeploymentConfig() {
    }

    public static Builder builder() {
        return new Builder();
    }

    public String getCredentialId() {
        return credentialId;
    }

    public void setCredentialId(String credentialId) {
        this.credentialId = credentialId;
    }

    public String getAwsRegion() {
        return awsRegion;
    }

    public void setAwsRegion(String awsRegion) {
        this.awsRegion = awsRegion;
    }

    public String getApplicationName() {
        return applicationName;
    }

    public void setApplicationName(String applicationName) {
        this.applicationName = applicationName;
    }

    public String getEnvironmentName() {
        return environmentName;
    }

    public void setEnvironmentName(String environmentName) {
        this.environmentName = environmentName;
    }

    public String getBucketName() {
        return bucketName;
    }

    public void setBucketName(String bucketName) {
        this.bucketName = bucketName;
    }

    public String getKeyPrefix() {
        return keyPrefix;
    }

    public void setKeyPrefix(String keyPrefix) {
        this.keyPrefix = keyPrefix;
    }

    public String getVersionLabelFormat() {
        return versionLabelFormat;
    }

    public void setVersionLabelFormat(String versionLabelFormat) {
        this.versionLabelFormat = versionLabelFormat;
    }

    public String getVersionDescriptionFormat() {
        return versionDescriptionFormat;
    }

    public void setVersionDescriptionFormat(String versionDescriptionFormat) {
        this.versionDescriptionFormat = versionDescriptionFormat;
    }

    public String getRootObject() {
        return rootObject;
    }

    public void setRootObject(String rootObject) {
        this.rootObject = rootObject;
    }

    public String getIncludes() {
        return includes;
    }

    public void setIncludes(String includes) {
        this.includes = includes;
    }

    public String getExcludes() {
        return excludes;
    }

    public void setExcludes(String excludes) {
        this.excludes = excludes;
    }

    public boolean isZeroDowntime() {
        return zeroDowntime;
    }

    public void setZeroDowntime(boolean zeroDowntime) {
        this.zeroDowntime = zeroDowntime;
    }

    public Integer getSleepTime() {
        return sleepTime;
    }

    public void setSleepTime(Integer sleepTime) {
        this.sleepTime = sleepTime;
    }

    public boolean isCheckHealth() {
        return checkHealth;
    }

    public void setCheckHealth(boolean checkHealth) {
        this.checkHealth = checkHealth;
    }

    public Integer getMaxAttempts() {
        return maxAttempts;
    }

    public void setMaxAttempts(Integer maxAttempts) {
        this.maxAttempts = maxAttempts;
    }

    public boolean isSkipEnvironmentUpdates() {
        return skipEnvironmentUpdates;
    }

    public void setSkipEnvironmentUpdates(boolean skipEnvironmentUpdates) {
        this.skipEnvironmentUpdates = skipEnvironmentUpdates;
    }

    /**
     * Copy Factory. Also where the settings a Pipeline call may leave out get their defaults: the stored
     * configuration is left as the user wrote it.
     *
     * @param r replacer
     * @return replaced copy
     */
    AWSEBDeploymentConfig replacedCopy(Utils.Replacer r) throws MacroEvaluationException, IOException, InterruptedException {
        // FIELDLIST CHECK
        return AWSEBDeploymentConfig.builder()
                .credentialId(r.r(this.credentialId))
                .awsRegion(r.r(this.awsRegion))
                .applicationName(r.r(this.applicationName))
                .environmentName(r.r(this.environmentName))
                .bucketName(r.r(this.bucketName))
                .keyPrefix(r.r(StringUtils.defaultString(this.keyPrefix)))
                .versionLabelFormat(r.r(StringUtils.defaultIfBlank(this.versionLabelFormat, DEFAULT_VERSION_LABEL_FORMAT)))
                .versionDescriptionFormat(r.r(this.versionDescriptionFormat))
                .rootObject(r.r(StringUtils.defaultIfBlank(this.rootObject, DEFAULT_ROOT_OBJECT)))
                .includes(r.r(this.includes))
                .excludes(r.r(this.excludes))
                .zeroDowntime(this.zeroDowntime)
                .sleepTime(this.sleepTime)
                .checkHealth(this.checkHealth)
                .maxAttempts(this.maxAttempts)
                .skipEnvironmentUpdates(this.skipEnvironmentUpdates)
                .build();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }

        if (!(o instanceof AWSEBDeploymentConfig)) {
            return false;
        }

        AWSEBDeploymentConfig that = (AWSEBDeploymentConfig) o;

        // FIELDLIST CHECK
        return Objects.equals(credentialId, that.credentialId)
                && Objects.equals(awsRegion, that.awsRegion)
                && Objects.equals(applicationName, that.applicationName)
                && Objects.equals(environmentName, that.environmentName)
                && Objects.equals(bucketName, that.bucketName)
                && Objects.equals(keyPrefix, that.keyPrefix)
                && Objects.equals(versionLabelFormat, that.versionLabelFormat)
                && Objects.equals(versionDescriptionFormat, that.versionDescriptionFormat)
                && Objects.equals(rootObject, that.rootObject)
                && Objects.equals(includes, that.includes)
                && Objects.equals(excludes, that.excludes)
                && zeroDowntime == that.zeroDowntime
                && Objects.equals(sleepTime, that.sleepTime)
                && checkHealth == that.checkHealth
                && Objects.equals(maxAttempts, that.maxAttempts)
                && skipEnvironmentUpdates == that.skipEnvironmentUpdates;
    }

    @Override
    public int hashCode() {
        // FIELDLIST CHECK
        return Objects.hash(credentialId, awsRegion, applicationName, environmentName, bucketName, keyPrefix, versionLabelFormat, versionDescriptionFormat, rootObject, includes, excludes, zeroDowntime, sleepTime, checkHealth, maxAttempts, skipEnvironmentUpdates);
    }

    @Override
    public String toString() {
        // FIELDLIST CHECK
        return "AWSEBDeploymentConfig("
                + "credentialId=" + credentialId
                + ", awsRegion=" + awsRegion
                + ", applicationName=" + applicationName
                + ", environmentName=" + environmentName
                + ", bucketName=" + bucketName
                + ", keyPrefix=" + keyPrefix
                + ", versionLabelFormat=" + versionLabelFormat
                + ", versionDescriptionFormat=" + versionDescriptionFormat
                + ", rootObject=" + rootObject
                + ", includes=" + includes
                + ", excludes=" + excludes
                + ", zeroDowntime=" + zeroDowntime
                + ", sleepTime=" + sleepTime
                + ", checkHealth=" + checkHealth
                + ", maxAttempts=" + maxAttempts
                + ", skipEnvironmentUpdates=" + skipEnvironmentUpdates
                + ")";
    }

    public static final class Builder {
        private final AWSEBDeploymentConfig config = new AWSEBDeploymentConfig();

        private Builder() {
        }

        public Builder credentialId(String credentialId) {
            config.credentialId = credentialId;
            return this;
        }

        public Builder awsRegion(String awsRegion) {
            config.awsRegion = awsRegion;
            return this;
        }

        public Builder applicationName(String applicationName) {
            config.applicationName = applicationName;
            return this;
        }

        public Builder environmentName(String environmentName) {
            config.environmentName = environmentName;
            return this;
        }

        public Builder bucketName(String bucketName) {
            config.bucketName = bucketName;
            return this;
        }

        public Builder keyPrefix(String keyPrefix) {
            config.keyPrefix = keyPrefix;
            return this;
        }

        public Builder versionLabelFormat(String versionLabelFormat) {
            config.versionLabelFormat = versionLabelFormat;
            return this;
        }

        public Builder versionDescriptionFormat(String versionDescriptionFormat) {
            config.versionDescriptionFormat = versionDescriptionFormat;
            return this;
        }

        public Builder rootObject(String rootObject) {
            config.rootObject = rootObject;
            return this;
        }

        public Builder includes(String includes) {
            config.includes = includes;
            return this;
        }

        public Builder excludes(String excludes) {
            config.excludes = excludes;
            return this;
        }

        public Builder zeroDowntime(boolean zeroDowntime) {
            config.zeroDowntime = zeroDowntime;
            return this;
        }

        public Builder sleepTime(Integer sleepTime) {
            config.sleepTime = sleepTime;
            return this;
        }

        public Builder checkHealth(boolean checkHealth) {
            config.checkHealth = checkHealth;
            return this;
        }

        public Builder maxAttempts(Integer maxAttempts) {
            config.maxAttempts = maxAttempts;
            return this;
        }

        public Builder skipEnvironmentUpdates(boolean skipEnvironmentUpdates) {
            config.skipEnvironmentUpdates = skipEnvironmentUpdates;
            return this;
        }

        /**
         * The builder must not be used after this
         */
        public AWSEBDeploymentConfig build() {
            return config;
        }
    }
}
