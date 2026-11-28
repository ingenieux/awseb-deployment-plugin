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

import com.cloudbees.jenkins.plugins.awscredentials.AmazonWebServicesCredentials;
import com.cloudbees.plugins.credentials.CredentialsMatchers;
import com.cloudbees.plugins.credentials.CredentialsProvider;
import hudson.model.Item;
import hudson.model.Run;
import hudson.security.ACL;
import hudson.util.Secret;
import jenkins.model.Jenkins;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.awscore.client.builder.AwsClientBuilder;
import software.amazon.awssdk.awscore.client.builder.AwsSyncClientBuilder;
import software.amazon.awssdk.core.client.config.SdkAdvancedClientOption;
import software.amazon.awssdk.http.apache.ApacheHttpClient;
import software.amazon.awssdk.http.apache.ProxyConfiguration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.elasticbeanstalk.ElasticBeanstalkClient;
import software.amazon.awssdk.services.s3.S3Client;

import javax.security.auth.login.CredentialNotFoundException;
import java.net.URI;
import java.util.Collections;
import java.util.Locale;

import static org.apache.commons.lang3.StringUtils.isNotBlank;

/**
 * Builds the AWS clients. Endpoints, partitions and signing all come from the region.
 */
public final class AWSClientFactory {

    private final AwsCredentialsProvider provider;

    private final Region region;

    private AWSClientFactory(AwsCredentialsProvider provider, Region region) {
        this.provider = provider;
        this.region = region;
    }

    /**
     * Builds a factory from already-resolved credentials. This is the only entry point that is safe to
     * call on an agent: it never looks anything up in Jenkins.
     *
     * @param provider  credentials to use, or null for the default AWS provider chain of the current JVM
     * @param awsRegion region
     * @return factory
     */
    public static AWSClientFactory getClientFactory(AwsCredentialsProvider provider, String awsRegion) {
        return new AWSClientFactory(
                provider != null ? provider : DefaultCredentialsProvider.create(),
                Region.of(awsRegion.trim().toLowerCase(Locale.ROOT)));
    }

    /**
     * Controller-only: builds a factory for the form validation buttons, resolving the credential in the
     * context of the job being configured.
     */
    public static AWSClientFactory getClientFactory(String credentialsId, String awsRegion, Item context)
            throws CredentialNotFoundException {
        AwsCredentialsProvider provider = null;

        if (isNotBlank(credentialsId)) {
            provider = StaticCredentialsProvider.create(
                    lookupNamedCredential(credentialsId, context).resolveCredentials());
        }

        return getClientFactory(provider, awsRegion);
    }

    /**
     * Controller-only: looks up a credential visible from the given item (or globally when null)
     */
    public static AmazonWebServicesCredentials lookupNamedCredential(String credentialsId, Item context)
            throws CredentialNotFoundException {
        AmazonWebServicesCredentials cred = CredentialsMatchers.firstOrNull(
                context != null
                        ? CredentialsProvider.lookupCredentialsInItem(
                                AmazonWebServicesCredentials.class, context, ACL.SYSTEM2, Collections.emptyList())
                        : CredentialsProvider.lookupCredentialsInItemGroup(
                                AmazonWebServicesCredentials.class, Jenkins.get(), ACL.SYSTEM2, Collections.emptyList()),
                CredentialsMatchers.withId(credentialsId));

        if (cred == null) {
            throw new CredentialNotFoundException(credentialsId);
        }
        return cred;
    }

    /**
     * Controller-only: looks up a credential for a build (folder-scoped credentials included), recording
     * its usage
     */
    public static AmazonWebServicesCredentials lookupNamedCredential(String credentialsId, Run<?, ?> run)
            throws CredentialNotFoundException {
        AmazonWebServicesCredentials cred =
                CredentialsProvider.findCredentialById(credentialsId, AmazonWebServicesCredentials.class, run);

        if (cred == null) {
            throw new CredentialNotFoundException(credentialsId);
        }
        return cred;
    }

    public S3Client s3() {
        return build(S3Client.builder());
    }

    public ElasticBeanstalkClient elasticBeanstalk() {
        return build(ElasticBeanstalkClient.builder());
    }

    private <B extends AwsClientBuilder<B, C> & AwsSyncClientBuilder<B, C>, C> C build(B builder) {
        builder.region(region)
                .credentialsProvider(provider)
                .overrideConfiguration(o -> o.putAdvancedOption(
                        SdkAdvancedClientOption.USER_AGENT_PREFIX, "ingenieux CloudButler/" + Utils.getVersion()));

        // Null on agents: the controller proxy only applies when running on the controller. Without it
        // the SDK still honours the JVM proxy system properties.
        Jenkins jenkins = Jenkins.getInstanceOrNull();

        if (jenkins != null && jenkins.proxy != null) {
            builder.httpClientBuilder(ApacheHttpClient.builder().proxyConfiguration(proxyConfiguration(jenkins.proxy)));
        }

        return builder.build();
    }

    static ProxyConfiguration proxyConfiguration(hudson.ProxyConfiguration jenkinsProxy) {
        ProxyConfiguration.Builder proxy = ProxyConfiguration.builder()
                .endpoint(URI.create("http://" + jenkinsProxy.name + ":" + jenkinsProxy.port));

        if (jenkinsProxy.getUserName() != null) {
            proxy.username(jenkinsProxy.getUserName())
                    .password(Secret.toString(jenkinsProxy.getSecretPassword()));
        }

        return proxy.build();
    }
}
