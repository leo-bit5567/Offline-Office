# Build prerequisites: intentionally incomplete public source snapshot

The historical engineering environment used JDK 17, Gradle 8.13, AGP 8.13.2, Kotlin/Compose plugin 2.2.21, Android SDK 36 and build-tools 36.0.0, NDK r27c for PDF JNI. Direct dependencies in Gradle are pinned; official Maven repositories are configured. No Gradle wrapper, complete lockfiles, third-party asset source/build provenance or signing keys are contained here.

The original private build contained the following omitted prerequisites:
- Verified local DOCX/XLSX/ODT/ODS editor assets remain excluded from the repo; their pinned historical source, source patches, lockfiles, notices and fail-closed local build/staging recipe are now in [tools/web-assets](../tools/web-assets/README.md). Historical sanitizer/security and embedded-origin reviews are outstanding. PPTX/DeckCraft WASM source-to-binary rebuild and transitive review remain separate blockers.
- Reviewed PDFium/HarfBuzz native libraries and font assets for ARM64 and x86_64. Exact project-owned JNI source, official dependency pins, local QA reconstruction recipe and notice inventory are now documented in [PDF-NATIVE.md](PDF-NATIVE.md). Historical reproduction is not distribution clearance.
- Generated regression and instrumentation fixtures. All 21 named paths can now be generated from project-owned source; follow docs/FIXTURES.md. No old binary documents are required for these fixture-dependent host policy tests.

Do not copy arbitrary downloads into the app or bypass the preBuild check; audit the complete source/versions/third-party licenses, construct reviewed assets, then update build input verification and document exact hashes. Public source-only checkout is intentionally not an installable product; an incomplete bundle must not appear usable.

After all prerequisite assets have been reconstructed from reviewed sources, verify on a clean environment with pinned official tools. Local preflight fails if the reviewed input families are missing. Historical command shape:
    gradle --no-daemon --max-workers=3 -Pandroid.builder.sdkDownload=false :app:testDebugUnitTest :app:assembleDebug
    gradle --offline --no-daemon --max-workers=3 -Pandroid.builder.sdkDownload=false -PofficeAbi=arm64-v8a :app:assembleRelease
    gradle --offline --no-daemon --max-workers=3 -Pandroid.builder.sdkDownload=false -PofficeAbi=x86_64 :app:assembleRelease

Build-time official dependency downloads differ from app runtime Internet access. The developer must verify no INTERNET / ACCESS_NETWORK_STATE permission in the merged APK. Only sign locally, with a separate disposable QA key controlled outside source control, and verify signature/application ID/version/ABI; never commit keys or claim a rebuilt APK is identical to an earlier private artifact. No published APK is supplied here. No new Gradle build was executed for this source-only snapshot.

## DeckCraft source candidate

The [DeckCraft source recipe](../tools/web-assets/deck/README.md) records the verified upstream pins, original lock, local WASM build and notice reconstruction. The optimized source-compiled module is a distinct candidate, not an exact historical module; the host notes-edit proof passed but the complete source-built worker/asset stage and Android runtime remain unverified. Do not silently substitute either module or bypass review.

## Source-derived QA candidates (separate from historical identity)

The [new DOCX candidate](../tools/web-assets/candidate/README.md) provides a clean source build and strict verification of 68 expected asset files; the [new DeckCraft contract](../tools/deckcraft/README.md) builds a fresh worker and restricted raw WASM into a separate local QA output. These recipes supersede no historical manifest, do not automatically stage public assets, and require review and distinct candidate APK identity. The DeckCraft core commands and host integration passed; a separate clean end-to-end wrapper-script invocation remains unverified.

The [deterministic DeckCraft follow-up](../tools/deckcraft/DETERMINISTIC-BUILD.md) now remaps local compiler paths and verifies the exact 387-file output. Two independent full local invocations passed; keep this distinct expected asset lock and fail closed on a different remote build result.
