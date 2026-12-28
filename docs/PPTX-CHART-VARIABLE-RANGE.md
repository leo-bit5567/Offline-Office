# Variable bounded single-series native chart editing

Extends the already reviewed exclusive chart-only Save Copy validator from
exactly 3 values to N=2..50. The only permitted change remains one ordinary
canonical signed integer [-999999,999999], atomically changing the chart
cache point and corresponding numeric workbook cell. Multiple indices,
changes to series/geometry/category/title/formulas, unrelated package parts
or mixing with ordinary slide/notes edits remain refused. The native source
and output both pass original DocxPolicy (including nested 2MiB cap, 24MiB
combined expansion, 512 combined entry count and actual CRC/size validation)
and existing deck structure/reference checks before this branch.

Chart profile: one conventional local chart and workbook, one clustered
column series, exact Sheet1! B1 label, A2:A(N+1) category and B2:B(N+1)
value references; cached point counts and consecutive zero-based indices
match N exactly. Workbook retains exact ten-part inventory and one visible
Sheet1 (unprotected/no formulas). Exact dimension A1:B(N+1), exactly N+1
consecutive rows, 2N+1 cells, no duplicate/missing/extra coordinates; B1 and
A2:A(N+1) are shared-string values with canonical indices. The shared string
table count equals N+1, uniqueCount equals actual distinct entries, all
entries used. Repeated categories (including repeated title text) are
supported by references to the same shared string. Categories and labels
must exactly match chart caches. Numeric cells remain the existing style 1
General-profile cells. Existing strict internal relationship, single owner,
source/output lexical-span and byte preservation checks are unchanged.
No range length changes accepted.

Source-only synthetic generator:
`python3 tools/deckcraft/generate-variable-chart-fixtures.py NEW_EMPTY_DIR`
uses existing pinned python-pptx/openpyxl packages, no new dependencies,
creates one-series actual PPTX source and edited files for N=1,2,3,5,10,50,51
with repeated Arabic category strings. Source generation is deterministic
and independent reopen validates both chart and embedded workbook values;
part-level changes are exactly the chart and embedded workbook, inner
worksheet only. N=1/51 packages are valid synthetic files expected to be
refused by this app's edit profile. No fixture binaries in the patch.

Host verification: 31/31 direct pinned Kotlin 2.2.21/JDK17 JUnit methods
passed (7 chart including all previous controls + variable N boundaries /
bad formulas/counts/dimension/shared index, 24 preexisting deck/notes
protected checks). Native actual independent verifier accepted genuine
generated N2/3/5/10/50 pairs and refused N1/51. Also accepted actual JS
model-emitted N3/5/10 edits after separate independent package/workbook/chart
reopen. No Android, Gradle or actual worker rendering verification from this
patch; integration and asset stage are owned by the parent workflow.
