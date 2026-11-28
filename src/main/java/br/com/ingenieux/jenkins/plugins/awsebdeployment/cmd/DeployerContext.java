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

import br.com.ingenieux.jenkins.plugins.awsebdeployment.AWSEBDeploymentConfig;
import br.com.ingenieux.jenkins.plugins.awsebdeployment.Constants;
import hudson.FilePath;
import hudson.model.TaskListener;

import software.amazon.awssdk.services.elasticbeanstalk.ElasticBeanstalkClient;
import software.amazon.awssdk.services.s3.S3Client;

import java.io.PrintStream;
import java.io.Serializable;

public class DeployerContext implements Constants, Serializable {
    private static final long serialVersionUID = -1L;

    /**
     * Deployer Config
     */
    final AWSEBDeploymentConfig config;

    /**
     * Root File Object
     */
    final FilePath rootFileObject;

    /**
     * Listener
     */
    final TaskListener listener;

    /**
     * Credentials resolved on the controller, or null for the default AWS provider chain
     */
    final DeployerCredentials credentials;

    public DeployerContext(AWSEBDeploymentConfig config, FilePath rootFileObject, TaskListener listener,
                           DeployerCredentials credentials) {
        this.config = config;
        this.rootFileObject = rootFileObject;
        this.listener = listener;
        this.credentials = credentials;
    }

    /**
     * S3 Client
     */
    transient S3Client s3;

    /**
     * Elastic Beanstalk Client
     */
    transient ElasticBeanstalkClient awseb;

    /**
     * Logger Object
     */
    transient PrintStream logger;

    /**
     * Ids of the environments being deployed to, comma separated
     */
    String environmentId;

    /**
     * S3 Object Key
     */
    String objectKey;

    /**
     * S3 Object Path
     */
    String s3ObjectPath;

    /**
     * Version Label
     */
    String versionLabel;

    /**
     * Version Description
     */
    String versionDescription;

    /**
     * Successfull?
     */
    boolean successfulP;

    /**
     * False to deploy an application version that already exists: nothing is packaged or uploaded
     */
    boolean createVersion = true;

    public AWSEBDeploymentConfig getConfig() {
        return config;
    }

    public FilePath getRootFileObject() {
        return rootFileObject;
    }

    public TaskListener getListener() {
        return listener;
    }

    public DeployerCredentials getCredentials() {
        return credentials;
    }

    public S3Client getS3() {
        return s3;
    }

    public void setS3(S3Client s3) {
        this.s3 = s3;
    }

    public ElasticBeanstalkClient getAwseb() {
        return awseb;
    }

    public void setAwseb(ElasticBeanstalkClient awseb) {
        this.awseb = awseb;
    }

    public PrintStream getLogger() {
        return logger;
    }

    public void setLogger(PrintStream logger) {
        this.logger = logger;
    }

    public String getEnvironmentId() {
        return environmentId;
    }

    public void setEnvironmentId(String environmentId) {
        this.environmentId = environmentId;
    }

    public String getObjectKey() {
        return objectKey;
    }

    public void setObjectKey(String objectKey) {
        this.objectKey = objectKey;
    }

    public String getS3ObjectPath() {
        return s3ObjectPath;
    }

    public void setS3ObjectPath(String s3ObjectPath) {
        this.s3ObjectPath = s3ObjectPath;
    }

    public String getVersionLabel() {
        return versionLabel;
    }

    public void setVersionLabel(String versionLabel) {
        this.versionLabel = versionLabel;
    }

    public String getVersionDescription() {
        return versionDescription;
    }

    public void setVersionDescription(String versionDescription) {
        this.versionDescription = versionDescription;
    }

    public boolean isCreateVersion() {
        return createVersion;
    }

    public void setCreateVersion(boolean createVersion) {
        this.createVersion = createVersion;
    }

    public boolean isSuccessfulP() {
        return successfulP;
    }

    public void setSuccessfulP(boolean successfulP) {
        this.successfulP = successfulP;
    }
}
