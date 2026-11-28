# AWS Elastic Beanstalk Deployment Plugin

Jenkins plugin that packages a file or directory, uploads it to S3 and deploys it to one or more
AWS Elastic Beanstalk environments, optionally with a zero-downtime CNAME swap.

## Requirements

- Jenkins 2.580.3 or newer, Java 21 on the controller and on the agents running the step
- A credential from the [AWS Credentials](https://plugins.jenkins.io/aws-credentials/) plugin, or no
  credential at all to use the default AWS provider chain of the node (instance profile, environment)

## Usage

Freestyle jobs: add the **AWS Elastic Beanstalk** build step.

Pipeline: the step is `awsebDeployment` and needs a workspace. Only the region, the application and
the environment are required:

```groovy
pipeline {
    agent any
    stages {
        stage('Deploy') {
            steps {
                awsebDeployment awsRegion: 'us-east-1', applicationName: 'my-app', environmentName: 'my-app-prod'
            }
        }
    }
}
```

That zips the workspace, uploads it to the account's default Elastic Beanstalk bucket and deploys it as
version `${BUILD_TAG}`, with the AWS credentials of the node. A fuller call:

```groovy
awsebDeployment credentialId: 'aws-deploy', awsRegion: 'us-east-1',
    applicationName: 'my-app', environmentName: 'my-app-prod, my-app-worker-api',
    rootObject: 'target/app.zip', bucketName: 'my-artifacts', keyPrefix: 'builds',
    versionLabelFormat: '${GIT_COMMIT}', versionDescriptionFormat: 'Build ${BUILD_NUMBER}',
    zeroDowntime: true, checkHealth: true, sleepTime: 30, maxAttempts: 40
```

| Parameter | Default | |
| --- | --- | --- |
| `awsRegion`, `applicationName` | required | |
| `environmentName` | required | comma-separated list; not needed with `skipEnvironmentUpdates` |
| `credentialId` | none | none means the default AWS provider chain of the node |
| `rootObject` | `.` | file (taken as a ready bundle) or directory (zipped), relative to the workspace |
| `includes`, `excludes` | everything | Ant globs, when `rootObject` is a directory |
| `bucketName` | account's Elastic Beanstalk bucket | |
| `keyPrefix` | none | the object is `<keyPrefix>/<applicationName>-<versionLabel>.zip` |
| `versionLabelFormat` | `${BUILD_TAG}` | |
| `versionDescriptionFormat` | none | |
| `zeroDowntime` | `false` | clone, swap CNAMEs, terminate the old environment; the clone must be `Green` |
| `checkHealth` | `false` | also wait for `Green`, not only `Ready` (always on with `zeroDowntime`) |
| `sleepTime`, `maxAttempts` | 90 s, 30 | how long to wait for each environment |
| `skipEnvironmentUpdates` | `false` | only upload and create the application version |

Text settings accept [Token Macro](https://plugins.jenkins.io/token-macro/) expressions; write them in
single quotes in a `Jenkinsfile` so that the plugin expands them, or in double quotes for Groovy to.
`awsebDeployment` returns nothing; it fails the build when the deployment fails.

### `awsebDeploy`: result and promotion

`awsebDeploy` takes the same parameters, plus `versionLabel`, and returns what it deployed:

```groovy
def staging = awsebDeploy awsRegion: 'us-east-1', applicationName: 'my-app', environmentName: 'my-app-staging'
sh "curl -fsS http://${staging.environments[0].cname}/health"

// Same version, no rebuild and no upload
awsebDeploy awsRegion: 'us-east-1', applicationName: 'my-app', environmentName: 'my-app-prod',
    versionLabel: staging.versionLabel
```

The result is a map: `applicationName`, `versionLabel`, `versionCreated`, `bucketName` and `objectKey`
(null when an existing version was deployed), `upToDate` (every environment already ran the version),
and `environments`, each with `id`, `name`, `cname`, `versionLabel`, `status` and `health` as they are
once the deployment is over (after the CNAME swap, with `zeroDowntime`). `versionLabel` and
`versionLabelFormat` exclude each other.

Job configurations saved by 0.3.19 and by 0.3.20/0.3.21 are both read as they are.

## Changed since 0.3.21

- A deployment that does not go through fails the build: timeout waiting for the environment, an
  update Elastic Beanstalk rolled back, or an environment in `environmentName` that does not exist.
  These used to end in `SUCCESS`.
- With `zeroDowntime`, an environment configured as `name` lives alternately as `name` and `name-2`;
  the step finds whichever exists. The CNAMEs are swapped only to a `Green` clone, even without
  `checkHealth`. If a swap or a cleanup step fails, the others still run and the build fails.
- An environment is skipped as already deployed only when it is `Ready` on the version (and `Green`,
  with `checkHealth`), not while an update to that version is still running.
- A blank `awsRegion` fails the build; it used to fall back to `us-east-1`.
- AWS SDK for Java v2: every region and partition works without changes to the plugin.
- New Pipeline step `awsebDeploy`, which returns what it deployed and can promote an existing version.
- Needs Jenkins 2.580.3 and Java 21.

## Building

```sh
mvn verify
```

Needs JDK 21 and Maven 3.9 (`sdk env` picks both from `.sdkmanrc`). `mvn verify -Penable-jacoco`
writes a coverage report to `target/site/jacoco/`. See `specs/` for the modernization plan and what is still open.
