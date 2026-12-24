# DeckCraft / PPTX source recovery and audit (not release clearance)

**Source-only additive patch for the public repository.** Place `tools/web-assets/deck/` at repo root. No app assets, compiled engine/worker, fonts, fixtures, raw logs, user data or signing material are present. No automatic Gradle build/staging, installation or publishing. `wrapper/` contains exact recovered project-owned v9 JS/HTML/CSS, and `native-reference/` contains historical native preservation validators/tests. `patches/` records the historical speaker-notes adaptation and a source-level cache-off change. Do not reapply historical native patches to current main or replace current native source from these snapshots: they describe the earlier source. Read-only comparison at main `d5c7726d` found DeckExportPolicy.kt, NotesExportPolicy.kt, and DeckExportTest.kt exact historical blob matches; DocxPolicy.kt and NotesExportPolicyTest.kt differ (current versions must be retained). Historical patch is preserved for provenance only.

## Exact upstream pins

Official repositories and independently checked source commit relationships:

| Source | Commit |
|---|---|
| [Omnitext](https://github.com/hikashop-nicolas/omnitext) | `af3a56c12061d9b524b6f60cc2f752925c862e1a` |
| [Craftbridge](https://github.com/hikashop-nicolas/craftbridge) (Omnitext `craftbridge.rev`) | `15b6799b5321f7ddc31cef33659fac45c5dad204` |
| [DeckCraft fork](https://github.com/hikashop-nicolas/deckcraft), Craftbridge `deckcraft.rev` | `d3772b9718807b45cbd0d1aa26d2e987150822b3` |
| [craft-libs fork](https://github.com/hikashop-nicolas/craft-libs) | `f2f338a0b3f6603b838c809cea0ac7ea6cfbf05d` |
| [craft-libs upstream](https://github.com/storytold/craft-libs) (also in lock) | `82ae5969349f2f70175011e01983eea32e4ae905` |
| [craft-fonts](https://github.com/storytold/craft-fonts) | `aced4137c022f1f587624d48e81ec77e1914a9cc` |
| [egui fork](https://github.com/storytold/egui) | `07c20531f89717e461c0f387dd1f9649553f9321` |

Exact DeckCraft Cargo.lock SHA-256 `73af4cc2bd177bdddcb844fd5c9e612ca56e9ce0dda79868131e63144acda2a6`. Full original lock, package manifests, upstream Craftbridge package lock and target/runtime inventory in `pins/`. Rust **1.99.1** (`58cf8f9c3`), target `wasm32-unknown-unknown`, wasm-bindgen-cli **0.2.129**, Binaryen **133** verified from original upstream official sources and local tool checks. Binaryen official x86_64 tarball SHA `2dc9c7813f5375db93d96ead4b78222fcc3e2677bbb832297af4797782a37489` (as pinned in Omnitext CI). Upstream CI Node major 24; exact CI Node patch level not verified. Cargo release uses `--locked --no-default-features`, fat LTO, codegen-units=1 and pinned package optimization profile. wasm-bindgen web omit-default-module-path; wasm-opt `-Oz` and required features; Brotli quality11 lgwin24 size hint. The original shipped `fflate.js` matches npm fflate **0.8.3** `package/esm/browser.js` (90,922 bytes SHA `b7ca4450b19559a1d50eb381adcee94b82449674be4cd17789d9beba7e6122a1`), not later 0.8.4. Official npm Brotli JS 2.2.0 lock integrity and gitHead `b382e31f2aec134a22003303c1e8aaa8bfe9ea43`.

## Reproduction — explicit local QA only

In separate isolated build directories, fetch/check out above exact official commits, verify lock SHA, install official verified toolchain and resolve locked Cargo archives with explicit build-time network access. Use pinned font tree, including exact Inter. After reviewing source, build offline from populated cache:

```sh
DECKCRAFT_SRC=/path/to/pinned/deckcraft-worktree \
CRAFT_FONTS_DIR=/path/to/pinned/craft-fonts-worktree \
OUTPUT_DIR=/path/to/new/private-candidate-output \
  bash tools/web-assets/deck/build-source.sh
```

This produces a distinct optimized WASM/glue candidate, not an automatic Android asset stage. Exact historical worker reconstruction can be reproduced only by verified official deployed source asset (SHA below) passed into `patches/disable-worker-cache.py`, which asserts exact input and output hashes and applies one replacement. `disable-worker-cache-source.patch` is reviewed equivalent source change and `git apply --check` passed on pinned Craftbridge. Full worker Vite bundling from source and byte-exact historical module reproduction remain open; do not silently substitute rebuilt binary. `/assets/deck/` must use bounded local bridge, CSP, no external navigation, no INTERNET, no unconditional deck save, original ZIP preservation and native export validation.

## Historical and independently compiled identities (kept separate)

| Item | Bytes | SHA-256 |
|---|---:|---|
| Historical official Brotli WASM | 4070272 | `fca62412be729ce3a6f282ba3ede547e9c1153d914a58dbaea82d18adfad0940` |
| Historical decompressed WASM | 14653138 | `51255d1d89b2a6621d2e74c015b6e63d553bdd1c108e9aba0492e8ad4fa8e2c9` |
| Independent local Rust optimized WASM | 14674990 | `71730d35282cb14a4e53bd6e6e5e880eaeaa4ffcce7b08ee1aa3f28c32dd2fe5` |
| Independent local Brotli WASM | 4070966 | `563002d7609a9dee80252ab472a1832a44f0d055d269ca8fdc6a3b87558ce399` |
| Official deployed worker | 100774 | `710a3ec9b7646d6b46794a6165f9fab2b58a2fa5842f0a8f5d2aa4f2f72c2168` |
| Historical cache-disabled worker | 100699 | `60996f698a4f28c2eafb40b8d33df8278c66ffbfa40d0e009e248e0d2c08383e` |

Official deployment asset URLs (historical input, not source build proof): `https://hikashop-nicolas.github.io/omnitext/assets/worker-BinmvJnj.js`, `https://hikashop-nicolas.github.io/omnitext/assets/deckcraft_wasm_bg.wasm-CtXewnwb.br`. All 12 historical deck payload hashes matched prior proof (`pins/v9-asset-sha256.txt`). Independent source compile succeeded after a bounded cached continuation; raw and Brotli output **differ from historical byte hashes**. Both optimized modules compile with identical 4 import and 37 export name/kind arrays; not a full type/link proof. Different source-path prefix strings plausibly contribute to byte differences; not demonstrated sole cause. Do not overwrite or redistribute historical or rebuilt assets.

## QA evidence (host, not Android)

Actual local Chromium 158 tested original historical payload and newly source-compiled raw and Brotli payload using historical cache-disabled worker. Synthetic reordered deck with duplicated note text: all runs passed exact no-op original bytes, invalid edge-whitespace rejection, rendered preview unchanged on edit, exactly one eligible note text span modified, every unrelated package member unchanged, independent python-pptx reopen, byte-identical undo, and reopened edited marker. Historical vs rebuilt host output: same 75 ZIP member names/order and all 75 uncompressed entry bytes **identical**, not the ZIP container archive hashes (metadata differs). Preview PNG exact across both outputs. No off-origin request/error observed in these test runs. No actual Android test, full worker source bundling, or release claim. Fixtures/logs remain separate, not included. Other product formats and real-world deck fidelity not covered.

## Notice inventory and remaining gates

Resolved locked Cargo tree for `deckcraft-wasm --target wasm32-unknown-unknown --no-default-features -e normal` has 239 unique conservative nodes (195 registry archives checksum-verified; 44 Git/local nodes). Source-path evidence in historical optimized WASM confirms 63 registry crate versions, all verified against lock. This is graph/lower-bound evidence, not proof of final optimized linked membership. The 354 registry/VCS notice files and 19 Git notices are kept separately; regenerate and verify rather than commit duplicate bulk notices. Test-only use of `collect-notices.py` on exact local inputs succeeded with all 195 locked registry archives, all 354 registry/VCS files and all 19 Git notice files. It verifies all source SHA256 before writing into a **new private** output directory. The five missing-in-crate notice files have pinned VCS URLs and SHA checks; use verified local `--extra-root` or explicit `--fetch-missing` for only those sources. No automatic publish/staging:

```sh
python3 tools/web-assets/deck/collect-notices.py \
  --cargo-home /path/to/locked-cargo-home \
  --deckcraft /path/to/pinned/deckcraft --craftbridge /path/to/pinned/craftbridge \
  --craft-fonts /path/to/pinned/craft-fonts --fetch-missing \
  --output /path/to/new/private-notice-collection
```

Embedded Inter gap resolved: historical optimized WASM's 4,131 active data segments reconstruct memory. Exact pinned Inter Regular SHA `40d692fce188e4471e2b3cba937be967878f631ad3ebbbdcd587687c7ebe0c82` is fully present at memory offset 2,237,244; Inter Bold SHA `288316099b1e0a47a4716d159098005eef7c0066921f34e3200393dbdb01947f` at 2,648,884. Exact external NotoSansArabic.ttf SHA `63111b5b2e074dd48cc67692e0a2726d86ee94c1c37fe8598257b7b4e87e869e`. OFL notices exactly match pinned source. Fonts not distributed here. Git dependency notices, ICC notices and other transitive fallback fonts remain in private collection. Recipe only includes actual license texts relevant to delivered patch context, verified Inter/Arabic OFL, fflate license and Google Apache header.

**Release still blocked.** Brotli JS package declares MIT but decoder source contains Google Apache-2.0 headers. Exact expected MIT copyright/license text could not be established in package or attempted exact VCS paths; do not invent copyright. Apache header/text included. Full generated glue, Rust std, linked dependency and asset notice closure needs review. Cargo resolved graph shows `craft-video` features av1/h264/hevc/vp9/threads and `craft-audio` opus-decode even with outer no-default engine flags. Optimizer/target cfg may omit subsets; neither assert all absent nor legal codec/patent clearance from cargo output. Final linked dependency/codec and licensing review, fresh full worker source build and actual Android runtime verification remain required. Do not publish, stage into Android app, or distribute historical/new compiled payloads on strength of this source-only patch.

## Proposed next notice-only update (not yet a reviewed lock)

The next candidate expects 24 pinned Git notice paths (previous exact collection 19) and 392 total DeckCraft asset paths / 384 notice paths. Only five added source notice files: pinned egui font license texts and pinned craft-libs-upstream PDF-writer MIT/Apache texts. Prior WASM/font/adapter bytes remain unchanged. The updated Git notice inventory and exact expected SHA manifests are supplied for independent collector regeneration; no rebuild of the entire DeckCraft source tree is asserted by this source-only delta. Project license and unresolved Temml/native codec attribution remain gates.
