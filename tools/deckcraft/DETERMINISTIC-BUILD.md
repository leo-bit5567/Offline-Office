# Exact restricted source-build lock

This additive recipe adjustment replaces build-local-qa.sh from the previous source-worker patch. It does not update the application, publish generated assets or establish identity with the earlier deployed DeckCraft WASM. The native app still refuses unsupported embedded A/V presentations; the preview worker excludes A/V decoders and does not provide playback, editing or new poster generation.

## Build and verify

Use the existing pinned source, locked cache, exact font inputs, fflate archive, esbuild binary, and official toolchain preparation documented in the earlier DeckCraft build recipe. Build on Linux x86_64 with Rust 1.99.1, wasm-bindgen-cli 0.2.129, Binaryen 133, esbuild 0.25.0. No cache changes, source checkouts or target overrides are needed. The output path must not exist.

```sh
bash tools/deckcraft/build-local-qa.sh NEW_OUT
bash tools/deckcraft/verify-local-stage.sh NEW_OUT
```

The existing Cargo target directory override is intentionally no longer used: every build gets a fresh target under its private build root. The recipe removes externally injected Rust flags, uses stable synthetic prefixes for the actual canonical Cargo home, Rust sysroot, private build root and generated target, and fixes the locale/time environment. These are compiler source-path remaps, not file-system aliases or runtime network changes. Root A and B have intentionally different actual directory lengths. The Cargo registry source-cache suffix is the default crates.io canonical sparse cache name; nonstandard source replacements are not supported. The build remains locked and offline. The same pinned official toolchain and exact dependency source cache are needed on another host. Do not waive a failed checksum.

The exact acceptance scripts validate every listed file and compare the regenerated manifest and independently enumerated files, rejecting symlink assets, missing and additional files. The larger application asset lock must change only the prior restricted WASM hash row to the new hash; the other 386 DeckCraft asset hashes are unchanged. No wildcard or hash exemption is permitted.

## Measured reproducibility and scope

Two independent full recipe invocations succeeded, each starting with an empty target directory, physically distinct Cargo caches, physically different Rust sysroots and different absolute build roots. Cargo build time 4m11s/5m39s under different parallelism settings on the same Linux x86_64 host. All 387 staged files (including 379 notices) matched exactly. Compiler output, bindgen output/glue, optimized WASM and worker matched exactly. The WASM contains the stable synthetic cargo source prefix rather than either actual workspace path. Distinct toolchain operating systems, toolchain versions and separate GitHub runner execution have not yet been verified.

| Asset | Bytes | SHA-256 |
| --- | ---: | --- |
| Final optimized raw WASM | 14640164 | e28009615c0fe71bf9f38b2bcc4bda5334d84f1654c264eb96326de56420e8cc |
| Worker JS | 13151 | 0c44db6e5a88be73de6ce0ee5a3259f1dcb610625580111dc26f05e114b42358 |
| Full asset manifest | 54660 | f910eaf30939a6c90eca07484c08dc37c1e9c0e47f2018931ad7e74b572e0075 |
| Notice manifest | 53956 | ee6364e2624c880078d49e6024ba089050cc8df8344c03d53d415ccd2a230b00 |

Intermediate Cargo WASM: 58c60796eaf566247102ef10b96434387337da987fe74041a08a32feb9fc464c; bindgen WASM: 6ff17260adc65ace5016489f32192b9c597e5955acb4ad3fbb79dd6dc840ddd9; bindgen JS glue: deb6ab7666d8c41b8c97380b4eb2944fbe2cfd3988f9bf077b8239b593741439. The previous restricted unremapped WASM was 5f62df36bc331b632e1b9bec0c70c1a8f21954db14d586eb3b838a9fe54c6d56, and remains a different candidate.

Fresh host Chromium appassets replay verified original exact no-op, invalid whitespace refusal, reorder-aware mixed Arabic/English notes edit, single XML span changed, unchanged preview pixels, independent python-pptx reopen, exact undo and reload of saved note. Compared against the previously tested edited package, all 75 uncompressed entry names/order/bytes match. The worker denies arbitrary wasmUrl, full execution/save, unpinned font and incorrect WASM MIME. Zero off-origin requests and page errors were seen. A separate synthetic media fixture confirmed MP4+poster preservation and all 40 parts unchanged except the targeted slide; native A/V presentation import is still unsupported. This is host QA, not device QA, no release authorization.

The existing conservative notice manifest remains exact, including 195 locked registry archives, 354 registry/VCS notice files, 19 Git notice files, 6 adapter notices. JS Brotli decoder is absent from this candidate, Rust-side dependencies remain. Target decoder exclusion remains unchanged; optimized link/patent/legal review remains incomplete. Source-build reproducibility alone is not redistribution clearance.

## Proposed next notice-only update (not yet a reviewed lock)

The next candidate expects 24 pinned Git notice paths (previous exact collection 19) and 392 total DeckCraft asset paths / 384 notice paths. Only five added source notice files: pinned egui font license texts and pinned craft-libs-upstream PDF-writer MIT/Apache texts. Prior WASM/font/adapter bytes remain unchanged. The updated Git notice inventory and exact expected SHA manifests are supplied for independent collector regeneration; no rebuild of the entire DeckCraft source tree is asserted by this source-only delta. Project license and unresolved Temml/native codec attribution remain gates.
