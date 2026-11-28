# 01. Build baseline

## Problem

`master` at 0.3.22-SNAPSHOT (parent POM 3.19, Jenkins 2.121.3, Java 7, Lombok 1.16.6) only builds on
JDK 8. On JDK 11 the compiler plugin dies in Lombok (`ExceptionInInitializerError: TypeTags`).

## Decision

Bump in steps, each one a full `mvn clean verify` (tests, SpotBugs, enforcer) before the next, so that
each forced change is attributed to the step that forced it.

| Step | Parent POM | Jenkins | BOM | JDK | Forced changes | Result |
| --- | --- | --- | --- | --- | --- | --- |
| 0 | 3.19 | 2.121.3 | none | 11 | | does not compile |
| 1 | 4.88 | 2.361.4 | `bom-2.361.x` 2102.v854b_fec19c92 | 11 | Lombok 1.18.48; compiler and javadoc overrides removed; `aws-credentials` and `aws-java-sdk` still pinned (not in that BOM) | green |
| 2 | 5.2102.v5f5fe09fccf1 | 2.479.3 | `bom-2.479.x` 5054.v620b_5d2b_d5e6 | 17 | monolithic `aws-java-sdk` is not managed any more: replaced by `aws-java-sdk-elasticbeanstalk` + `aws-java-sdk-minimal` (S3); all pins dropped | green |
| 3 | 6.2250.va_d01d559a_209 | 2.555.3 | `bom-2.555.x` 7436.v02974117228b_ | 21 | `requireUpperBoundDeps` exclusion for `com.sun.xml.bind:jaxb-impl` (SDK v1 wants 2.x, `jackson2-api` brings 4.x) | green |
| 4 | 6.2250.va_d01d559a_209 | 2.580.3 | `bom-2.580.x` 7436.v02974117228b_ | 21 | latest LTS line; see below | green |

Steps 1 and 2 needed no source change. At step 3 the changes below were made together with the bump,
because the APIs they replace are deprecated or on their way out of core; whether the untouched source
would still have compiled at step 3 was not checked.

- commons-lang 2 to commons-lang 3 (`commons-lang3-api` plugin);
- Guava removed (`Lists`, `Sets`, `Function`) in favour of the JDK;
- `javax.annotation.Nonnull` to SpotBugs `@NonNull`; unused slf4j logger removed;
- `CredentialsProvider.lookupCredentials` and `ACL.SYSTEM` to the `InItem` variants and `ACL.SYSTEM2`;
- `ProxyConfiguration.getPassword()` to `getSecretPassword()`;
- streams closed with try-with-resources, `Files.createTempFile` for the archive;
- `@DataBoundConstructor` is now the no-argument constructor, plus `@Symbol("awsebDeployment")`
  (`structs` dependency), which is what makes the step usable from Pipeline by name;
- the `perform(AbstractBuild, ...)` override that only called `super` is gone, and
  `InterruptedException` is no longer wrapped into `IOException`, so an aborted build shows as aborted;
- the unbound, duplicated "Number Of Attempts" field (`numAttempts`) is removed from `config.jelly`;
- `maxAttempts` was missing from `AWSEBDeploymentConfig.replacedCopy()`, so the setting was ignored
  and the default of 30 always applied. Fixed, with a test that compares every field.

## Verification

`mvn clean verify` on JDK 21 / Maven 3.9.16: 72 tests (6 injected by the parent POM, 66 in
`src/test`), SpotBugs and enforcer clean. `.github/workflows/build.yml` runs the same command.

## Other bumps

Checked on 2026-11-28 with `versions:display-*-updates`. The parent POM and the BOM were already the
latest. Bumped: `license-maven-plugin` 1.5 to 2.10.0 (not bound to the build), and in the GitHub
workflow `actions/checkout` v7 and `actions/setup-java` v6 (the workflow has not run yet). Every
Jenkins plugin version comes from the BOM, so those move with it. Lombok was removed instead of bumped.

## Lombok, removed

It was `provided` scope, so nothing of it shipped, but it is a compiler plugin that reaches into
`javac` internals, which is exactly why the 0.3.21 tree did not compile on anything after JDK 8. Kept,
every JDK bump is a Lombok bump. It was used in four classes: `@Data`/`@Builder` on
`AWSEBDeploymentConfig`, `@Data` on `DeployerContext`, `@Data` plus `@Delegate` (of the whole context)
on `DeployerCommand`, `@Getter` on the builder.

Replaced by plain Java: accessors, `equals`/`hashCode`/`toString` and a `Builder` in the config
(marked `FIELDLIST CHECK`), accessors in the context, and commands calling `c.getAwseb()` instead of
a delegated `getAwseb()`. The `@Data` on commands had also given every command a generated `equals`
over the whole context, which is why SpotBugs needed `EQ_DOESNT_OVERRIDE_EQUALS` suppressions; they
are gone. Cost: about 250 lines of boilerplate, all of it covered by tests. Persisted XML and the
serialized context are unchanged (same field names).

## Step 4: latest LTS line (2.580.x)

Impact, measured by diffing `dependency:list` before and after: no plugin dependency changes (the
2.555.x and 2.580.x BOM lines are the same release, 7436), only `jenkins-core` (provided) and `asm`
9.9.1 to 9.11.1 come along. Java stays 21 (`Java-Version: 21` in the manifest). The only effect on
users is the floor: the plugin installs on Jenkins 2.580.3 and newer, which came out on 2026-11-25
(2.580.1 on 2026-09-30). Controllers on the 2.555.x or 2.568.x lines stay on 0.3.21 until they upgrade
Jenkins. The 2.555.3 build is step 3 above, verified, if that floor turns out to be too high.

## Left open

- The Java level is 21 because the baseline is. Users on older controllers stay on 0.3.19/0.3.21;
  a lower baseline (step 2 is green on 2.479.3 / Java 17) is possible if that matters. Decide in 07.
- The enforcer exclusion outlived spec 05: `aws-credentials` 265 still depends on the v1
  `aws-java-sdk-ec2` plugin. It goes when `aws-credentials` drops it.
