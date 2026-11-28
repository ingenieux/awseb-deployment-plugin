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

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import software.amazon.awssdk.services.elasticbeanstalk.ElasticBeanstalkClient;
import software.amazon.awssdk.services.elasticbeanstalk.model.AbortEnvironmentUpdateRequest;
import software.amazon.awssdk.services.elasticbeanstalk.model.AbortEnvironmentUpdateResponse;
import software.amazon.awssdk.services.elasticbeanstalk.model.CreateApplicationVersionRequest;
import software.amazon.awssdk.services.elasticbeanstalk.model.CreateApplicationVersionResponse;
import software.amazon.awssdk.services.elasticbeanstalk.model.CreateConfigurationTemplateRequest;
import software.amazon.awssdk.services.elasticbeanstalk.model.CreateConfigurationTemplateResponse;
import software.amazon.awssdk.services.elasticbeanstalk.model.CreateEnvironmentRequest;
import software.amazon.awssdk.services.elasticbeanstalk.model.CreateEnvironmentResponse;
import software.amazon.awssdk.services.elasticbeanstalk.model.CreateStorageLocationRequest;
import software.amazon.awssdk.services.elasticbeanstalk.model.CreateStorageLocationResponse;
import software.amazon.awssdk.services.elasticbeanstalk.model.DeleteConfigurationTemplateRequest;
import software.amazon.awssdk.services.elasticbeanstalk.model.DeleteConfigurationTemplateResponse;
import software.amazon.awssdk.services.elasticbeanstalk.model.DescribeApplicationVersionsRequest;
import software.amazon.awssdk.services.elasticbeanstalk.model.DescribeApplicationVersionsResponse;
import software.amazon.awssdk.services.elasticbeanstalk.model.DescribeApplicationsRequest;
import software.amazon.awssdk.services.elasticbeanstalk.model.DescribeApplicationsResponse;
import software.amazon.awssdk.services.elasticbeanstalk.model.DescribeEnvironmentsRequest;
import software.amazon.awssdk.services.elasticbeanstalk.model.DescribeEnvironmentsResponse;
import software.amazon.awssdk.services.elasticbeanstalk.model.DescribeEventsRequest;
import software.amazon.awssdk.services.elasticbeanstalk.model.DescribeEventsResponse;
import software.amazon.awssdk.services.elasticbeanstalk.model.EnvironmentDescription;
import software.amazon.awssdk.services.elasticbeanstalk.model.EventDescription;
import software.amazon.awssdk.services.elasticbeanstalk.model.SwapEnvironmentCnamEsRequest;
import software.amazon.awssdk.services.elasticbeanstalk.model.SwapEnvironmentCnamEsResponse;
import software.amazon.awssdk.services.elasticbeanstalk.model.TerminateEnvironmentRequest;
import software.amazon.awssdk.services.elasticbeanstalk.model.TerminateEnvironmentResponse;
import software.amazon.awssdk.services.elasticbeanstalk.model.UpdateEnvironmentRequest;
import software.amazon.awssdk.services.elasticbeanstalk.model.UpdateEnvironmentResponse;

/**
 * In-memory Elastic Beanstalk, as far as the deployment chain can tell. An environment that is updated
 * or created reports the new version at once and settles after a number of describe calls, the way
 * the real service is assumed to behave (see specs/06).
 */
public class FakeBeanstalk implements ElasticBeanstalkClient {

    /** How an update ends */
    enum Ending { OK, ROLLED_BACK, UNHEALTHY, NEVER }

    public static class Env {
        final String id;
        final String name;
        String cname;
        boolean abortable;
        String version;
        String previousVersion;
        String status = "Ready";
        String health = "Green";
        String tier = "WebServer";
        /** null: whatever the fake is set to when the update starts */
        Ending ending;
        int describesUntilSettled;

        Env(String id, String name, String version) {
            this.id = id;
            this.name = name;
            this.version = version;
            this.cname = name + ".eu-west-1.elasticbeanstalk.com";
        }

        void start(String status, String newVersion, int describesUntilSettled) {
            this.previousVersion = this.version;
            this.version = newVersion;
            this.status = status;
            this.health = "Grey";
            this.describesUntilSettled = describesUntilSettled;
        }

        void tick() {
            if ("Terminated".equals(status)) {
                return;
            }

            if ("Terminating".equals(status)) {
                if (--describesUntilSettled <= 0) {
                    status = "Terminated";
                }
                return;
            }

            if ("Ready".equals(status) || ending == Ending.NEVER || --describesUntilSettled > 0) {
                return;
            }

            status = "Ready";

            if (ending == Ending.ROLLED_BACK) {
                version = previousVersion;
                health = "Red";
            } else if (ending == Ending.UNHEALTHY) {
                health = "Red";
            } else {
                health = "Green";
            }
        }

        EnvironmentDescription describe() {
            return EnvironmentDescription.builder()
                    .environmentId(id).environmentName(name).versionLabel(version).cname(cname)
                    .status(status).health(health).tier(t -> t.name(tier))
                    .abortableOperationInProgress(abortable)
                    .build();
        }
    }

    final Map<String, Env> environments = new LinkedHashMap<>();

    /** Application versions that exist */
    final Set<String> versions = new LinkedHashSet<>();

    /** What describeApplications returns */
    public final List<String> applications = new ArrayList<>();

    /** Every mutating call, in order, as "operation argument" */
    final List<String> calls = new ArrayList<>();

    /** How environments created or updated from now on end */
    Ending ending = Ending.OK;

    int describesUntilSettled = 2;

    boolean failTerminate;

    /** Not checked against AWS: whether it refuses to terminate an environment that is still launching */
    boolean refuseTerminateWhileLaunching;

    /** Live environment whose CNAME swap fails */
    String failSwapFrom;

    public Env add(String id, String name, String version) {
        Env env = new Env(id, name, version);
        environments.put(id, env);
        return env;
    }

    @Override
    public String serviceName() {
        return "elasticbeanstalk";
    }

    @Override
    public void close() {
        calls.add("close");
    }

    @Override
    public CreateStorageLocationResponse createStorageLocation(CreateStorageLocationRequest request) {
        return CreateStorageLocationResponse.builder().s3Bucket("default-bucket").build();
    }

    @Override
    public DescribeApplicationsResponse describeApplications(DescribeApplicationsRequest request) {
        return DescribeApplicationsResponse.builder()
                .applications(applications.stream().map(name -> software.amazon.awssdk.services.elasticbeanstalk.model.ApplicationDescription.builder().applicationName(name).build()).toList())
                .build();
    }

    @Override
    public DescribeApplicationVersionsResponse describeApplicationVersions(DescribeApplicationVersionsRequest request) {
        return DescribeApplicationVersionsResponse.builder()
                .applicationVersions(request.versionLabels().stream().filter(versions::contains)
                        .map(label -> software.amazon.awssdk.services.elasticbeanstalk.model.ApplicationVersionDescription.builder().versionLabel(label).build())
                        .toList())
                .build();
    }

    @Override
    public CreateApplicationVersionResponse createApplicationVersion(CreateApplicationVersionRequest request) {
        versions.add(request.versionLabel());
        calls.add("createApplicationVersion " + request.versionLabel() + " s3://" + request.sourceBundle().s3Bucket()
                + "/" + request.sourceBundle().s3Key());

        return CreateApplicationVersionResponse.builder()
                .applicationVersion(v -> v.versionLabel(request.versionLabel()))
                .build();
    }

    @Override
    public DescribeEnvironmentsResponse describeEnvironments(DescribeEnvironmentsRequest request) {
        List<EnvironmentDescription> result = new ArrayList<>();

        for (Env env : environments.values()) {
            if (request.hasEnvironmentIds() && !request.environmentIds().contains(env.id)
                    || request.hasEnvironmentNames() && !request.environmentNames().contains(env.name)) {
                continue;
            }

            env.tick();

            if (!"Terminated".equals(env.status)) {
                result.add(env.describe());
            }
        }

        return DescribeEnvironmentsResponse.builder().environments(result).build();
    }

    @Override
    public DescribeEventsResponse describeEvents(DescribeEventsRequest request) {
        return DescribeEventsResponse.builder()
                .events(EventDescription.builder()
                        .eventDate(Instant.now().plusSeconds(1))
                        .severity("INFO")
                        .message("It's a fake event for '" + request.environmentId() + "'")
                        .build())
                .build();
    }

    @Override
    public UpdateEnvironmentResponse updateEnvironment(UpdateEnvironmentRequest request) {
        calls.add("updateEnvironment " + request.environmentId() + " " + request.versionLabel());

        Env env = environments.get(request.environmentId());
        if (null == env.ending) {
            env.ending = ending;
        }
        env.start("Updating", request.versionLabel(), describesUntilSettled);

        return UpdateEnvironmentResponse.builder().build();
    }

    @Override
    public AbortEnvironmentUpdateResponse abortEnvironmentUpdate(AbortEnvironmentUpdateRequest request) {
        calls.add("abortEnvironmentUpdate " + request.environmentId());

        // Settles back on the version it ran before the update
        Env env = environments.get(request.environmentId());
        env.abortable = false;
        env.ending = null;
        env.status = "Ready";
        env.health = "Green";

        return AbortEnvironmentUpdateResponse.builder().build();
    }

    @Override
    public CreateConfigurationTemplateResponse createConfigurationTemplate(CreateConfigurationTemplateRequest request) {
        calls.add("createConfigurationTemplate " + request.templateName());

        return CreateConfigurationTemplateResponse.builder().templateName(request.templateName()).build();
    }

    @Override
    public CreateEnvironmentResponse createEnvironment(CreateEnvironmentRequest request) {
        // Assumed: the name stays taken until the environment is fully terminated
        if (environments.values().stream().anyMatch(e -> e.name.equals(request.environmentName())
                && !"Terminated".equals(e.status))) {
            throw new IllegalStateException("Environment " + request.environmentName() + " already exists");
        }

        String id = "e-clone" + environments.size();

        calls.add("createEnvironment " + request.environmentName() + " " + request.versionLabel());

        Env env = add(id, request.environmentName(), null);
        env.ending = ending;
        env.start("Launching", request.versionLabel(), describesUntilSettled);

        return CreateEnvironmentResponse.builder().environmentId(id).build();
    }

    @Override
    public SwapEnvironmentCnamEsResponse swapEnvironmentCNAMEs(SwapEnvironmentCnamEsRequest request) {
        if (request.sourceEnvironmentId().equals(failSwapFrom)) {
            throw new IllegalStateException("swap failed");
        }

        calls.add("swapEnvironmentCNAMEs " + request.sourceEnvironmentId() + " " + request.destinationEnvironmentId());

        Env source = environments.get(request.sourceEnvironmentId());
        Env destination = environments.get(request.destinationEnvironmentId());
        String cname = source.cname;
        source.cname = destination.cname;
        destination.cname = cname;

        return SwapEnvironmentCnamEsResponse.builder().build();
    }

    @Override
    public TerminateEnvironmentResponse terminateEnvironment(TerminateEnvironmentRequest request) {
        if (failTerminate) {
            throw new IllegalStateException("terminate failed");
        }

        Env env = environments.get(request.environmentId());

        if (refuseTerminateWhileLaunching && "Launching".equals(env.status)) {
            throw new IllegalStateException("Environment " + env.name + " is launching");
        }

        calls.add("terminateEnvironment " + request.environmentId());
        // Terminating for a while, the way AWS is assumed to behave; the name is not free until then
        env.status = "Terminating";
        env.describesUntilSettled = describesUntilSettled;

        return TerminateEnvironmentResponse.builder().build();
    }

    @Override
    public DeleteConfigurationTemplateResponse deleteConfigurationTemplate(DeleteConfigurationTemplateRequest request) {
        calls.add("deleteConfigurationTemplate " + request.templateName());

        return DeleteConfigurationTemplateResponse.builder().build();
    }
}
