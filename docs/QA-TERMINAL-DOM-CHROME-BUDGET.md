# QA-only terminal DOM chrome budget

Exact baseline 75d5a1cc5f92abf79dd3debf276dc2943184a91d (Run 20).
Run 20 measured short inner desk (LE_90 CSS pixels), aligned page footprint,
target below desk but inside pagebox and visual viewport, midpoint hit OTHER.
The actual component consuming height is not yet known. This patch is a
supplement to a separately reviewed product correction, not a standalone
diagnostic run or a release.

The existing terminal observation, trigger, fixture SHA, source-owned original
failure, worker/deadline guards, strict interaction and acceptance, SAF and
runner remain unchanged. QA_DOM3 (schema 7) adds CSS-pixel size buckets for
header border-box/client/scroll, status border-box, main#editor border-box,
Richdoc wrapper, primary toolbar, Richdoc main and footer; header overflowY
and scrollTop direction only. The primary toolbar selector excludes the two
source-defined overflow popover siblings (three .docxedit-toolbar elements
actually exist). Fixed direct hierarchy/uniqueness is checked. If additional
component identities cannot be established, chrome_status UNAVAILABLE
and NOT_CHECKED fields retain the previous DOM observation. No raw text,
coordinates, images, DOM, arbitrary selector or additional action.
Native WebSettings.getTextZoom() percent/100 and configuration fontScale
are separately categorized relative to 1x; inputs are reread on callback
and any change makes the result STALE. Neither is CSS visual scale. Native
dimensions previously reported are density-normalized native units, DOM
heights are CSS pixels; not interchangeable. Request delay remains
sequential, not evidence of simultaneous AX/DOM.

Host-only exact pinned fixture and 16 baseline assets, local GET route,
Chromium mobile DPR2.625: direct fixed script returned COMPLETE on 221x361
with deliberately 3x chrome font-size stress (desk LE_90, header LE_360,
toolbar/footer LE_90, target BELOW, hit OTHER), and 344x440 normal (desk LE_360,
header LE_90, target INSIDE, hit TARGET); new categories independently
checked against actual DOM heights. Test-only missing footer class produced
chrome UNAVAILABLE and retained old direct observation in both. This is
not proof that Android has inflated fonts, nor does DOM hit prove raster,
glyph or edit success. No Android execution, workflow dispatch, product code
or generated asset change.

24 QA Java sources compiled plus dedicated pure test (225 assertions).
21 marker parser/runner Python tests, 14 runtime, 5 SAF continuation and
10 static tests pass. Parser enforces schema7, finite typed buckets,
header client/scroll rank, coherent optional budget, missing/duplicate/
out-of-order/legacy/raw and scope refusal; no new observation source,
pass route, or UI input.
