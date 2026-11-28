# 02. Credentials are resolved on the controller

## Problem

Since 0.3.20, `InitAWS` (which runs inside `SlaveDeployerCallable`, on the node) called
`AWSClientFactory.lookupNamedCredential`, which needs `Jenkins.get()`. On an agent that throws
`Missing Jenkins Instance` (#96, #106, #109).

An uncommitted attempt in the working tree made that lookup fall back to
`DefaultAWSCredentialsProviderChain` when there is no Jenkins instance. That makes the error go away
but deploys with whatever identity the agent has (instance profile, environment variables) instead of
the credential selected in the job, without saying so. It is not kept.

## Decision

- `DeployerRunner.perform()` runs on the controller. If `credentialId` is not blank it calls
  `CredentialsProvider.findCredentialById(id, AmazonWebServicesCredentials.class, run)`, which honours
  folder-scoped credentials and records usage, and fails the build with `CredentialNotFoundException`
  if there is none.
- The resolved keys travel in `DeployerContext` as `cmd.DeployerCredentials`: access key, secret key
  and session token. The SDK's own credential classes are not `Serializable`. `toString()` prints the
  access key id only, because `DeployerContext` has a generated `toString()`.
- `InitAWS` builds the clients from that snapshot. A blank `credentialId` sends `null`, and the node
  uses its own default provider chain, as in 0.3.19.
- `AWSClientFactory.getClientFactory(AWSCredentialsProvider, region)` is the only factory method the
  node may call. The lookups are separate methods, documented as controller-only.
- The controller proxy is applied only when a Jenkins instance exists (`getInstanceOrNull`), so only
  when the step runs on the controller. Same behaviour as 0.3.19.
- `SlaveDeployerCallable` flushes the logger when the chain ends. On an agent the build log is
  buffered and the last lines of the plugin were otherwise missing from a Pipeline log read right
  after the build.

## Verification

- `pipelineStepRunsOnAgentAndStopsBeforeCallingAws`: Pipeline on an online agent with a stored
  credential; the chain runs remotely up to parameter validation and no Jenkins lookup error appears.
- `unknownCredentialFailsTheBuild`.
- `DeployerCredentialsTest` (plain JUnit, no Jenkins): keys and session token survive Java
  serialization, `toString()` hides secrets, `InitAWS` builds both clients with no Jenkins instance.

## Known limits

- A credential that assumes an IAM role is resolved once, on the controller, and the session it gets
  is static. A deployment that outlives the session (one hour by default; the worst case here is
  `maxAttempts` x `sleepTime`, 45 minutes with defaults, per wait phase) will start failing with
  expired-token errors. Not addressed: SDK v2 does not change it, since what reaches the agent is
  still a snapshot.
- The `AssumeRole` call now leaves from the controller, not from the agent. Networks that only let
  agents reach STS need to know.
- Not verified against real AWS.
