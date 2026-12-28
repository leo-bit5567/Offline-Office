# Preservation-first embedded chart data: host proof only

Current actual app: product-wrapper app.js lists shapes/table text and notes,
deck-edit.js offers text/shape/table and package operations; charts are
preserved read-only. DeckExportPolicy independently refuses any changed
chart or embedding ZIP entry. The present proof deliberately does not alter
that validator, add an app control, modify the staged assets or relax hashes.

`python3 tools/deckcraft/chart-profile-proof.py` generates a fresh synthetic
PPTX and actually changes one numeric sample, saves locally and reopens the
PPTX through python-pptx and its embedded workbook through openpyxl. It checks
exact byte preservation of every unrelated outer/nested ZIP entry, lexical
preservation even within chart and worksheet XML, matching cache/workbook
values, exact no-op source bytes, plus 7 refusal controls. It requires existing
reviewed python-pptx/openpyxl versions; no new dependencies or checked-in
fixtures. The proof is standalone code, not the DeckCraft worker or Android.

Deliberately limited profile:
- exactly one ordinary clustered-column chart and one local XLSX embedding
  at the generated conventional paths, uniquely referenced from one slide;
- one series, one Sheet1, fixed B1 label, A2:A4 string categories, B2:B4
  General-format ordinary integer values; exact cached values must match the
  workbook, and all three formula references are fixed;
- numeric edit is one index and signed integer within [-999999,999999];
  no formulas, protection, external relationships, additional chart/embedding,
  extended/pivot/complex chart nodes, alternate part layout; strict member
  inventory, compressed/expanded byte and entry limits;
- updates matching chart numCache value and the exact existing workbook cell,
  atomically in memory and only returns the resulting package after re-inspect;
  no expanded package rewrite beyond the two necessary outer entries / one
  nested worksheet. ZIP envelope compressed bytes may differ.
- not a production security validator; independent native implementation
  must validate its own parsed selected source/after parts, exact diffs,
  complete cross-relationship graph, unsupported elements/refusals, no
  additional changes attributable to charts, and nested ZIP bounds.
  UI must use regular revision, dirty, rollback, undo, snapshot, native Save
  Copy gates and actual local worker rendered load/save/reopen; staged
  wrapper assets must be regenerated and hash-pinned without hiding changes.

A second host check used the recovered existing deterministic
deck-rich-original.pptx (not a newly bundled fixture) and changed B4 from
3 to -37. Both independent readers agreed, and exact changed part sets
remained the same. No actual browser/WebView rendering verified. This proof
is not grounds to claim chart editing in the Android build.
