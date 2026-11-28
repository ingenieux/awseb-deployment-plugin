# 06. A failed deployment must fail the build

Status: done in the working tree. Not run against a real AWS account.

## Problem

`DeployerChain.perform()` returned `true` when a command asked to stop, and the builder ignored it.
Only exceptions failed the build, so "Environment Update timed-out. Aborting." ended in
`Finished: SUCCESS` (#93, #101, #46), the most reported defect of the plugin.

## Decision

A command that cannot go on throws. `hudson.AbortException` is the expected kind of failure: the
builder lets it through, so the build fails with the message and no stack trace. `perform()` returning
`true` is left with one meaning, "nothing left to do", which is a success. This needed no third result
value.

| Where | Situation | Before | Now |
| --- | --- | --- | --- |
| `WaitForEnvironment` | attempts exhausted | success | failure |
| `WaitForEnvironment` | `Ready` again, but on another version (update rolled back) | success | failure |
| `WaitForEnvironment` | environment disappeared | exception | failure |
| `LookupEnvironmentId` | a configured environment does not exist | success | failure (#58, #26) |
| `LookupEnvironmentId` | every environment already runs the version | update attempted | success, nothing done |
| `ZeroDowntime` | worker tier | success | failure |
| `ZeroDowntime` | neither `name` nor `name-2` exists, or both do | success / AWS error | failure |
| `ZeroDowntime` | every environment already runs the version | success | success |
| `ZeroDowntime` | the live environment is still updating to the version | success | failure |
| `ZeroDowntime` | the clone's name is still held by an environment being terminated | AWS error | failure |
| `ZeroDowntime` | clone `Ready` but not `Green`, without `checkHealth` | swapped in, success | rolled back, failure |
| `ZeroDowntime.release()` | a swap, template deletion or termination fails | later steps skipped | later steps still run, failure |

This changes what existing jobs report: a job that listed an environment that does not exist, or that
timed out every time, was green and is now red. That is the point, and it goes in the release notes.
No setting restores the old behaviour.

## Defects fixed in the same change

1. `WaitForEnvironment` compared the version label with itself, so the version check never waited.
   It now compares with what the environment reports.
2. Events were queried from "now" on every attempt, so they were almost never printed. They are now
   printed from the start of the wait onwards.
3. With several environments, the loop indexed a list by the position in a set, and the result of the
   last environment overwrote the others. Each environment is now waited for by id, and any failure
   fails the deployment.
4. `VerifyVersion` could never report anything (`bInvalid` was always `false`) and ran in `release()`,
   whose result was ignored. Removed: the wait now only succeeds on the right version.
5. `LookupEnvironmentId` logged "Skipping" for an environment already on the version and then updated
   it anyway. It is now skipped.
6. `ZeroDowntime.terminateEnvironment` threw `MissingFormatArgumentException` when the environment was
   already gone.
7. `ZeroDowntime` gave the clone the name of the live environment unless the name was longer than 38
   characters, and tracked only the last clone when there were several environments. The clone now
   takes the other of `name` / `name-2`, all environments are checked before anything is created, and
   every clone is swapped, or rolled back, with its template deleted either way.
8. An exception thrown by a `release()` replaced the one that stopped the chain. It is now attached
   as suppressed.
9. The console was HTML-escaped. See spec 04.

Found by the review of the PR (#119), fixed after it:

10. A failed CNAME swap stopped `release()`: the old environments that were already replaced kept
    running, the other clones and the templates stayed, and the next deployment found both `name` and
    `name-2`. Each step now runs whatever happened before; a clone whose swap failed is terminated and
    its live environment kept.
11. An environment on the version label was skipped whatever its status, so a deployment run while an
    update to that label was still going (or about to be rolled back) reported success at once. It is
    now skipped only when `Ready` (and `Green` with `checkHealth`; always `Green` with zero downtime).
12. Zero downtime without `checkHealth` swapped the users over to a `Red` clone and terminated the
    healthy environment. Zero downtime now always waits for `Green`. This changes jobs that relied on
    it, only where they used to break production.
13. The temporary bundle leaked when packaging failed, and a failure of the final describe (only there
    for the result) failed a deployment that went through.

Also: the wait checks first and sleeps between attempts, instead of sleeping `sleepTime` before the
first look at a description fetched before the sleep. An environment that is already `Ready` no
longer costs 90 seconds.

## Assumptions that only a real deployment confirms

These are what `FakeBeanstalk` encodes. If one is wrong, fix the fake first and let the tests show
what breaks.

- After `UpdateEnvironment`, `DescribeEnvironments` reports the new version label while the status is
  `Updating`, and reverts to the old label when the update is rolled back. The rollback detection
  ("`Ready` on another version, after at least one sleep") depends on it. If the old label is reported
  until the update completes, nothing breaks; if the status can stay `Ready` for longer than
  `sleepTime` after the call, a deployment would be failed wrongly.
- The `name` / `name-2` alternation is what the original code meant. It is inferred from the code that
  looked for a free name among candidates; #70, #67 and #68 were not reproduced.
- A terminated environment is `Terminating` for a while and keeps its name until it is gone; the
  fake models it, and the step refuses to create a clone under such a name.
- Whether AWS refuses to terminate an environment that is still `Launching` is not known. The fake can
  refuse (`refuseTerminateWhileLaunching`); the rollback then reports it and goes on.
- After the CNAME swap the step sleeps `min(sleepTime, 15)` seconds and terminates the old
  environment, as before (it was a fixed 15). Whether terminating that soon always works was not
  checked.

## Verification

`DeployerChainTest`, 32 tests; see spec 05. The tests were written with the fixes, not before them.
