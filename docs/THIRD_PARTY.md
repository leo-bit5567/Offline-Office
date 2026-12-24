# Third-party review remains a release blocker

This public tree intentionally does not distribute third-party editor code/assets, compiled JS/WASM/ELF, fonts or vendor binaries. Source references are adapter interfaces only. Original private engineering bundle had notice files bearing the following upstream identifiers; this is a provenance inventory, not a complete license declaration, source audit or license grant.

- Richdoc / Wordcraft, Sheetedit, Fontshelf, Craftbridge and DeckCraft had published MIT or named license notices in the private bundle; exact revisions and complete compiled transitive dependency inventory still require auditing. DOMPurify (license notice), Temml (MIT notice), fflate (MIT notice), charts/formula libraries (Chart.js, chartjs-plugin-datalabels, fast-formula-parser, Chevrotain, others with named notices) were also included. Do not infer every dependency's license from its name.
- DeckCraft Rust/WASM provenance and full transitive inventory are unresolved. Noto Sans Arabic / Inter notices were OFL, but corresponding fonts are withheld.
- PDFium (BSD-style notices plus upstream third-party license files), bblanchon PDFium binary wrapper (MIT notice), HarfBuzz COPYING (permissive notice), DejaVu font and Android NDK notices were present in prior private build. Exact source/toolchain/link dependency provenance and all credits still need to be verified before redistributing binaries.
- AndroidX/Kotlin/coroutines, JUnit and test libraries are referenced as pinned Gradle dependencies, not vendored here. Audit transitive licenses and checksum metadata from clean official repositories before distributing any built app.

Do not remove upstream notices from any future reviewed component. No new project LICENSE is assigned; public browsing of source alone is not an explicit open-source license grant. The owner must determine project license policy separately after third-party review.
