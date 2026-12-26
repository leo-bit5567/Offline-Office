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
