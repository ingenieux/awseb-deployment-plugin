# 07. Release and hosting

Status: open. Decisions 1, 2 and 5 are the maintainer's and involve GitHub; 3 and 4 are applied in the
working tree as recommended.

## Facts

- The plugin is hosted by the Jenkins project as `jenkinsci/awseb-deployment-plugin`
  (`br.com.ingenieux.jenkins.plugins:awseb-deployment-plugin`), but development and the 0.3.20 and
  0.3.21 tags live in `ingenieux/`. The jenkinsci fork has commits only up to 0.3.19.
- Jenkins hosting expects the canonical repository to be the one under `jenkinsci/`, built by
  ci.jenkins.io from a `Jenkinsfile`, and security fixes to go through the Jenkins security team.
- `pom.xml` uses `maven-release-plugin` versioning, now `0.4.0-SNAPSHOT`. `scm` points to `ingenieux/`
  over https and no longer names a wiki page or a 0.3.8 tag.
- jenkinsci PR #8 is open against the fork, from a contributor who did not know `ingenieux/` existed.

## Decisions needed

1. **Canonical repository.** Either push `ingenieux/master` to `jenkinsci/master` and continue there
   (what the Jenkins project expects, and what makes PR #8's author and dependabot land in one place),
   or keep `ingenieux/` and mirror. Recommended: move to `jenkinsci/`, archive or redirect `ingenieux/`.
2. **PR #8.** It cannot merge once the fork is synced (different base). Recommended: sync first, then
   ask the author to review this tree, credit them, and close the PR; their tests for permissions were
   the model for the ones here.
3. **Version.** Applied: `0.4.0-SNAPSHOT`. The baseline jumps from Jenkins 2.121 to 2.580 and from
   Java 7 to 21, failures become failures (spec 06), and a new step appears (spec 08). Still open:
   JEP-229 incremental versions (`${revision}${changelist}` with the CD workflow) instead of
   `maven-release-plugin`, which only makes sense once on `jenkinsci/`.
4. **Baseline.** Applied: the latest LTS line, 2.580.3 / Java 21 (spec 01 step 4, with its impact).
   Steps 3 (2.555.3) and 2 (2.479.3 / Java 17) are verified fallbacks.
5. **0.3.20 and 0.3.21.** #106 asks for their removal from the update center. A working release that
   reads both configuration shapes (spec 03) makes that unnecessary; say so on the issue when released.
6. **Before the first release:** one real deployment per mode (specs 05 and 06 list what the tests
   assume about the service), and a `config.xml` from a real 0.3.19 job checked (spec 03).

## Housekeeping, no decision needed

- Add a `Jenkinsfile` (`buildPlugin`) for ci.jenkins.io when moving to `jenkinsci/`; there is none
  now, since nothing would run it.
- Delete the stale branches in `ingenieux/` (eight `pixeebot/*`, the dependabot one, merged PR heads).
- Close superseded PRs and issues with a pointer to the release (list in spec 00).
- Done: `.hgignore` deleted, the README no longer mentions Gitter. (`awseb-deployment-plugin.iml` was
  never tracked; it is a local, ignored file.)
