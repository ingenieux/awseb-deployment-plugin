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

import software.amazon.awssdk.services.elasticbeanstalk.model.EnvironmentDescription;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a deployment did, brought back from the node that ran it. The Pipeline step returns it as a
 * plain map, so that a Jenkinsfile can read it in the sandbox without any whitelisting.
 */
public final class DeploymentResult implements Serializable {
    private static final long serialVersionUID = 1L;

    private final String applicationName;

    private final String versionLabel;

    private final String bucketName;

    private final String objectKey;

    private final boolean versionCreated;

    private final boolean upToDate;

    private final ArrayList<Environment> environments;

    DeploymentResult(DeployerContext c, boolean upToDate, List<Environment> environments) {
        this.applicationName = c.getConfig().getApplicationName();
        this.versionLabel = c.getVersionLabel();
        this.versionCreated = c.isCreateVersion();
        this.bucketName = versionCreated ? c.getConfig().getBucketName() : null;
        this.objectKey = versionCreated ? c.getObjectKey() : null;
        this.upToDate = upToDate;
        this.environments = new ArrayList<>(environments);
    }

    public String getApplicationName() {
        return applicationName;
    }

    public String getVersionLabel() {
        return versionLabel;
    }

    /**
     * Null when an existing version was deployed
     */
    public String getBucketName() {
        return bucketName;
    }

    /**
     * Null when an existing version was deployed
     */
    public String getObjectKey() {
        return objectKey;
    }

    public boolean isVersionCreated() {
        return versionCreated;
    }

    /**
     * Every environment already ran the version: nothing was updated
     */
    public boolean isUpToDate() {
        return upToDate;
    }

    /**
     * The configured environments as they are once the deployment is over, empty when environment
     * updates are skipped
     */
    public List<Environment> getEnvironments() {
        return new ArrayList<>(environments);
    }

    public Map<String, Object> toMap() {
        List<Map<String, Object>> list = new ArrayList<>();

        for (Environment environment : environments) {
            list.add(environment.toMap());
        }

        Map<String, Object> map = new LinkedHashMap<>();
        map.put("applicationName", applicationName);
        map.put("versionLabel", versionLabel);
        map.put("versionCreated", versionCreated);
        map.put("bucketName", bucketName);
        map.put("objectKey", objectKey);
        map.put("upToDate", upToDate);
        map.put("environments", list);
        return map;
    }

    public static final class Environment implements Serializable {
        private static final long serialVersionUID = 1L;

        private final String id;

        private final String name;

        private final String cname;

        private final String versionLabel;

        private final String status;

        private final String health;

        Environment(EnvironmentDescription description) {
            this.id = description.environmentId();
            this.name = description.environmentName();
            this.cname = description.cname();
            this.versionLabel = description.versionLabel();
            this.status = description.statusAsString();
            this.health = description.healthAsString();
        }

        public String getId() {
            return id;
        }

        public String getName() {
            return name;
        }

        public String getCname() {
            return cname;
        }

        public String getVersionLabel() {
            return versionLabel;
        }

        public String getStatus() {
            return status;
        }

        public String getHealth() {
            return health;
        }

        Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("id", id);
            map.put("name", name);
            map.put("cname", cname);
            map.put("versionLabel", versionLabel);
            map.put("status", status);
            map.put("health", health);
            return map;
        }
    }
}
