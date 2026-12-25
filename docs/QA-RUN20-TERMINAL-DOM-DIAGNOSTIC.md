# QA Run 20 candidate: bounded terminal DOM observation

This is QA-only source preparation based on Run 19 commit
`aceb6182c86114b46b7710b4c80c6a357389dd92`, not an Android result or release.
Run 19 reported 117/117 JVM tests, six of six SAF tests, and two of three
DOCX tests. The visible original edit/save/reopen case failed with
DOCUMENT_VISIBLE/NODE_TIMEOUT. The first strict marker row was
ORIGINAL/NO_TEXT, path NONE, SHAPE_REJECTED/NO_COLOR, HIGH/LARGE;
the second was NO_TEXT/TARGET_OFFSCREEN with color not checked. Both
navigation fields were NOT_CHECKED. Since the old DOM trigger required
a first REQUESTED reveal and a subsequent offscreen failure, neither
the reveal viewport report nor direct DOM report ran. This is diagnostic
coverage, not a finding of a layout, raster, or AX defect.

The existing reveal path stays intact. A second terminal path is
allowlisted only after the natural two strict ORIGINAL attempts:
first NO_TEXT/NONE, pixels NOT_CHECKED, SHAPE_REJECTED/NO_COLOR with
finite measured scale and viewport; second either the same safe shape
or NO_TEXT/TARGET_OFFSCREEN with no color scan. Both navigation code
and target must be NOT_CHECKED. Java also refuses contradictory NONE
targets, existing unsafe worker states, incorrect fixture, and failed
terminal AX probe. The supplied synthetic SHA remains checked by the
observer before scheduling. No extra scan, input, scroll, retry, edit,
fallback, save, reopen, or acceptance is authorized. The original
NODE_TIMEOUT remains mandatory regardless of diagnostic outcome.

QA_DOM2 includes finite trigger POST_REVEAL or NO_REVEAL_TERMINAL and
request_delay LE_250, LE_1000, LE_3000, GT_3000 milliseconds. This is
elapsed monotonic time from the final strict observation to entering
the sequential diagnostic request, not the DOM sampling instant or
proof of simultaneous AX/DOM state. The same fixed read-only script,
native target guards, bounds, stale identity checks, timeout, and enum
decoder are retained. The parser schema increments to 6 and rejects
wrong route, missing/duplicate/extra/out-of-order fields, unsafe/
irrelevant rows, unknown enums, duplicate report JSON keys and
DOM-or-viewport observations outside exact DOCUMENT_VISIBLE/NODE_TIMEOUT
in both capture and report entry points.

Validation: 24 full QA Java sources compiled, plus a dedicated pure
Java test of the new predicate and timing buckets (214 assertions).
20 marker parser/runner tests, 14 runtime parser tests, five SAF
continuation tests, and ten static tests passed locally. The actual
runner shell function was tested with synthetic fake-ADB inputs:
valid no-reveal terminal diagnostic retained exit 1/count 2; wrong
NODE_GEOMETRY scope rejected the diagnostic without changing failure.
Report CLI rejected similarly mismatched summary and duplicate JSON.
No app, fixture, generated assets, workflow, runtime runner, acceptance
criteria or six SAF fault tests changed. Android execution is pending.

Interpret the direct observation cautiously: page footprint and block
range relations describe DOM layout, not glyph/raster evidence.
A DOM hit is not rendered pixel proof. Because this snapshot follows
strict scans, apparent disagreement may be timing. No diagnostic
output can be used as evidence of actual edit/save/reopen success.
