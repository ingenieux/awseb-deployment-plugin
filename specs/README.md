# Specs

Plan and record of the modernization of this plugin. Each spec states the problem, the decision, how
it is verified, and what is left. Status as of 2026-11-28; nothing here is committed or released yet.

| Spec | Subject | Status |
| --- | --- | --- |
| [00](00-context.md) | Lineage, forks, user-reported breakage | reference |
| [01](01-build-baseline.md) | Build baseline, bumped in four verified steps; Lombok removed | done |
| [02](02-credentials-and-remoting.md) | Credentials resolved on the controller | done |
| [03](03-config-compatibility.md) | Reading 0.3.19 and 0.3.20+ job configurations | done |
| [04](04-form-security.md) | Permissions and POST on form endpoints | done |
| [05](05-aws-sdk-v2.md) | Migration to AWS SDK for Java v2 | done, not run against AWS |
| [06](06-deployment-result.md) | A failed deployment must fail the build | done, not run against AWS |
| [07](07-release-and-hosting.md) | Where it is released from, and as what version | version and baseline applied; hosting open |
| [08](08-pipeline-step.md) | Pipeline step: defaults, `awsebDeploy` with a result and promotion | done, not run against AWS |

"Done" means implemented in the working tree and covered by `mvn verify` on JDK 21. None of it has
been exercised against a real AWS account: the chain is tested against an in-memory fake of Elastic
Beanstalk, which encodes how the service is assumed to behave.

Before any release: one manual deployment per mode (plain, zero downtime) against a real account, as
listed in 05 and 06. Then 07.
