# Chart data and Save Copy lifecycle integration

Source review includes the full-app diagnostic and PDF detail improvements.
The complete private staged source compiled, minified and assembled strict
unsigned validation APKs for x86_64 and ARM64. 270/270 JVM tests across 52
suites passed. All 631 inputs and 609 staged packaged entries matched their
reviewed hashes; the 703 non-native ZIP payload entries matched byte-for-byte
across ABIs. There are no network permissions. This is not an installable
release, device test, or blanket redistribution clearance.

## PPTX charts
The product wrapper now exposes numeric data controls only for one ordinary
single-series clustered-column chart with a single local embedded workbook,
fixed Sheet1 B2:B4 integer values, coherent category/name/value caches and
unambiguous internal relationships. Exactly one numeric index can differ
from the original in a chart-only Save Copy, with the same index re-editable;
save/reopen before a separate chart/shape/table/slide edit. Net-zero returns
the exact original. Unsupported charts stay preserved and noneditable. The
independent native validator verifies the same narrow profile before and after
and admits only the two exact paired chart/embedding changes, with only the
nested sheet XML changed. Existing ordinary export checks remain in place.
No general chart or workbook authoring claim.

An actual JS chart-model edit with a test-only XML DOM adapter and the exact
fflate library produced B=42 from 1/2/3, then independently reopened it with
python-pptx and openpyxl. Native focused verification accepted this exact
output. Exact net-zero, stale/mixed edit rejection, and protected ordinary
regressions passed. Independent Impress PDF rendering visibly reversed B<C
to B>C (painted heights 95/190/284 pixels versus 8/309/23 at 120 DPI).
This is independent package/render evidence, not a DeckCraft worker or
Android render test. Browser testing was blocked by missing local Chromium
and the separate browser's connection refusal. When device/worker testing is
possible, require the same painted reversal after applying B=42 and after
cold reopen, exact cache and embedded B3=42, original/other entries unchanged,
and undo restoring the earlier rendered ordering and original bytes.

The model test source is saved as chart-model-host-test.mjs. Run in a fresh
synthetic-only test directory with the reviewed staged deck-edit.js and its
assets/fflate.js, a package.json declaring type module, and fixture.pptx bytes
from chart-profile-proof.py fixture(). The adapter is test-only. It must not
be used as the actual product DOM or as a claim about browser rendering.

The two staged wrapper JS files are byte-identical to reviewed source and
their new exact asset/source pins. The historical public QA review lock
remains a historical snapshot, not an updated dispatch recipe; earlier README
and build-local-qa.sh hashes already differed before this change and were
not silently re-pinned. The full app build used the unchanged strict Maven
dependency verification and 631-entry current staged-input receipt.

## Ordinary document Save Copy
All eight document picker routes now use a unique Activity-owned operation
key; a saved-state marker keeps only the token/phase, no document bytes,
destination or session. Stale results cannot consume a new stage, null result
cancellation is quiet, and restored picker or write states without a live
stage show an explicit unverified/interrupted message with recovery guidance.
The existing exact SAF readback, original protection, private recovery and
PDFCraft acknowledgment remain unchanged. Never replay an uncertain write.
Six focused state tests passed, but actual Files lifecycle/reclamation and
readback remain device acceptance requirements.
