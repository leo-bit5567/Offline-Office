# Offline Office integrated capability review

This is a source and validated-build record, not a production release or
guarantee of format-wide compatibility. Latest Android application builds
include all principal editor modules; device checks remain separate. The
strict integrated chart-range build reached 272 JVM tests. Prior verified
host/browser/worker evidence and independent file reopening do not establish
correct Android permission, rendering, input or Save Copy behavior.

| Format / surface | Included editing/read path and important boundaries |
| --- | --- |
| DOCX | Offline Richdoc editor, rich text, tables and local image paths, bounded file intake and preserved original. Unsupported or protected content and malformed/oversized input must refuse safely. |
| XLSX | Local Sheetedit numeric/text/formula editing and conservative workbook preservation, navigation and RTL/viewport correction. Chart/formula/package compatibility is scoped, not Excel-wide. VBA/Power Query not supported. |
| PPTX | DeckCraft text/style, eligible shapes/geometry/fill/tables, PNG/JPEG insertion, slide add/reorder/remove, eligible notes and one conventional single-series embedded chart-data value per copy (2–50 categories; precise profile in separate doc). Complex charts/shapes/media/fields/links may be preserved read-only; no general PowerPoint fidelity claim. |
| PDF | Native fullscreen reader, fit-width/page, navigation, pan/zoom and bounded settled-region detail; independent offline PDFCraft authoring route for eligible documents, existing text/image/object edits and supported page/annotation actions, preserving original and refusing protected/active unsafe content. Viewer readability is distinct from edit eligibility. No universal signed/encrypted/scripted PDF or arbitrary layout promise. |
| EPUB | Semantic text, formatting, headings/chapter, local image, metadata/resource authoring and validated EPUB export; no guarantee of arbitrary CSS WYSIWYG or DRM editing. |
| Handwritten notebook | Native pen/highlighter, whole-stroke erase, selection/move/delete/undo, paper types, page organizer, pressure points, local save/import and multipage PDF export. Physical-stylus, frame latency and dense-page performance require the actual device benchmark. |
| TXT / ODT / ODS | Bounded UTF-8 text edits/recovery and scoped local ODF editing with preservation checks. Not a general ODF compatibility promise. |
| Other formats | Legacy .doc/.xls/.ppt, ODP, macro execution, Power Query, and unverified formats are not claimed supported. |

All editing is offline, with no network permission and explicit provider/file
failure states. Safe Save Copy validates provider write/readback, does not
replay an uncertain interrupted write, and does not replace the original.
Private recovery is separately verified. User-provided files are not used
in synthetic QA. Final device priorities: stock Files normal/unknown-size
DOCX input, painted text and verified edit/save/reopen, native and PDFCraft
77-page read/zoom/edit paths and privacy-safe diagnostics; remaining
format-specific synthetic edit/save/reopen, interrupted Save Copy recovery,
and same-device handwriting/frame measurements. No public APK or signing key
is included in this checkpoint.
