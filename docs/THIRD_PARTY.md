# Third-party review remains a release blocker

This public tree intentionally does not distribute third-party editor code/assets, compiled JS/WASM/ELF, fonts or vendor binaries. Source references are adapter interfaces only. Original private engineering bundle had notice files bearing the following upstream identifiers; this is a provenance inventory, not a complete license declaration, source audit or license grant.

- Richdoc / Wordcraft, Sheetedit, Fontshelf, Craftbridge and DeckCraft had published MIT or named license notices in the private bundle; exact revisions and complete compiled transitive dependency inventory still require auditing. DOMPurify (license notice), Temml (MIT notice), fflate (MIT notice), charts/formula libraries (Chart.js, chartjs-plugin-datalabels, fast-formula-parser, Chevrotain, others with named notices) were also included. Do not infer every dependency's license from its name.
- DeckCraft Rust/WASM provenance and full transitive inventory are unresolved. Noto Sans Arabic / Inter notices were OFL, but corresponding fonts are withheld.
- PDFium (BSD-style notices plus upstream third-party license files), bblanchon PDFium binary wrapper (MIT notice), HarfBuzz COPYING (permissive notice), DejaVu font and Android NDK notices were present in prior private build. Exact source/toolchain/link dependency provenance and all credits still need to be verified before redistributing binaries.
- AndroidX/Kotlin/coroutines, JUnit and test libraries are referenced as pinned Gradle dependencies, not vendored here. Audit transitive licenses and checksum metadata from clean official repositories before distributing any built app.

Do not remove upstream notices from any future reviewed component. No new project LICENSE is assigned; public browsing of source alone is not an explicit open-source license grant. The owner must determine project license policy separately after third-party review.

## Native PDF provenance update

The exact project JNI source, verified PDFium/HarfBuzz/NDK and Debian DejaVu Sans provenance, missing supplemental notices and fail-closed local rebuild recipe are now available in [PDF-NATIVE.md](PDF-NATIVE.md). The historical bridges reproduced byte-for-byte on both ABIs; PDFium uses verified prebuilt archive members and was not independently rebuilt from source. No native binary or font file is published, and final transitive license/security review remains required.

## Web asset provenance update

The reviewed historical [web source recipe](../tools/web-assets/README.md) pins official Richdoc, Sheetedit and Fontshelf revisions and exact npm dependency locks; runtime graph, SBOM, notices and original adapter source are provided. All 65 historical files reproduced byte-for-byte. The WordCraft port origin and embedded glyph/font provenance still require review; historical DOCX sanitizer advisories are documented with a separate nonpromoted candidate. No compiled assets or font binaries are included and no release clearance is claimed.

## DeckCraft provenance update

The [PPTX source audit](../tools/web-assets/deck/README.md) records exact Craftbridge, DeckCraft, craft-libs and craft-fonts pins, Cargo lock and compact notice manifests. The collection script verified 195 locked registry archives, 354 registry/VCS notice files and 19 Git notices; embedded Inter Regular/Bold and external Noto Sans Arabic identities were verified. The conservative resolved graph does not establish final optimized-linked membership or codec/patent clearance, and Brotli JS MIT copyright attribution and worker source bundling remain open. No compiled payload or font binary is published.

## Distinct candidate attribution and dependency review

The [DOCX candidate attribution](../tools/web-assets/candidate/ATTRIBUTION.md) verifies embedded MaterialDings exact npm1.0.2 font bytes, official source/notice and @mdi/js3.4.93 MIT provenance, retained Google Apache text, and explicit upstream WordCraft MIT port attribution. The [new DeckCraft worker](../tools/deckcraft/README.md) removes the JS Brotli decoder and cache, avoiding the unresolved historical JS notice for this candidate only. Restricted wasm target graph excludes craft-video/craft-audio/Symphonia nodes; other media containers/codecs and final linked/legal review remain, and native media imports stay refused. Complete release license/security and device validation are not implied by source and host evidence.
