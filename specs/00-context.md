# 00. Context

## Lineage

| Repository | State | Notes |
| --- | --- | --- |
| `ingenieux/awseb-deployment-plugin` (`origin`) | 0.3.21, 2020-06-19 | Source of truth. Not a fork. |
| `jenkinsci/awseb-deployment-plugin` | 0.3.19, 2017-07-24 | Fork of the above, never synced after 0.3.19. |
| `Simplis-fr/awseb-deployment-plugin` | jenkinsci PR #8, 2026-10-29 | Modernization of the 0.3.19 code. |

0.3.20 (2020-04-02) fixed CVE-2020-2174 / SECURITY-1769, a stored XSS in `doValidateCredentials`.
The same release moved every setting from the builder into a nested `AWSEBDeploymentConfig` and moved
the credential lookup into the code that runs on the agent. Both changes broke users.

## What users reported after 0.3.20

| Issue | Symptom | Cause | Spec |
| --- | --- | --- | --- |
| #98, #94, #109 | Job settings gone after upgrade, then an NPE in `DeployerRunner` | Persisted XML changed shape with no migration | 03 |
| #96, #106, #109, JENKINS-68367 | `Missing Jenkins Instance` on any agent | `Jenkins.get()` called on the agent | 02 |
| #93, #101, #46 | Timed-out deployment ends in `Finished: SUCCESS` | Chain result is discarded | 06 |
| #78 | S3 errors with a cross-account role | Probably the session token dropped in the 0.3.19 code; not reproduced | 02 |
| #99, #102, #85 | Regions that do not fit the endpoint template | Hand-built endpoints | 05 |
| #65, #73, #40 | No Pipeline step | No `@Symbol`, constructor not bindable | 01 |

Net effect: 0.3.19 is the last version that works on agents but carries the XSS; 0.3.20 and 0.3.21
fix the XSS but only work on the controller and lose the configuration. #106 asks for both to be
pulled from the update center.

## jenkinsci PR #8

Independent work by an outside contributor, based on the jenkinsci fork, so on the pre-`config` code.
It cannot be merged here as it is, but it reached the same conclusions and is the reference for:

- parent POM 6.x, `bom-2.555.x`, split `aws-java-sdk-*` plugins, the `jaxb-impl` enforcer exclusion;
- run-scoped credential lookup, session token kept;
- `@POST` and `Item.CONFIGURE` on the validation buttons, `StandardListBoxModel`;
- `@Symbol("awsebDeployment")`; the same symbol is used here on purpose.

Differences kept on purpose:

- PR #8 compiles with `release 25` and requires Java 25 on agents. Here the Java level is the one of
  the Jenkins baseline, 21.
- PR #8 renames coordinates and URLs to the contributor's fork and tags a CalVer release on every
  merge. Release mechanics are spec 07.
- PR #8 ships the whole `AmazonWebServicesCredentials` object to the agent. Here only a snapshot of
  the keys travels (spec 02).

Open upstream PRs: #104 (credentials looked up on the controller; superseded by spec 02, it drops the
session token), #108 (dependabot, superseded by spec 01), #41, #72, #75 (Pipeline step, superseded by
the `@Symbol`), #57 and #71 (features, out of scope). The pixeebot PRs #110 to #118 all propose
`Files.createTempFile`; that one-line change is included in spec 01.
