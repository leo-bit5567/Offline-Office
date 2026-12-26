# QA-only exact DOM character proof (Run 24 candidate)

Exact Run 23 baseline e2af22ffe86bd650ca76fa46201b482eee480e44.
The measured-height product is unchanged: both real Android marker attempts
returned NO_CHARACTER_DATA/ALL_VISIBLE and SHAPE_REJECTED/MULTIPLE_ROWS,
after the measured-height candidate improved AX visibility and color observations; the Android root was not directly remeasured. The existing pixel and color
rules are not relaxed, and this is not a diagnostic-only bypass. An alternate
source-owned character-range proof is needed when Chromium does not expose
the AX extra character rectangles for an otherwise unique fully visible leaf.

The route is considered only after two safe NO_CHARACTER_DATA/ALL_VISIBLE
attempts with exact unique visible AX paragraph leaf and ancestor aggregate
counts, noncontradictory geometry, same root/web/leaf identity and bounds,
unblocked exact scroll clip, original fixture SHA, no reveal or unsafe
worker result, and either the finite shape/multiple-row color refusal or
the non-original phase's absent color baseline. The strict DOM proof
supports only the fixed original token and exact inserted token in the
original paragraph (removing the unique insertion must restore it).
Existing AX/navigation logic is not broadened. No candidate color row
coordinates or aggregate center are used. Rejected proof terminates the
existing visibility gate NODE_TIMEOUT; no fallback, action, retry or
extra diagnostic after a potentially unsafe refusal.

The fixed read-only source literal uses the exact unique DOCX editor and
paragraph identity, bounded document/body/paragraph and text-node search,
unique token in document and body (including hidden duplicates), separate
Range for each token character, all single-rect glyphs inside paragraph,
actual scroll/overflow client clips and visual viewport, conservative
style/transform/clip refusals and elementFromPoint on each midpoint.
No DOM/window selection mutation, arbitrary script, scroll, input, network,
storage, screenshot or raw text/geometry logging. The Android worker
requires one resumed exact activity/local editor WebView, exact native
and AX viewport equality, fully visible native view, matrix/alpha and
zero native scroll guards, calibrated 944x1890 @420 profile,
WebSettings text zoom 100/config fontScale 1, CSS dpr 2.625,
visual viewport scale ONE/offset zero, compatible viewport sizes and
physical dimensions. Private finite JSON numeric arrays become mapped
physical glyph rectangles intersected with both AX and DOM clip/node.
Existing QaExactMarkerGeometry.range and QaMarkerPixelEvidence.check
remain unchanged. The new route uses two actual in-memory screenshot
corroborations, active-root and unoccluded-window checks around each
screenshot, exact unchanged per-character geometry and native target
across repeated fresh AX and DOM scans, bounded worker/handler/deadline,
an additional final fresh AX traversal, verified restoration of prior
accessibility flags, post-restore same-root and active-window checks
before and after another exact native/DOM resample, and no point if any
check is refused or stale. A read-only late worker cannot publish an
accepted point. After the enum-only proof log, the outer deadline is
checked again before returning the pointer; a late log cannot authorize
a late coordinate. No raw image or geometry is exported.

The actual tap, keyboard input, all three visible proof stages, actual
SAF Save Copy and source/URI/grant/reopen checks, independently verified
exact changed package/paragraph and original hash remain unchanged.
QA_MARKER4/schema 10 adds finite dom_proof NOT_CHECKED/CORROBORATED/
REFUSED to the strict trace. Parser requires two matching safe
missing-character rows for a proof, rejects inconsistent/continued after
refused stages, preserves existing viewport/DOM diagnostic scopes; fake
runner tests prove even an asserted CORROBORATED proof cannot turn JUnit
failure into success.

Exact pinned host evidence: Run 23 measured-height/Fit 16 DOCX assets and
original colored synthetic source verified, actual local GET only,
Chromium mobile DPR2.625. At 320,344,352,359,360 x440 CSS px, all 15
original/actual keyboard edit/reopen exact Java mapping and existing
pixel checker passes, using private in-memory screenshot bytes.
Actual synthetic keyboard input, independent package check preserves
17 other parts/16 other paragraphs and exact saved bytes reopen.
Hidden duplicate inside/outside doc, deliberately forced true multiline
token, clipped desk, actual pinch scale 1.5, blank raster and pure
invalid scale/clip/stale/duplicate glyph cases all refused.
No actual Android AX/native geometry, raster or edit claim yet.

Separate guarded Read90 product candidate is not included. Actual
default Read90 at all five same widths verified strict original/edit
token and independent save/package bytes, but reopened inserted token
was not fully visible and strict proof refused at all five. No hidden
zoom, scroll, forced Fit or reopened pass. A separate legitimate user
zoom/scroll UX milestone could test that after baseline QA passes.

25 QA Java sources compiled, 17 pure exact mapping/staleness assertions
and 225 existing DOM diagnostic predicate assertions. 24 marker
parser/runner, 14 runtime, 5 SAF continuation and 10 static tests pass.
No production, asset, actual edit sequence, workflow or public writes.

## Follow-up after Run 24

[Run 24](https://github.com/leo-bit5567/Offline-Office/actions/runs/51810986206)
passed 117 JVM tests, 6 SAF tests and 2/3 DOCX tests. Both original
marker attempts reported NO_CHARACTER_DATA / ALL_VISIBLE and the second
exact DOM proof REFUSED. No edit, save/reopen or independent output
package proof was reached. The exact refusing subguard was not recorded.

The follow-up is QA-only: QA_MARKER5 and diagnostic schema 11 add a
finite first-refusal reason for existing AX, native view, DOM, mapping,
raster, stability, window and restoration gates. Every acceptance
predicate remains unchanged; diagnostic reasons cannot authorize input.
No document text, raw bounds or pixels are emitted. Native root/global
versus screen-frame equality and the restored interactive-window flag
are source-backed hypotheses, not confirmed runtime causes.

Host validation: 25 QA Java files compile, 225 DOM diagnostic assertions,
30 exact range/script/raster assertions and 53 Python controls pass.
Eleven synthetic Chromium equivalence cases compare the old and new
script results (accepted arrays identical; negative predicates refuse).
Independent review reproduced all 25 Java compilations, 460 pure host
assertions and 53 Python controls; the 69 diagnostic enums match. Another
Android run is required before a device success claim. No production or
workflow changes.

## Follow-up after Run 25: dependency source routing

[Run 25](https://github.com/leo-bit5567/Offline-Office/actions/runs/51908018970)
stopped at Gradle app build dependency verification: a Kotlin Android
plugin-marker POM (2.2.21) checksum mismatch against the current pin.
No JVM, Android, DOCX or SAF tests ran; cleanup and summary completed.
The exact rejected checksum and originating repository were not in the
sanitized terminal summary. No runtime cause is established.

Independent direct official HTTPS byte checks found two valid but
byte-distinct marker variants. Maven Central's Android marker is 1392
bytes and matches pin `8b4103cc1412eb838a33c36b0e5c6e63bd0cace4c30ab9658f3861e41fc08389`;
Plugin Portal's 681-byte variant is SHA256
`45c2d0d6f1f62b1f724900693d48a68f58be3d73602e29f9167489d2332a5fb6`.
Compose Central's 1434-byte POM matches pin
`d1fc0de09442650d83317f02c8435a31267515a5720d65a9fa1c6f83ae78a006`;
Plugin Portal's 705-byte POM is SHA256
`21b88463dbdb8ef26dbbbc57853fadad5d4f002269c30506493f7c9ab0573ac9`.
Both variants of each marker name the same implementation dependency.
The original pin is retained. The two exact markers are now excluded
from Plugin Portal only; the existing Central and Google configuration,
other Portal modules, implementation resolution and strict dependency
verification are unchanged. A new diagnostic recognizes the exact known
alternate byte hash only when all existing coordinate and pin checks
match. This does not accept a second checksum or establish provenance.

The exact pinned Gradle 8.13 evaluated the new settings, but its remote
fetch was blocked by the local Java HTTPS proxy. Seven isolated loopback
Gradle controls used exact independently downloaded marker POM fixtures:
Central available/absent for each marker, former unfiltered baseline
with Central absent for each, and an unrelated AGP marker. Central-POM
retrieval and no Portal fallback for excluded modules were observed;
prior unfiltered routing fetched the alternate variants, refused by the
original strict checksum. Unrelated Portal routing remained available.
All seven builds deliberately failed closed without serving implementation
artifacts. Independent review reproduced the source checks, 17 classifier
and 10 static tests (plus 20 adversarial cases), and all seven observed
build-gate checks. This verifies narrow repository routing, not remote
plugin resolution or the Android product. Runtime QA remains necessary.

## Follow-up after Run 26: exact inline geometry witness

[Run 26](https://github.com/leo-bit5567/Offline-Office/actions/runs/51910861932)
completed the build and Android boot and passed 117 JVM, 6 SAF and 2/3
DOCX cases. The original marker's second proof refused specifically with
DOM_GLYPH_CLIPPED. The guard conflates invalid glyph ranges, true clipping,
and containment in the paragraph border box. No Android edit/save/reopen
or output package was verified; the actual subguard is still unknown.

Exact pinned 16 DOCX assets and synthetic fixture were rebuilt on host.
With official Android 15 Noto Serif fallback, all 15 Fit observations
reproduced logical character-range overhang at the visible, non-clipping
paragraph border box. This is host geometry/paint evidence, not a device
measurement. The paragraph border box is not necessarily a clipping
surface. A separately reviewed exact proof uses an independently measured
whole-paragraph text Range and exact per-text-node Range union, with no
geometric tolerance or inflated rectangle. Only a unique, uniform single
line with exact source text, source color, visible non-clipping styles,
actual fully contained viewport/ancestor clip and native AX leaf qualifies.
Every full glyph bounds, same source range, hit, active-window clearance
across the full inline extent, repeated exact samples, unchanged raster
contrast, mode restoration and existing deadlines are mandatory. Paint
containment, clipping/rounded surfaces, masks and other uncertain style
conditions refuse. Both original raster observations additionally check
source-compatible marker color in every glyph; all full marker-like pixel
squares must fit the true clip and AX bounds, and the integer sample centers
must fit the independently measured non-clipping inline extent. This is a
precise sampling convention for identity, not a tolerance at a real clip.
The original standard proof path is unchanged. QA_MARKER6/schema12 records
INLINE_CORROBORATED distinctly. It cannot turn a JUnit failure into a pass;
actual editing, original preservation, save/reopen and independent package
verification remain mandatory.

Independent exact source review: 25 QA Java files compiled, 499 host
assertions, 53 Python controls, 18 real Chromium controls passed. Integrated
host renders with exact candidate code and a simulated wide AX leaf
corroborated 9/15 (344/359/360 CSS widths, original/edit/reopen); all three
phases at 320 refused AX and 352 refused outside-ink. Five narrower simulated
leaf cases refused. Actual host blank, tinted, outside-ink, clipped, duplicate,
occluded, multi-line and paint-contained cases refused. Five actual host
saved packages pass independent exact package/paragraph/color checks; at
359/360 additional actual mapped-integer-pointer click, typing, safe export
and reopen passed six proof stages and both independent package checks.
No claims about actual Android AX leaf, raster, window, edit or save until
runtime tests. Production code, assets, workflow and dependency pins remain
unchanged.

## Follow-up after Run 28: exact native mapping refusal

[Run 28](https://github.com/leo-bit5567/Offline-Office/actions/runs/51919119209)
passed 120 JVM tests, the offline emulator verification, all 6 SAF cases
and 2/3 DOCX cases. The original marker's inline proof reached native
mapping and refused with DOM_INLINE_MAPPING. No DOCX edit/save/reopen or
independent output package was reached. The broad reason does not identify
which mapping predicate failed.

Official Chromium source distinguishes accessibility object bounds from
actual paint clipping. The exact provider and device geometry have not been
measured. On the pinned host assets, font and fixture, modeled paragraph
or text AX rects at calibrated-like 359/360 widths already passed the
existing mapping and raster proof; a 320-width semantic model still
refused actual outside-ink. There is no objective calibrated-profile
reproduction justifying a new acceptance path. All original thresholds,
JS, native/AX/window/raster/restoration and interaction gates are retained.

The QA diagnostic now forwards the existing nested mapping reason sink
and distinguishes source shape, independent line/node/glyph and exact
token correspondence, calibrated viewport/physical scale, actual clip,
AX extent, marker aggregate, tap and other bound failures. Finite first
edge and near/far categories, including reference source-modeled semantic
AX matching, are diagnostic only; they do not export coordinates or
change acceptance. Independent review verified all 176 enum values and
84 additions, all 25 Java QA files, 548 pure assertions, 53 Python
controls and 504 forged-success/nonterminal cases rejected. 3,600
independently generated mapping cases preserved every disposition and
accepted float-bit geometry; primary 2,400-case equivalence also matched.
Android must reveal the exact failed predicate before any further proof
change. No app layout, production, workflow, input or safety gate change.
