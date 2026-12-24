# Reviewed Android QA launch gate

This branch is a narrow operator path to dispatch the existing, separately reviewed public synthetic Android QA workflow without manually copying three inputs. Keep its workflow separate from application branches and do not merge it into main.

A single non-forced push containing **only** `.github/qa/launch-request.json` on `qa/launch-gate` may request one already-reviewed candidate on `qa/integrated-runtime`. The request must contain schema 1, exact candidate commit SHA, exact reviewed lock SHA-256, and the existing synthetic-only acknowledgment. The launcher checks the immutable request and candidate files, actual candidate ref, public repo, review flags, original workflow identity and the exact existing run list. The original workflow repeats all its own gates.

It uses only GitHub's short-lived repository-scoped Actions token, with contents read and actions write; no personal access token or other secret is needed. It has no checkout and executes no input code. Standard public runner, short timeout, no artifacts, paid runner, APK publication or license acceptance. No raw API bodies or token are printed.

The concurrency and existing-run check are conservative, best-effort deduplication (GitHub does not offer atomic exactly-once dispatch). Never retry after an ambiguous response; inspect exact candidate runs instead. Do not manually launch the same candidate concurrently with the launcher. Branch writers are trusted repository maintainers; this is not a security boundary against a write administrator. New scope, cost, license or release decisions still require the owner's direction.

GitHub's documentation: https://docs.github.com/en/actions/concepts/security/github_token and https://docs.github.com/en/rest/actions/workflows#create-a-workflow-dispatch-event.
