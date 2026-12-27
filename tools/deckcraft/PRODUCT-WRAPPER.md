# Offline visual PPTX product wrapper
This is an additive source change to the existing local source-built DeckCraft worker.
The prior historical wrappers, worker, WASM binary identities, fonts, notices and
codec restrictions are unchanged. The four separately pinned source overlay files
replace the old app/index/style and add deck-edit.js; notes.js remains the historical
exact source. The resultant private stage has 388 exact files. A source-only
checkpoint is not publication approval or an Android runtime claim.

The editor retains ordinary run/table/notes editing and visual rendering. It also
supports explicit bold/italic/single underline/font size on ordinary slide/table
runs; move/resize on eligible ungrouped non-placeholder text shapes and pictures;
insert text boxes, rectangles, ellipses and editable 1–8 × 1–8 tables; change simple
explicit shape fill and remove unlinked shapes without comments/unknown relationships.
Insert a locally selected PNG/JPEG as a normalized RGBA PNG (up to 1024 pixels per side and 1 MiB encoded, no image metadata) with explicit new media, content type and image relationship. Existing image bytes remain untouched. Also supports new blank slides inheriting a local layout, slide reordering, and removal of slides
with only a slide-layout relationship and no incoming links. Undo and separate
copy export are retained. The new native DeckProductPolicy independently verifies
the exact ZIP part differences and bounded XML structures; unrelated parts must be
byte-identical. New slides/textboxes use explicit fixed DrawingML templates, not a
full deck re-export. Custom shows/sections/extensions, linked slide removal,
fields/hyperlinks/complex shapes/charts, audio/video and oversized documents are
conservatively refused or preserved, not broadly editable. No new dependencies
or network access; 2 MiB and 24 MiB expanded bounds remain.

The actual web editor was exercised with the pinned worker and WASM under host
Chromium: Arabic editing, formatting, move/resize, insertion, add/reorder/undo/remove
and native Save Copy channel; a starter deck also opened, edited, and gained a slide.
A second actual visual journey moved/re-sized an existing picture preserving its
original image bytes, added rectangle/ellipse, changed rectangle fill, removed an
ellipse and an existing simple text shape, inserted a 3×2 table and edited an Arabic
cell. An actual local PNG insertion/move on the rich source and JPEG insertion into a new slide, plus undo, also passed. All ten exported archives reopened independently and passed DeckExportPolicy; the native validator independently decodes each inserted PNG and verifies its new relationship and picture shape.
Twenty-four scoped native JUnit deck/notes tests passed, including XML header preservation. This does not establish
Android viewport, touch, performance, process-death draft recovery, or complete
PowerPoint feature fidelity. Existing-image replacement, arbitrary shapes, table
structural editing of existing tables, background/theme/master editing and complex
slide removal are still not implemented. Unapplied control edits are marked dirty and snapshot
refuses them to prevent silently parking a clean-looking editor.

Android image selection depends on the independently integrated single local SAF image picker; this host browser evidence uses the standard file chooser and does not establish Android picker transport.
