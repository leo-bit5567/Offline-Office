# Historical development QA status

Previous local engineering candidate v9: 104 unit tests in 22 suites, zero failures/errors/skips; this was verified from saved JUnit aggregate reports, not a fresh result from the source-only checkout. Prior component/browser fixtures found bounded edit/preservation and recovery behavior. Runtime is still unverified.

- Android file chooser defect in an earlier build was resolved in isolated Android QA. Editor end-to-end did not pass: initial local main-frame error, later WebView renderer failure and virtual-device boot instability. No physical ARM64 correctness/performance claim.
- Android system chooser, visible DOCX text, real edit, verified Save Copy, independent package inspection, reopen, rotate and provider failures are still required as a real Android acceptance gate.
- Runtime coverage for XLSX, PPTX, ODT/ODS, EPUB, PDF, notebook, Arabic/RTL and text is outstanding. Unsupported edits remain explicitly blocked. One virtual-device success would not establish physical low-end performance.
- Validate one active editor, bounded recovery, device process kill, revoked SAF grants and failure-safe handling. Internal snapshots can be atomic; arbitrary external provider writes cannot be assumed atomic.
- Reproduce clean build, complete licensing/dependency review and public release review before publishing any signed binary. No external CI or test service has been triggered as a result of preparing this source snapshot.

Private logs, original signer identities, unpublished APK hashes, screenshots and binary fixtures are not published in this repository. No user files or real account data are needed for testing.

## Source regeneration checkpoint

All 21 required fixture paths are now deterministically generated from project-owned synthetic source. Two independent generations in the pinned environment matched byte-for-byte; independent ZIP/XML and document reread checks passed. Original fixture-dependent production classes and test assertions were compiled with Kotlin 2.2.21, ECJ and JUnit 4.13.2; 36/36 tests passed on the regenerated fixtures. These edited pairs are synthetic lexical package mutations, not actual interactive editor saves. No full Android Gradle build or device test is implied. See [fixture recipe](FIXTURES.md) for reproduction.

## Native PDF reproducibility checkpoint

Rebuilding the two JNI bridges from recovered project source, pinned HarfBuzz and NDK reproduced historical v9 bytes exactly; verified official PDFium prebuilt members also matched. The local QA stage verified all 29 runtime notice hashes and the exact Debian DejaVu Sans font, rejected corrupted archives before compilation and refused existing output directories. Independent PDFium source-to-binary rebuild and real Android runtime are not verified. See [native PDF recipe](PDF-NATIVE.md).

## Web editor reproducibility checkpoint

Independent source builds reproduced all 65 historical DOCX/XLSX/ODT/ODS asset files exactly. Strict staging refused missing, altered, extra or linked files and existing destinations. The actual four local browser editors passed visible render, no-op byte identity, keyboard edit, snapshot/Save verification, protected image preservation, independent format reading and reopen; no off-origin requests were observed. A separate sanitizer 3.5.2 candidate passed targeted guardrail and fidelity host tests without replacing the historical build; remaining security, license and Android runtime gates are not cleared. See [host evidence](../tools/web-assets/TEST-RESULTS.md) and [security review](../tools/web-assets/SECURITY-REVIEW.md).

## DeckCraft source-compiled candidate checkpoint

The exact pinned Rust source and locked dependencies compiled and optimized successfully. The new WASM differs in bytes from the historical module; import/export names and kinds match, not a full signature/link proof. Host Chromium tests on historical and distinct raw/Brotli candidates passed no-op, notes edit, whitespace refusal, independent reopen, undo and preview stability. After the same edit, all 75 uncompressed ZIP members matched exactly, although the overall ZIP archive bytes differ. Worker source bundling, final dependency/codec license closure and Android runtime remain unverified. See [DeckCraft QA and provenance](../tools/web-assets/deck/README.md).

## Distinct source-derived candidate checkpoint

The new DOCX DOMPurify 3.5.2/recovery/notes candidate independently reproduced all 68 expected files, passed four-format actual host edit/save/reopen, bounded hostile package refusal and seven native JVM preservation tests. Untouched complex footnotes now remain byte-identical; actual Arabic note edit preserves the second unchanged note and Wingdings symbol. The new DeckCraft worker is source-built with raw same-origin WASM, no JS Brotli/cache and restricted decoder target dependencies. Actual host notes edit/save/reopen/undo and 75 uncompressed entry preservation passed, plus a synthetic media passthrough test. Android native media-present import still fails closed, so host preservation is not Android media support. No new Android runtime pass is claimed. See [DOCX candidate](../tools/web-assets/candidate/README.md) and [DeckCraft candidate](../tools/deckcraft/README.md).

## DeckCraft deterministic source-build checkpoint

Two full source-recipe builds in different absolute roots with distinct physical Cargo caches and Rust sysroots produced all 387 staged files and 379 notices byte-for-byte identical. The new restricted raw WASM differs from the earlier unremapped candidate only in that stage file; worker bytes and all other 386 asset hashes match. Fresh local host notes edit/save/reopen/undo and preview checks passed and all 75 uncompressed output package entries matched the prior verified result. Actual separate GitHub runner and Android runtime remain unverified. See [deterministic source recipe](../tools/deckcraft/DETERMINISTIC-BUILD.md).
