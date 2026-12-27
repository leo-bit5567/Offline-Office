# Android Office source checkpoint — 2026-12-27

Source-only development checkpoint, not a release or a complete reproducible repository. The public main branch is unchanged. The application still fails closed if reviewed build inputs are absent.

The integrated offline viewer is based on Omnitext 2.15 (937ce42cc5994513e323ab4bc22e42ffa465351d), Craftbridge (4b2e8986e296907ca6319e8db4892b1b2194de3b), Fontshelf (d7f88d40923438b978dae0bb37d8b9201654b896), and PdfCraft (b6b28cf021ec740acba11814c4b6a66a6d9f6ce6). Upstream engine patch, selected project-authored host integration, wrapper and source build pins, staged runtime hashes and MIT/Apache notices are included. Broader copied/adapted upstream source files remain outside this public checkpoint until their exact provenance and applicable notices have been reviewed. No compiled editor payloads, native libraries, fonts, APKs, owner documents, signing keys, raw logs, or private build references are included. No new project license or binary redistribution clearance is asserted.

The exact integrated candidate passed the strict Gradle minified x86_64 build and 244/244 JVM tests, with 602 staged input hashes and 617 pinned Maven artifacts verified. This is evidence for the integrated internal candidate, not evidence that the incomplete public source-only checkpoint builds independently. Android runtime correctness is not established.

## Upstream source provenance and withheld assets

The source pins and their original license/notice files have been independently checked against their public Git objects. The three MIT license files and PdfCraft's MIT, Apache-2.0, and NOTICE files in this checkpoint match the upstream Git blobs exactly:

- [Omnitext 2.15](https://github.com/hikashop-nicolas/omnitext/tree/937ce42cc5994513e323ab4bc22e42ffa465351d) (MIT)
- [Craftbridge](https://github.com/hikashop-nicolas/craftbridge/tree/4b2e8986e296907ca6319e8db4892b1b2194de3b) (MIT)
- [Fontshelf](https://github.com/hikashop-nicolas/fontshelf/tree/d7f88d40923438b978dae0bb37d8b9201654b896) (MIT)
- [PdfCraft](https://github.com/Combiler01/pdfcraft/tree/b6b28cf021ec740acba11814c4b6a66a6d9f6ce6) (MIT OR Apache-2.0)

The upstream NOTICE and attribution inventory describe the upstream project, not a claim that its original bundled assets are distributed here. This source-only checkpoint does not include the referenced Lucide icons, typefaces, edit-session vendor tree, ArtCraft brand assets, or the six runtime font files. Their respective license and trademark requirements must be satisfied if redistributing the corresponding material. The full DeckCraft transitive notice collection and native PDFium/FreeType-related notice closure remain required for binary redistribution; the historical embedded WordCraft-port and MaterialDings provenance gaps are still open. The selected host wrapper depends on upstream CSS, editor modules, localization, and vendor code deliberately excluded from this public checkpoint. No project-wide reuse license or binary/release clearance is implied.

## Source reconstruction (verified)

Instead of committing copied upstream trees, the source checkpoint includes a 106-file reconstruction manifest, the 25-file adaptation patch, and an offline reconstruction helper. The original 81 unmodified files (including the upstream stylesheet) and the 25 modified files are reconstructed from the exact three public MIT-licensed checkouts. The helper verifies upstream pins and original file hashes, applies the patch in a new output directory, then checks every reconstructed postimage SHA-256. Independent local reconstruction matched 106/106 source files. This does not include engine binaries, fonts, build caches, owner-private QA documentation or other compiled inputs, and does not establish Android runtime correctness.

With the exact three repositories already checked out, run `python3 tools/pdfcraft-product/reconstruct-upstream-source.py --omnitext /path/to/omnitext --craftbridge /path/to/craftbridge --fontshelf /path/to/fontshelf --out /path/to/new-source-directory`. The helper never fetches, builds, or overwrites an existing directory. Copy the verified source postimages into the matching product tree only after review. The original MIT notice texts are retained alongside these source-only adaptation materials.

## Synthetic Android acceptance source

This checkpoint also preserves QA-only source for actual stock Files normal/unknown-size pipe document opening, fully delivered malformed ZIP refusal, deliberately signalled partial provider failure, and PDF painted fit-width/page-77/zoom witnesses. The QA-only instrumentation harness assembled strictly with 383/383 pinned artifacts. The host screenshot and result-parser controls passed 108/108 and 11/11 respectively. No Android instrumentation has been executed; a compiled harness and synthetic host controls do not establish application runtime correctness. No workflow, APK, fixture binary, private run plan or signing key is published by this checkpoint.

## Pinned upstream notice supplement

The PdfCraft upstream pin declares 26 source-license documents in LICENSES.toml. All 26 were fetched from that exact public Git revision and matched their SHA-256 values. The supplement also preserves the craft-image-codecs NOTICE, original LICENSES.toml and scope statement. A minified local x86_64 notice-only rebuild succeeded: 631/631 staged hashes and 609/609 packaged inputs matched, all previously existing APK payload entries were unchanged, and only the 29 new readable notice documents were added. No application code changed. These source notice files are included here; this is not a linked WASM dependency audit or binary redistribution clearance, and Android runtime acceptance remains unverified.
