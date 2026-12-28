# Source review: independent native chart-only Save Copy

This proposed Kotlin source patch extends only the ordinary PPTX output
validator. The existing source/output DocxPolicy.validate calls still run
first, including LocalDocumentInput ZIP check, 2 MiB PPTX/embedded XLSX limits,
24 MiB combined expanded budget, 512 combined entry count, case-folded
duplicate/unsafe name restrictions, actual decompressed size+CRC checks,
macro/active parts and unsafe XML/relationship refusals (the embedded workbook
is validated recursively). DeckProductPolicy.structure and presentation slide
reference validation still run before the chart branch.

A chart-only output may change exactly two outer parts (chart XML and local
embedded workbook), exactly one inner worksheet, and exactly one coherent
numeric cell/cache point index 0..2 from the original. Other outer and inner
members must be byte-identical, and both XMLs must match the exact two lexical
replacements (all whitespace, formatting, other data and XML preserved).
The ZIP compression/header envelope may differ. Ordinary text, shape, slide
and note changes must be saved separately: chart branch requires unchanged
structure and exact unrelated outer parts. No-op remains the old exact-source
byte rule. Unrelated/protected edits continue to the existing unchanged
DeckProduct/Notes/ordinary-text paths.

Profile: single conventional embedded Microsoft_Excel_Sheet1.xlsx, one
clustered column chart at chart1.xml, one series (idx/order 0), one ordinary
top-level graphic frame and unique internal chart link from a referenced
slide. The chart relationship ID, embedded workbook relationship ID and
graphicData chart reference must each have one owner. All local relationship
IDs are unique and resolved parts exist; any external relation (including
ordinary hyperlink) refuses chart editing. One visible Sheet1; exact ten
workbook parts, four rows/seven cells, B2:B4 General style1 canonical integer
values in [-999999,999999], A2:A4 categories and B1 label shared-string data
matching the three cached references. Reject unsupported extra series/plot
structure, protections, formulas, defined names, extensions and additional
charts/embeddings. Exact conventional XML lexical spellings are required.
This is deliberately narrower than PowerPoint.

Verification: direct pinned Kotlin 2.2.21/JDK17 compiled actual production
policies and existing fixture JVM tests (no Gradle, Android runtime or new
dependencies). 29/29 JUnit methods passed, including five new test methods
with several refusal controls, and 24 existing DeckExport, DeckProductPolicy,
NotesExportPolicy methods. Separately native DeckExportPolicy accepted the
independent chart-profile-proof.py generated and actual edited synthetic
source/output pair. Host only; not an Android or DeckCraft UI verification.
No fixture binaries included. Wrapper/worker and strict staged asset manifest
unchanged by this patch; the JS UI must enforce the same exclusive profile and
its eventual stage hashes must be updated through exact normal review.
