# 08. The Pipeline step

Status: done in the working tree. Not run against a real AWS account.

## Defaults for `awsebDeployment`

`awsebDeployment` is the freestyle builder exposed through `@Symbol` (spec 03). Called from a
`Jenkinsfile`, everything not passed was `null`, and that was not survivable: `rootObject` threw a
`NullPointerException`, `keyPrefix` uploaded to a key starting with `null/`, token expansion was
handed `null`.

- `AWSEBDeploymentConfig.replacedCopy()` fills in what can have a default: `rootObject` is the
  workspace, `keyPrefix` is empty, `versionLabelFormat` is `${BUILD_TAG}`. The stored configuration is
  not touched, so freestyle jobs round-trip as before.
- `awsRegion`, `applicationName` and `environmentName` stay required. No default region: the step
  creates the application when it does not exist, so a wrong guess would create one in the wrong
  place.

## `awsebDeploy`: a step that returns what it deployed

A `SimpleBuildStep` cannot return a value, so a `Jenkinsfile` could not use the version label, the
environment ids or the CNAME in a later stage. `AWSEBDeployStep` is a real `Step`, named
`awsebDeploy`, next to `awsebDeployment` (which stays, unchanged, for freestyle jobs and existing
Pipelines):

```groovy
def d = awsebDeploy(awsRegion: 'us-east-1', applicationName: 'my-app', environmentName: 'my-app-staging')
sh "curl -f http://${d.environments[0].cname}/health"
awsebDeploy(awsRegion: 'us-east-1', applicationName: 'my-app', environmentName: 'my-app-prod',
            versionLabel: d.versionLabel)   // promote the same version, no new upload
```

- Same settings as the build step, plus `versionLabel`: an existing application version to deploy.
  Then `BuildAndUploadArchive` and `CreateApplicationVersion` are replaced by
  `CheckApplicationVersion`, which fails the build when the version does not exist, and the root
  object is not required. `versionLabel` with `versionLabelFormat` is an error.
- It returns `DeploymentResult.toMap()`, a plain map rather than an object, so that a sandboxed
  `Jenkinsfile` reads it without script approval. The keys are in the README; they are API from the
  first release on.
- The environments in the result are described after every `release()`, so after the CNAME swap with
  `zeroDowntime`: what is reported is the clone, on the CNAME users know.
- The form, its validation buttons and its help are the build step's: `config.jelly` includes the
  builder's, the descriptor delegates every `doCheck*`/`doValidate*`/`doFill*` method (keeping `@POST`
  and the permission checks) and falls back to the builder's help files.

## Verification

`AWSEBDeployStepTest`: snippet generator round trip, every parameter through `DescribableModel`, the
form rendered in the snippet generator (own field, included fields, help links), the
`versionLabel`/`versionLabelFormat` conflict, promotion not needing the root object, the step
needing a node. `DeployerChainTest`: result contents, result after zero downtime, existing version
deployed without upload, missing existing version.

## Left open

- No test returns the map through a real Pipeline run: that needs AWS (or a fake reachable from the
  agent). The map itself is tested on `DeploymentResult`.
- The name was chosen here (`awsebDeploy`, keeping `awsebDeployment`); change it before the first
  release if another is wanted, never after.
