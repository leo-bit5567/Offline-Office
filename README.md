# Offline Office

[Latest verified QA status (26 December 2026)](docs/QA-STATUS.md) — actual synthetic Android results, host evidence, and remaining release gates.

**Public source-only engineering snapshot (v9). Not a release or installable app.** The original private engineering candidate contained third-party compiled editor/native artifacts and synthetic test binaries that have deliberately been withheld pending source provenance, dependency and license review. No APK, signing credential, user document or vendor binary is included. This source snapshot does not contain a grant of rights or any new project open-source license.

## Goal

A lightweight Android-only office suite with offline editing, local Save Copy and no runtime Internet permissions. Existing source covers Android API 31+, target API 36; native Compose UI, bounded local editors, verified private recovery and file-intent handling. The development package identifier is org.example.officeshell.office.qa.

## Scope and status

| Format / area | Source/component capability | Runtime evidence and limits |
|---|---|---|
| TXT | Bounded UTF-8 editing, undo and private recovery | Very large text editing and physical device latency |
| DOCX / XLSX | Local WebView engine adapters and native conservative package-preservation verification | Editor artifacts omitted here; DOCX file resolution verified on synthetic Android, but neither original DOCX nor XLSX edit/save/reopen has passed; broad advanced compatibility unproven |
| PPTX | Bounded ordinary slide, simple table and notes text editing; exact package verification | Compiled local WASM omitted; full structural/format fidelity unsupported |
| ODT / ODS | Scoped editing and native package validation | Complete format fidelity and device QA; ODP/legacy unsupported |
| EPUB | Bounded EPUB3 text/RTL preview, resource/chapter/metadata edits, validated export | Bounded EPUB text Save Copy/reopen passed synthetic Android; full styled authoring/pagination and physical devices unverified |
| PDF | ARM64/x86_64 bridge interface, bounded existing ordinary-run edit path and stage validation | Native libraries/fonts omitted; bounded scoped edit/Save Copy/reopen passed synthetic Android; physical runtime and broad object/script coverage unverified |
| Notebook | Editable native ink notebook, private persistence | Bounded ink/pages/reopen/export/import passed synthetic Android; physical stylus and broader compatibility unverified |
| Android UI and recovery | Adaptive home, file intake, local recents, one active hot editor and up to 20 private entries | Six synthetic SAF checks passed; device performance, broader lifecycle/process death; external writes are not atomic |

Historical private build evidence: **104 JVM tests in 22 suites passed**, no failures/errors/skips, but that is not a result of this source-only tree and is not Android UI validation. With regenerated fixtures, a separate host run compiled the original fixture-dependent policies/tests and passed 36/36; this does not establish a fresh full Gradle build or Android runtime result. Later reviewed runtime branches have real synthetic Android results for the bounded native EPUB/PDF/notebook and SAF cases; original DOCX and XLSX Android edit/save/reopen remain unproven. See the [current QA status](docs/QA-STATUS.md) for exact reviewed revisions and run outcomes. This snapshot requires restored verified build inputs and fresh testing before any release.

See [build prerequisites](docs/BUILD.md), [historical QA checkpoints](docs/QA.md), [fixture regeneration](docs/FIXTURES.md), [third-party obligations](docs/THIRD_PARTY.md) and [synthetic CI process](docs/CI.md).

## Repository contents

- app/: original Kotlin/Java app source, Android resources, Gradle config and JVM test source.
- qa-ui-tests/ and qa/standard-junit/: synthetic instrumentation source/build config. The public JUnit harness requires explicit local expected APK/signer identity arguments rather than hardcoded private artifact identifiers.
- tools/generate_synthetic_fixtures.py and tools/generate_regression_fixtures.py: project-generated benchmark and all 21 named regression fixture paths. Generated edited pairs are synthetic package mutations, not captured interactive editor saves.
- docs/: release limitations, missing inputs, build prerequisites, public-safe aggregate QA report. No private binary digests or signed artifacts.

Reviewed synthetic Android workflows are registered and have run on the separate runtime branches. They require explicit workflow dispatch, exact reviewed commit and lock, and synthetic-only acknowledgment. Dedicated request-only launch gates can dispatch a reviewed candidate; ordinary source pushes, pull requests, schedules and releases do not trigger Android QA. See [CI process](docs/CI.md) and [current results](docs/QA-STATUS.md).

## Source reproduction updates

- [Deterministic regression fixtures](docs/FIXTURES.md): all 21 required resources regenerated; 36 original JVM policy/recovery tests passed.
- [Native PDF recipe](docs/PDF-NATIVE.md): both JNI ABIs reproduced byte-for-byte; no compiled library or font published.
- [Web editor recipe](tools/web-assets/README.md): 65 DOCX/XLSX/ODT/ODS asset files reproduced byte-for-byte; actual local browser edit/save/reopen passed in all four formats. A separate [sanitizer upgrade review](tools/web-assets/upgrade-review/README.md) is not promoted to the historical build.

These are source and host evidence, not a distributable release or complete license/security clearance. Complete Android runtime, final linked dependency/notice inventory and release gates remain open.
- [DeckCraft/PPTX source audit](tools/web-assets/deck/README.md): a distinct pinned-source WASM rebuild passed actual host notes editing and exact 75 uncompressed ZIP-member comparison. It is not byte-identical to historical v9; worker source build and linked dependency/codec notices remain release gates.

### Distinct source-derived QA candidates

- [DOCX 3.5.2 candidate](tools/web-assets/candidate/README.md): 68 exact regenerated asset files, sanitizer upgrade, bounded package validation and an untouched-footnote preservation fix; protected body/note/symbol host roundtrips passed. Other web editor assets remain historically identical.
- [Restricted raw DeckCraft candidate](tools/deckcraft/README.md): complete source-built worker and distinct raw WASM, no JS Brotli or cache dependency, restricted decoder graph; host notes roundtrip passed. Embedded audio/video playback, editing and new posters are unsupported, and the native app continues to reject media-present decks.

Neither candidate is historical byte identity or finished Android runtime evidence. Build only for reviewed isolated QA; compiled assets are excluded from this public repository.
