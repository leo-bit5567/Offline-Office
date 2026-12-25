# QA-only root/flex budget supplement

Exact baseline 2042b4ebf7b13651c7a7f074721401024c9e423c (Run 21).
Run 21 DOM3 reported header/status/toolbar/footer LE_90, host main,
wrapper and Richdoc main ZERO, desk LE_90 and aligned page footprint.
The outer viewport remained nonzero. After reveal, marker midpoint hit
OTHER; direct evidence does not establish which height chain collapsed.

QA_DOM4/schema 8 adds finite CSS-pixel html/body border-box, client and
resolved computed height categories, body display class, and computed
flex-basis/grow classes for the existing exact host/wrap/Richdoc-main
identity chain. Basis distinguishes zero/positive px or percent,
auto, content, other and invalid. Grow is zero/positive/invalid. Resolved
computed height is not authored CSS, and a documentElement clientHeight
can denote viewport rather than html box height, so no rank relation
between these is imposed. No arbitrary selectors, raw style strings,
coordinates, images, DOM text, mutations or new action. Root budget and
chrome budget have independently coherent optional statuses; missing
component selectors retain previous DOM evidence. Prior terminal
trigger, timing, worker/identity guards, instrumentation and strict
acceptance/SAF boundary are untouched. This is supplementary to an
independently reviewed product correction, not a standalone run.

Pinned exact Run21 16 assets and original colored synthetic DOCX, local
GET routing only and Chromium 344x440 DPR2.625: direct fixed diagnostic
COMPLETE and independently measured bins verified in four cases:
- Controlled root-zero CSS: html box/computed ZERO while html client
  LE_540; body box/client/computed ZERO; host/wrap/rich_main ZERO,
  zero-percent basis and positive grow; desk LE_90, target BELOW, OTHER.
- Controlled flex-zero CSS: html and body all LE_540; host/wrap/rich_main
  ZERO; host zero-px basis/zero grow; remaining flex basis zero-percent
  and positive grow; desk LE_90, target BELOW, OTHER.
- Normal: html/body LE_540, host/wrap LE_540, rich_main/desk LE_360,
  target INSIDE, TARGET.
- Controlled html-zero/body viewport anchored: html box/computed ZERO,
  html client LE_540, body/host/wrap LE_540, rich_main/desk LE_360,
  target INSIDE, TARGET.
Test-only removal of exact footer class preserved independent root
budget COMPLETE and chrome UNAVAILABLE across all four host cases.
The two forced paths reproduce the collapsed-height categories, not
proof that Android follows either; DOM target hit is not raster/glyph
proof or editing acceptance. No Android execution, new workflow,
production code or generated asset edits.

24 Java QA sources compiled plus dedicated pure test (225 assertions).
22 marker parser/runner tests, 14 runtime, 5 SAF and 10 static pass.
Strict schema8 rejects unknown classes, missing fields, inconsistent
independent optionals and stale schema; existing scope and order checks
and fake runner failure outcome remain unchanged.
