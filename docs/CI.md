# Public Android synthetic QA (reviewed dispatch only)

The integrated and native workflow definitions are registered on the default branch, and reviewed candidates have run. The default branch is the source/provenance record, not the combined runtime candidate. See the [current verified results](QA-STATUS.md) for exact source revisions and outcomes.

- Integrated QA executes only on `qa/integrated-runtime`. FULL retains the original mandatory pointer, SAF, independent package and semantic gates. DOCX_SEMANTIC is a separate fresh-AVD supplemental cohort and cannot satisfy the mandatory original pointer/SAF gate.
- Native QA executes only on `qa/native-runtime` with one separate fresh-AVD NOTEBOOK, FORMAT or XLSX cohort.
- Each requires explicit dispatch, an exact reviewed commit, independently checked content/input-lock SHA-256 and synthetic-only free-runner acknowledgment. Dedicated request-only launch gates may dispatch once after validating the review; ordinary source pushes, pull requests, schedules and releases do not trigger Android QA.

The detailed implementation and fail-closed review gates live in the [integration branch CI plan](https://github.com/leo-bit5567/Offline-Office/blob/qa/integrated-runtime/docs/CI.md). Jobs are restricted to the public repository's standard Ubuntu 24.04 hosted runner with hardware-accelerated synthetic Android, a bounded runtime, pinned official tools and verified build inputs. If prerequisites fail, the job stops without moving to paid runners or software CPU fallback. A fresh disposable signing identity is permitted only inside isolated QA; no signing key or APK is uploaded or released.

Public QA reporting is limited to sanitized phase and aggregate synthetic test results. No real user files, raw diagnostics, screenshots, environment dumps, or private/unreleased APKs are exposed. A QA run is not release clearance or physical-device performance evidence. Final third-party/security review, actual Android runtime and remaining release acceptance gates still apply.
