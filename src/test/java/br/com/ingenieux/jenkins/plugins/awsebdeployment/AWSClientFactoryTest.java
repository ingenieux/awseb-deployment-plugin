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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.cloudbees.jenkins.plugins.awscredentials.AWSCredentialsImpl;
import com.cloudbees.plugins.credentials.CredentialsScope;
import com.cloudbees.plugins.credentials.SystemCredentialsProvider;
import hudson.ProxyConfiguration;
import hudson.model.FreeStyleProject;
import javax.security.auth.login.CredentialNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;
import software.amazon.awssdk.services.elasticbeanstalk.ElasticBeanstalkClient;
import software.amazon.awssdk.services.s3.S3Client;

@WithJenkins
class AWSClientFactoryTest {

    private JenkinsRule j;

    @BeforeEach
    void setUp(JenkinsRule j) throws Exception {
        this.j = j;
        SystemCredentialsProvider.getInstance().getCredentials().add(
                new AWSCredentialsImpl(CredentialsScope.GLOBAL, "aws", "AKIAEXAMPLE", "secret", "test credential"));
        SystemCredentialsProvider.getInstance().save();
    }

    @Test
    void proxyWithCredentials() {
        software.amazon.awssdk.http.apache.ProxyConfiguration proxy = AWSClientFactory.proxyConfiguration(
                new ProxyConfiguration("proxy.example.com", 3128, "user", "pass"));

        assertEquals("proxy.example.com", proxy.host());
        assertEquals(3128, proxy.port());
        assertEquals("user", proxy.username());
        assertEquals("pass", proxy.password());
    }

    @Test
    void proxyWithoutCredentials() {
        software.amazon.awssdk.http.apache.ProxyConfiguration proxy =
                AWSClientFactory.proxyConfiguration(new ProxyConfiguration("proxy.example.com", 8080));

        assertEquals(8080, proxy.port());
        assertNull(proxy.username());
    }

    /** Builds clients through the Jenkins proxy; nothing is sent until a call is made */
    @Test
    void buildsClientsWithANamedCredentialAndTheJenkinsProxy() throws Exception {
        j.jenkins.setProxy(new ProxyConfiguration("proxy.example.com", 3128, "user", "pass"));
        FreeStyleProject project = j.createFreeStyleProject();

        AWSClientFactory factory = AWSClientFactory.getClientFactory("aws", " EU-West-1 ", project);

        try (S3Client s3 = factory.s3(); ElasticBeanstalkClient awseb = factory.elasticBeanstalk()) {
            assertEquals("eu-west-1", s3.serviceClientConfiguration().region().id());
            assertEquals("eu-west-1", awseb.serviceClientConfiguration().region().id());
        }
    }

    @Test
    void blankCredentialMeansTheDefaultProviderChain() throws Exception {
        try (S3Client s3 = AWSClientFactory.getClientFactory("", "cn-north-1", null).s3()) {
            assertNotNull(s3.serviceClientConfiguration().credentialsProvider());
        }
    }

    @Test
    void credentialLookup() throws Exception {
        assertEquals("aws", AWSClientFactory.lookupNamedCredential("aws", (hudson.model.Item) null).getId());
        assertEquals("aws", AWSClientFactory.lookupNamedCredential("aws", j.createFreeStyleProject()).getId());

        assertThrows(CredentialNotFoundException.class,
                () -> AWSClientFactory.lookupNamedCredential("missing", (hudson.model.Item) null));
    }
}
