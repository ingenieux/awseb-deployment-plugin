# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

A Jenkins plugin (`hpi`, plugin ID `awseb-deployment-plugin`) with a single build step that zips a
workspace path, uploads it to S3, creates an Elastic Beanstalk application version and updates one or
more environments, optionally through a zero-downtime CNAME swap.

`specs/` holds the modernization plan: what was done, why, and what is still open. Read
`specs/README.md` before changing the build baseline, the AWS SDK, or anything that affects the result
of a deployment.

## Commands

Needs JDK 21 and Maven 3.9 (verified with 3.9.16; Maven 4.0.0-rc-1 is not verified). `.sdkmanrc` pins
both: `sdk env` selects them. Coverage: `mvn verify -Penable-jacoco`, report in `target/site/jacoco/`.

```sh
mvn verify                                   # compile, tests, SpotBugs, enforcer; builds target/*.hpi
mvn test -Dtest=AWSEBDeploymentBuilderTest   # one test class
mvn test -Dtest=AWSEBDeploymentBuilderTest#configRoundTrip   # one test method
mvn hpi:run                                  # local Jenkins with the plugin, http://localhost:8080/jenkins
mvn package -DskipTests                      # just the .hpi
```

`mvn verify` is the gate: the Jenkins parent POM fails the build on SpotBugs findings and on enforcer
rules (upper-bound dependencies, banned imports), not only on test failures. `InjectedTest` is generated
by the parent POM; it is not in `src/test`.

Dependency versions come from the Jenkins BOM (`bom-${jenkins.baseline}.x`). Do not add a `<version>`
to a Jenkins plugin dependency; bump the BOM instead. There is no Lombok: it was removed because it
breaks on new JDKs (it is why the 0.3.21 tree did not build on anything after JDK 8).

## Architecture

Controller side, package root:

- `AWSEBDeploymentBuilder` is the `SimpleBuildStep` and its descriptor (form validation, credentials
  drop-down, `@Symbol("awsebDeployment")`). It holds no settings itself: everything lives in
  `AWSEBDeploymentConfig`, and the builder only exposes delegating getters and `@DataBoundSetter`s.
- `AWSEBDeployStep` is the Pipeline-only step `awsebDeploy`: same settings plus `versionLabel` (deploy
  an existing version), and it returns `DeploymentResult.toMap()`. Its form, validation and help are
  the build step's: its `config.jelly` includes the builder's, and its descriptor delegates.
- `DeployerRunner` expands token macros into a copy of the config, resolves the AWS credential, and
  ships a `DeployerContext` to the node through `SlaveDeployerCallable`, which brings back a
  `DeploymentResult`.

Node side, package `cmd`:

- `DeployerChain` builds a list of `DeployerCommand`s from the config and runs `perform()` forward,
  then `release()` backward over the commands that ran. A command fails the deployment by throwing:
  `AbortException` for an expected failure (timeout, environment not found), which fails the build
  with just its message. `perform()` returning `true` means "nothing left to do, stop here": still a
  success. Cleanup and the CNAME swap of `ZeroDowntime` happen in `release()`.
- `DeployerChainTest` drives the whole chain against `FakeBeanstalk`, an in-memory Elastic Beanstalk.
  Change the fake when you learn the real service behaves differently; it encodes assumptions that
  were never checked against AWS (`specs/06-deployment-result.md`).
- `DeployerContext` is the shared, serializable state; commands reach it as the field `c`. The chain
  closes the AWS clients and describes the deployed environments (for the result) after every
  `release()` has run, so the CNAMEs reported are the ones after the swap.

Things that are easy to break:

- **Everything in `cmd` runs on the agent**, where there is no `Jenkins` instance. Never look up
  credentials or anything else from Jenkins there. Credentials are resolved in `DeployerRunner` and
  travel as `DeployerCredentials`; the AWS SDK credential classes are not `Serializable`. Blank
  credential means the default AWS provider chain of the node that runs the step.
- **Adding a setting touches every place marked `FIELDLIST CHECK`**: in `AWSEBDeploymentConfig` the
  field, its accessors, `replacedCopy()`, `equals`/`hashCode`/`toString` and the `Builder`; the
  setter/getter pairs in `AWSEBDeploymentBuilder` and in `AWSEBDeployStep`; and `config.jelly`. A field
  missing from `replacedCopy()` is silently reset on every build.
- **Persisted XML has two shapes.** 0.3.20+ nests settings in `<config>`; 0.3.19 and older wrote them
  flat on the builder. The deprecated transient fields and `readResolve()` in the builder migrate the
  old shape. Renaming a config field breaks saved jobs; both shapes have a test.
- **Validation endpoints that reach AWS** are `@POST` and check `Item.CONFIGURE`. Validation results
  are plain text (`FormValidation.ok/error`), which Jenkins escapes; do not use the `*WithMarkup`
  variants (CVE-2020-2174 was exactly that). The build console is plain text too: never escape there.
- AWS SDK for Java **v2** (`software.amazon.awssdk`), from the Jenkins `aws-java-sdk2-*` plugins. SDK v1
  is still on the classpath because `aws-credentials` depends on it: do not import `com.amazonaws`.

## Repositories

- `origin` is `ingenieux/awseb-deployment-plugin`, the source of truth (last release 0.3.21).
- `jenkinsci/awseb-deployment-plugin` is a fork that stopped at 0.3.19 and predates the `config`
  refactoring. Its PR #8 is an independent modernization on top of that older code; see
  `specs/00-context.md` before porting anything from it.
- Default branch is `master`.
