# 05. AWS SDK for Java v2

Status: done in the working tree. Not run against a real AWS account.

## Why

- AWS SDK for Java 1.x reached end of support on 2025-12-31.
- `AWSClientFactory` instantiated clients by reflection through deprecated constructors, overrode the
  S3 signer by name, and built endpoints from string templates with special cases for `cn-` and
  `af-`. Every region that did not fit was an issue (#85, #99, #102). v2 resolves endpoints from the
  region.

## What was done

- Dependencies: `io.jenkins.plugins.aws-java-sdk2:aws-java-sdk2-elasticbeanstalk` and
  `aws-java-sdk2-s3` (both managed by the BOM, SDK 2.56.0), replacing the two v1 plugins.
- `AWSClientFactory`: `S3Client.builder()` / `ElasticBeanstalkClient.builder()` with region,
  credentials and user agent. The Jenkins proxy is applied on the controller through
  `ApacheHttpClient`; elsewhere the SDK reads the JVM proxy properties. `ServiceEndpointFormatter`,
  the signer override, the reflection and `getEndpointFor` are gone.
- `cmd`: v2 request builders and model classes. The clients are closed when the chain ends.
- `DeployerCredentials` takes and returns v2 credentials. `aws-credentials` exposes them through
  `resolveCredentials()`.
- `doCheckAwsRegion` accepts any `xx-name[-name]-N`, so GovCloud, China and the ISO partitions pass.
- `DeployerRunner` uses `channel.call` instead of `callAsync().get()`: the exception thrown on the
  node arrives unwrapped, and aborting the build cancels the call on the node.

## Verification

`mvn clean verify` on JDK 21 / Maven 3.9.16: 72 tests. `DeployerChainTest` (32 tests) drives the chain
against `FakeBeanstalk` and a stub `S3Client`: plain update, default bucket, skip environment updates,
timeout, rollback, missing environment, several environments, and zero downtime (success, alternate
name, several environments, rollback, worker tier, failing cleanup, failed swap, unhealthy clone, name still terminating).

## Left open

- **No manual deployment was made.** Before releasing: one to a commercial region and, if available,
  one in `cn-` or GovCloud. Request building is only as right as the fake's reading of it.
- SDK v1 is still on the classpath, and the `jaxb-impl` enforcer exclusion with it, because
  `aws-credentials` 265 depends on `aws-java-sdk-ec2` (v1). Nothing to do here.
- The S3 client is bound to the configured region. A bucket in another region needs
  `crossRegionAccessEnabled`; not turned on, since v1 did not do it either.
- Uploads are a single `PutObject`, as before (5 GB limit; Elastic Beanstalk bundles stop at 512 MB).
- The Jenkins proxy's no-proxy host list is not applied, as before.
