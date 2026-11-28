# 04. Form endpoints

## Problem

- `doValidateCredentials` and `doValidateCoordinates` call AWS with a credential chosen by id. They
  had no permission check and accepted GET, so any user with read access could make the controller
  use any AWS credential it can see, and the same could be triggered cross-site.
- `doFillCredentialIdItems` returned an empty model to users without `Item.CONFIGURE`, which makes
  the form drop the stored value when such a user can still submit it.
- The `doCheck*` methods dereferenced a possibly null `value`.

CVE-2020-2174 (stored XSS through `okWithMarkup`) was fixed in 0.3.20 by wrapping every value in
`Util.escape`, and by escaping the build console as well, which only made the log show `&#039;` for
quotes. Both are gone: validation results are now plain text (`FormValidation.ok/error`, which Jenkins
escapes itself, turning line breaks into `<br>`), so there is no markup left to escape, and the
console is printed as is. `validationOutputIsEscaped` covers it.

## Decision

- `doValidateCredentials`, `doValidateCoordinates` and `doValidateUpload` are `@POST`.
- The first two require `Item.CONFIGURE` on the job from `@AncestorInPath`, or `Jenkins.ADMINISTER`
  when there is no job in the path. `doValidateUpload` only formats strings and needs no permission.
- The credential used for validation is looked up in the context of that job, as `ACL.SYSTEM2`.
- `doFillCredentialIdItems` uses `StandardListBoxModel`: without `EXTENDED_READ` or `CONFIGURE` it
  returns only the current value; with it, the empty value, the AWS credentials visible from the job,
  and the current value.
- `Util.fixNull` on every `doCheck*` input.

## Verification

`credentialsAndValidationRequirePermission`: a user with only read gets one item from the drop-down
and `AccessDeniedException3` from both validation endpoints; a user with `CONFIGURE` sees the stored
credential.

`@POST` itself is not asserted by a test. `f:validateButton` posts on current core, so the form keeps
working; that was not checked in a browser.

## Left open

- A blank credential on "Validate Credentials" runs the default provider chain on the controller, so
  a job configurer can learn which buckets and applications the controller's own identity sees. It
  was already so; it is now limited to `Item.CONFIGURE`. Decide whether to refuse blank there.
