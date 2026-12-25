# Run 17: exact target navigation (QA-only)

Base: `35efecaa5c0dfdf933cec44a5f99623a27c7fed5`. [Run 16](https://github.com/leo-bit5567/Offline-Office/actions/runs/51721162439) verified the calibrated display, emulator framework radio/network isolation, and all six SAF cases; DOCX identity/resolver passed, but edit/save/reopen failed at `DOCUMENT_VISIBLE / NODE_TIMEOUT`.

Run16 reproduced a real DOCX visibility failure: the editor reported ready, but the strict marker locator rejected Chromium's explicit offscreen target flag. The diagnostic accessibility tree showing marker text did not prove that the rendered glyphs were on screen. All six independent SAF tests passed.

The QA-only repair requests one source-supported, target-specific ACTION_SHOW_ON_SCREEN for the unique exact synthetic original paragraph. It refuses ambiguous or stale targets, missing action, wrong window/profile, or occlusion. It no longer guesses a swipe direction. A successful navigation request does not count as a visible document: the test must reacquire fresh exact character geometry and corroborating pixels, then complete the unchanged real edit, verified Save Copy, independent intended-paragraph/export verification, and reopen checks. The fixed QA_MARKER3 diagnostics report only navigation/target enums, not document data or coordinates.

Actual full instrumentation source compiled; 205 Java host assertions and 50 Python regression tests passed, including negative navigation and privacy controls. The patch changes no app code, fixtures, network permissions, or release acceptance. Actual Android target navigation and DOCX edit/save/reopen still require runtime proof; no release claim.

Independent review reproduced the competing-token and impossible-report cases, verified the corrected source, and reran full instrumentation compilation, 91 fake-action checks, 12 marker protocol, 10 static and 14 runtime controls. Representative Chromium source describes the offscreen flag separately from visibility and routes ACTION_SHOW_ON_SCREEN to scroll-to-visible; action acceptance is not evidence of actual scrolling. The pinned Android provider itself still needs runtime verification.

No generated asset, dependency, tool, fixture, application, or workflow changes. Existing 117 JVM, three DOCX, six SAF, independent package, and strict radio/profile/license gates remain.
