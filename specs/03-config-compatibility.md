# 03. Job configuration compatibility

## Problem

Up to 0.3.19 the builder persisted its settings as its own fields:

```xml
<br.com.ingenieux.jenkins.plugins.awsebdeployment.AWSEBDeploymentBuilder>
  <credentialId>aws</credentialId>
  <awsRegion>us-west-2</awsRegion>
  ...
```

0.3.20 moved them into a nested object with no migration:

```xml
<br.com.ingenieux.jenkins.plugins.awsebdeployment.AWSEBDeploymentBuilder>
  <config>
    <credentialId>aws</credentialId>
    ...
```

Upgrading from 0.3.19 therefore loaded every job with an empty configuration, reported as
"old data" in Manage Jenkins, and the next build failed with an NPE (#98, #94, #109). Anyone who
re-entered the settings on 0.3.20/0.3.21 now has the nested shape.

## Decision

Read both, write the nested one.

- `AWSEBDeploymentBuilder` has the fifteen 0.3.19 fields back as `@Deprecated private transient`.
  Jenkins' XStream reads transient fields and never writes them.
- `readResolve()` builds `config` from them when `config` is absent. When `config` is present
  (0.3.20+ data) the legacy fields are ignored.
- `skipEnvironmentUpdates` did not exist in 0.3.19 and defaults to `false`.

No field of `AWSEBDeploymentConfig` may be renamed without the same treatment.

## Verification

- `migratesFlatConfigurationFrom0319`: loads a 0.3.19 `config.xml`, checks all fifteen values, saves,
  and checks that the saved file has `<config>` and each setting once.
- `loadsNestedConfigurationFrom0321`.
- `configRoundTrip`: every setting survives the configuration form.

The 0.3.19 XML in the test was written from the field list of the jenkinsci fork at 0.3.19, not
captured from a real installation. Worth confirming once against a real `config.xml` from a 0.3.19
job before release.

## Left open

- `checkHealth` defaults to `true` in the form but to `false` when the step is written by hand in a
  Pipeline and the parameter is left out. Left as it is; changing it changes behaviour for scripts.
