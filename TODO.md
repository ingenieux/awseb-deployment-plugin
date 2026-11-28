# TODO

Ideas found while reviewing the forks and closed PRs of this plugin, not yet decided or done.

## Wait for an update in progress instead of aborting it

**Today.** Before updating an environment, `DeployerCommand.AbortPendingUpdates` looks for an
operation already in progress on it and, if Elastic Beanstalk reports it as abortable, calls
`AbortEnvironmentUpdate`. That cancels whatever someone else started: a deployment from another job,
a configuration change made in the console, an update triggered by another tool. Nothing in the
build log or in the job configuration warns that this can happen.

**Idea.** Do not abort: log that the environment is busy and wait for it to be `Ready`, then deploy.
The chain already waits right after this step (`WaitForEnvironment(WaitFor.Status)` without version
check, in `DeployerChain.buildCommandList()`), so the change amounts to no longer calling the abort.
The existing `maxAttempts` × `sleepTime` bounds the wait, and a timeout already fails the build
(spec 06).

**To decide.**

- Behaviour change for existing jobs: a job that relied on preempting a stuck update will wait, and
  may time out, instead. An opt-in setting (`abortPendingUpdates`, default off) keeps that possible;
  it is one more `FIELDLIST CHECK` field.
- Two jobs deploying to the same environment would then queue on it instead of cancelling each
  other. With `maxAttempts` × `sleepTime` (45 minutes by default) per wait phase, the second build
  holds an executor that long. Jenkins' Lockable Resources plugin is the usual way to serialize them;
  worth a line in the README either way.
- Check against a real environment what `UpdateEnvironment` answers while another operation is in
  progress. The expectation is an error asking for the environment to be `Ready`, which is why
  waiting is needed at all; it was not verified here.

**Tests.** `DeployerChainTest.abortsAPendingUpdateFirst` asserts today's behaviour and would change.
`FakeBeanstalk` already models an abortable operation in progress (`Env.abortable`).

**Sources.**

- The `articulate` fork made this change in 2016 and never opened a PR:
  [22fc824](https://github.com/articulate/awseb-deployment-plugin/commit/22fc824e16950e51e730fd2bd1389ddef95f4d70)
  ("Don't abort, just wait instead"), with log messages from
  [79fee3e](https://github.com/articulate/awseb-deployment-plugin/commit/79fee3e7dad84bca05122acf649ed930ba272f54)
  and [fdc47a9](https://github.com/articulate/awseb-deployment-plugin/commit/fdc47a93dcf6e1e34a44f715e4dfe793c26d7cd1).
- AWS API reference:
  [AbortEnvironmentUpdate](https://docs.aws.amazon.com/elasticbeanstalk/latest/api/API_AbortEnvironmentUpdate.html),
  [UpdateEnvironment](https://docs.aws.amazon.com/elasticbeanstalk/latest/api/API_UpdateEnvironment.html).
- Code: `src/main/java/br/com/ingenieux/jenkins/plugins/awsebdeployment/cmd/DeployerCommand.java`
  (`AbortPendingUpdates`) and `cmd/DeployerChain.java` (`buildCommandList`).

## Left over from the review of #119

Found by the review of the modernization PR and not fixed there. Each one needs either a real AWS
environment to settle how the service behaves, or a decision.

- **Rollback of a clone that is still `Launching`.** When the deployment fails while the clone is
  being created, `ZeroDowntime.release()` terminates it at once. If AWS refuses that, the build fails
  saying so ("terminate it by hand") and the clone stays, so the next deployment finds both `name` and
  `name-2`. Waiting for the clone to settle before terminating it would avoid that, at the price of
  holding the executor longer. First check what AWS answers.
- **Jenkins' "No Proxy Host" list is ignored.** `AWSClientFactory.proxyConfiguration()` applies the
  Jenkins proxy to every AWS endpoint. `hudson.ProxyConfiguration.getNoProxyHostPatterns()` should be
  passed on as `nonProxyHosts`.
- **The event cursor uses the agent's clock.** `WaitForEnvironment` asks for events since
  `Instant.now()` on the agent. A clock ahead of AWS hides the first events. Starting from the newest
  event already there, or a little before now, would not.
- **AWS errors reach the controller as a `ProxyException`.** The review saw SDK exceptions thrown on
  the agent arrive wrapped, so the build log shows a stack trace around the AWS message. An
  `AbortException` carrying the AWS error code and message, thrown on the agent, would read better.
- **Release notes: a blank `awsRegion` now fails the build.** It used to fall back to `us-east-1`.
