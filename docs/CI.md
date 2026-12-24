# Proposed public-safe CI plan (disabled; no active workflow)

No GitHub Actions workflow is present in this source-only snapshot. No automatic push, PR, schedule or publication trigger. The prior engineering workflow required exact private/unreleased APKs and a private repo; do not activate or copy it here. Do not upload unpublished test APKs or artifacts to a public repository or public workflow outputs.

A future manual-only workflow may be reviewed after all build inputs, source provenance and licenses are cleared:
1. Manual workflow_dispatch only, default NO for explicit readiness/approved free-budget confirmation; official full-commit-pinned actions, read-only contents permission, no persisted checkout credentials, one standard Linux job with bounded timeout and serialized execution.
2. Build from the reviewed public source and declared inputs using pinned official Android tooling, verify dependency locks/checksums and run actual source tests. No signing key injected from repository; no releases or signing on CI.
3. For synthetic hardware Android QA, require usable KVM, official Android API image, fail closed with no software fallback, real visible editor/save/reopen and independent package validation. No real user files, accounts or credentials.
4. Only public-safe synthetic aggregate reports may be published after review; no private/unreleased APKs or private diagnostic logs. No automatic billing or paid runners; user must authorize any execution and verify current quota. No CI or release until build input/license blockers clear.

Public repository visibility is not itself approval to run automation, release, upload private artifacts or assign licenses.
