# Diagnostics export and Files process-reclamation QA plan

**Base:** `535f98f72482b2911f96212d43aee13ceb9cc7d6` (`535f98f7`); apply with the companion diagnostics-export review repair. This is a source/manifest/test-plan addition only. It remains supplemental and unexecuted; no Android run or build is included.

## Separate self-targeted harness

The new named instrumentation component is `qa.officeshell.labqa.DiagnosticsExportSelfTargetRunner`, declared in the [standard-JUnit manifest](../qa/standard-junit/app/src/main/AndroidManifest.xml) with `android:targetPackage="qa.officeshell.labqa.junit"`. Its class is [DiagnosticsExportSelfTargetRunner.java](../qa/standard-junit/app/src/main/java/qa/officeshell/labqa/DiagnosticsExportSelfTargetRunner.java). The test verifies the self-targeted harness package, PID and UID; it obtains the candidate identity through the harness package manager and asserts candidate UID/PID are distinct. During and after `am kill` it requires the same harness PID/UID to remain alive while the candidate PID disappears and later returns different.

Only this supplemental runner entry is added. The existing `AndroidJUnitRunner` and `OwnerBuildJUnitRunner` manifest entries/classes remain unchanged. The new test is not added to the strict cohort inventory, existing verifier, or workflows; running it requires a separate explicit invocation of the named component after review.

## Synthetic-only prerequisites

Use the already registered local synthetic providers: the unknown-size pipe provider’s `ERROR` DOCX entry and `FormatQaProvider`’s `edit-supported.pdf`. The test checks candidate version code 100, full APK and signer SHA-256 arguments, lack of network permissions, and local-only pipe-root flags. Candidate package metadata is read through the harness package manager. No personal documents, accounts, remote providers, or network input are used.

## Home failure, quiet cancellation, fullscreen log, and export

From Home, open the synthetic `ERROR` entry through stock Files. Require the safe typed read-failure UI, a provider receipt proving the deliberate failure followed a partial write, and no synthetic filename, URI/authority, fixture marker/token, or raw exception in app UI or diagnostics. The report must include a newly recorded `DOCX OPEN_FAILURE READ_FAILED` event not present in the pre-import report.

In the report dialog, choose a unique synthetic Downloads name and cancel CreateDocument. Cancellation passes only when the report is unchanged, the output file is absent, and neither success, not-verified retry, nor interrupted feedback appears and Export report remains enabled. A later export passes only with visible success and UTF-8 bytes matching the visible report by exact length and SHA-256.

Then open the existing synthetic PDF from Home and confirm fullscreen state. Open diagnostics from the fullscreen PDF and verify that the same typed Home failure remains in the persisted report with the same privacy checks; no explicit component intent or instrumentation URI grant is used. Export that report and require the same visible-success and byte-exact checks.

## Separate Files-picker process reclamation

From Settings, open diagnostics and start CreateDocument with a unique synthetic Downloads name. Keep stock Files foreground and run `am kill org.example.officeshell.office`—not force-stop, rotation, or activity recreation. Require candidate PID disappearance while Files remains foreground, the harness PID/UID to remain unchanged and alive, then save and confirm the candidate returns under a different PID while remaining distinct from the harness.

After returning from Files, poll for up to 15 seconds. Accept only (1) visible exact success plus the saved report’s exact byte length and SHA-256, or (2) the exact interrupted or not-verified/retry message with the export action visibly enabled. No immediate UI snapshot is accepted; absent either outcome, the case fails.
