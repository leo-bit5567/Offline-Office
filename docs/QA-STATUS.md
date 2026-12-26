# Offline Office — verified engineering status (26 December 2026)

**Source-only engineering status, not a release.** This report distinguishes real synthetic Android emulator checks from host-only or source-only evidence. The main branch is a historical public source snapshot and workflow registration; reviewed runtime candidates are pinned below. No APK or user documents are published. No new project license is granted by this report.

## Verified Android milestones

- Native v6, [exact source revision c39bc7c](https://github.com/leo-bit5567/Offline-Office/tree/c39bc7c2bb8b75f15fbdafbcf6d8f0247e72a296): **7/7 synthetic Android runtime cases passed**, with 125/125 named JVM tests in each cohort.
  - [FORMAT](https://github.com/leo-bit5567/Offline-Office/actions/runs/51926522254): EPUB3 text edit, Save Copy and reopen; EPUB2/DRM refusal; scoped PDF edit, Save Copy and read-only reopen; rotated PDF read-only; invalid PDF refusal. Independent host package verification passed.
  - [NOTEBOOK](https://github.com/leo-bit5567/Offline-Office/actions/runs/51926503919): ink/pages/reopen/export and import/edit/new copy both passed; independent in-device ONB verification passed.
  - Both used hardware-accelerated synthetic Android, verified display/postboot and offline radio settings. These checks are not physical-device or comprehensive feature validation.
- Integrated [Run 31](https://github.com/leo-bit5567/Offline-Office/actions/runs/51928897207), [exact source 04e5f318](https://github.com/leo-bit5567/Offline-Office/tree/04e5f3182fec82bb3f5b17b72f419e4753e6f192): 120/120 JVM, 6/6 SAF, 2/3 DOCX. Android file resolution and identity passed; original pointer-based DOCX edit/save/reopen did not. The strict refusal was a far outside-line, nonmatching-tint pixel beyond the bottom AX edge; source ownership is not established. No independent DOCX output from this run.
- [First dedicated XLSX Android run](https://github.com/leo-bit5567/Offline-Office/actions/runs/51931832322), [exact source 9f0a8eb](https://github.com/leo-bit5567/Offline-Office/tree/9f0a8eb9eba4e54b297b8d52b2683d720eed7abb): 125/125 JVM and hardware/display/offline checks passed. The actual XLSX case stopped at editor readiness (0/1), before cell editing or Save Copy. A finer diagnostic is being reviewed; no device editing or package result is claimed.
- [Integrated Run 32](https://github.com/leo-bit5567/Offline-Office/actions/runs/51933746892), [exact source a962cc8](https://github.com/leo-bit5567/Offline-Office/tree/a962cc8957c97dc915bc2198874c7634bffbcbd2): 125/125 JVM, 6/6 SAF, 2/3 original DOCX tests. The separate Find/Replace semantic case did not run because isolated synthetic reinstall/preparation refused. The responsive DOCX layout correction and previously Android-verified EPUB save fix are integrated in this source. Neither the original pointer round-trip nor supplemental Android round-trip is verified by this run.

The original mandatory DOCX pointer test remains required; a supplemental semantic result cannot compensate for an original failure.

## Host-only evidence

- **XLSX:** exact locked editor bundle; real B2 edit to 10, recalculated D2=30 and G1=657, mixed Arabic text edit, correlated snapshot/save and actual reopen. Exact 14 ZIP members preserved; only the edited worksheet changed. Independent verification checked all 21 formula caches, chart, styles, worksheets and original bytes. Production host recovery rejected a stale capture and mismatched readback, then restored the latest exact workbook through a cold index reopen. This is not an Android SAF pass.
- **DOCX responsive panel:** exact source-only CSS correction and rebuilt candidate assets independently verified across seven narrow/short/stress host scenarios, actual single Find/Replace/edit/save/reopen and independent DOCX package checks. Closed-panel rendering and marker geometry unchanged. This is not Android or whole-suite success.
- **PDF image geometry:** bounded private host proof of moving/resizing an existing opaque RGB image and replaying a cumulative geometry plan from the immutable original, with independent raster/geometry/image-stream checks and 27 refusal controls. Output re-editing remains unsupported under the current guard. Android decoder budgets, integration, UI and durable recovery are outstanding.

## Remaining product scope and release gates

- DOCX direct Android editing and advanced compatibility; XLSX actual Android editing, provider faults and cold recovery; PPTX and ODF Android editing and format fidelity.
- PDF: supported bounded text editing is not arbitrary page layout/image editing or reproducible repeated full editing. EPUB: supported EPUB3 text/resource authoring is not a fully styled visual authoring suite. Notebook: supported ink/library operations are not validated physical stylus, complete handwriting tools or PDF export.
- Device performance, accessibility and UI polish across actual Android phones/tablets; offline behavior beyond bounded radio-setting evidence; final linked dependency/license inventory, notices and an explicit project open-source license decision before a distributable release.

Do not interpret a build, host test, synthetic diagnostic or supplemental pass as a finished installable product.
