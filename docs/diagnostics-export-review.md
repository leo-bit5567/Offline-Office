# Diagnostics export lifecycle review candidate

Base: the source checkpoint commit 535f98f72482b2911f96212d43aee13ceb9cc7d6.
This is an isolated source review, not the previously assembled APK or a release.

The exported log remains limited to the existing fixed diagnostic vocabulary. A
single Activity-owned picker operation uses its own random registry key; that key
and at most 32 KiB of the typed UTF-8 report can be restored from the Activity
state. The picker is re-registered on recreation before the editor UI is mounted.
A cancellation is quiet, a result with no eligible report explicitly requests a
fresh export, and a restored incomplete write is never replayed. A late result
for an abandoned key cannot consume the current report. The existing
SafDocumentCopy write-and-readback gate is unchanged. No new permissions,
telemetry, raw errors, document contents, filename logging, or user input fixtures.

Verification at this checkpoint: independently compiled the pure Java state
model with JDK 21 using Java 17 source/target and ran all eight JUnit 4.13.2 unit
tests (JUnit and Hamcrest artifacts matched the existing Gradle verification
lock). Both changed localized resource XML files parsed and have one matching
new string. This is not an Android build; the Activity/Compose integration,
resource linking, actual picker recreation, cancellation, and visible export
outcome still require the full pinned Android build and synthetic device QA.

No APK, runner dispatch, main-branch change, or distribution approval.
