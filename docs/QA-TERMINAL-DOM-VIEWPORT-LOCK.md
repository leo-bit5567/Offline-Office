# QA-only measured viewport lock supplement

Exact baseline 28405fe038102764ade303caf72676016b330aaa (Run 22).
Run 22 showed html border-box and computed height ZERO despite a
nonzero html client height, body border-box/client/computed height ZERO
with FLEX display, and host/wrap/Richdoc-main ZERO despite positive grow
and ZERO_PX basis. This supplement complements the proposed measured
native viewport height correction, not a standalone diagnostic run.

QA_DOM5/schema 9 adds five finite fields within the existing optional
root report: presence of the exact native class on html/body; positive
CSS-pixel integer buckets for the fixed --docx-native-layout-height
inline html and computed html/body properties; and exact current-sample
match of the inline value against html.clientHeight and innerHeight
(BOTH, CLIENT_ONLY, INNER_ONLY, DIFFERENT or NOT_APPLICABLE). Absent
and invalid property values are separate; an exact whole positive px
string is required, never returned as text. Matching now is not proof
of which measurement was selected earlier. A valid retained property
can differ during a transient zero or pending resize, or simply differ
within the same bucket. Resolved actual html/body computed and box
height categories remain available and separate. No CSS rule scan,
raw style values, coordinates, images, arbitrary selectors, data
collection or mutation. Existing terminal trigger, strict scope,
worker/deadline guards, failed acceptance, input and SAF unchanged.

Exact Run22 asset pins and original colored synthetic DOCX, local GET
routing only, Chromium mobile DPR2.625: old baseline 344x440 reported
both native classes but property ABSENT and NOT_APPLICABLE. Measured
candidate asset receipt SHA256
5c0b25f8da58f42f2d5d0cb161abab9eed3325b74e0dd43e560801331d207aa4,
16 verified assets, at 344x440 reported inline/computed property LE_540,
current match BOTH, root/body LE_540 and target hit TARGET. Actual
resize to 344x320 gave equivalent LE_360 and BOTH, target hit TARGET.
Test-only deliberately substituted 280px in same bucket gives
DIFFERENT, zero/fractional gives INVALID and NOT_APPLICABLE, missing
property gives ABSENT and NOT_APPLICABLE with CSS fallback. Such host
controls are not Android runtime proof or a visible edit gate.

24 QA Java full compilation, 225 pure Java assertions, 23 marker
parser/runner, 14 runtime, 5 SAF continuation and 10 static tests pass.
Schema checks finite fields, absent/invalid vs match coherence,
matching buckets necessary but not sufficient for exact match, old
schema/unknown values/missing or duplicate fields rejected; existing
failure outcome and all strict no-reveal/post-reveal boundaries retained.
No product, generated asset, public workflow or dispatch changes.
