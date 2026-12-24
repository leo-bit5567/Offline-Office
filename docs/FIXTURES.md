# Synthetic regression fixtures

No binary documents are included in the repository. Generate all 21 named fixture paths from reviewed project-owned synthetic source, using the existing benchmark generator and the new regression generator.

## Generate
From repository root, in an isolated Python environment:

```sh
python -m venv .venv-fixtures
. .venv-fixtures/bin/activate
pip install -r tools/regression-requirements.txt
python tools/generate_regression_fixtures.py --root .
python tools/verify_regression_fixtures.py --root .
```

Dependency versions in the requirements file are exactly those used to verify this patch. Review their licenses and provenance; only build-time fixture generation uses these packages. Neither the app nor the generator itself fetches network content. The existing `generate_synthetic_fixtures.py` is run inside a fresh temporary directory, retaining only the standard synthetic DOCX UI fixture and EPUB fixture. Its additional synthetic benchmarks (large text, Markdown, PDF and basic Office samples) can be produced separately; they are not required resources. Notebook/text unit tests create their own in-memory models or local temporary samples. No private source documents or old binary fixtures are required.

All 21 paths are recreated under `app/src/test/resources` and `qa/standard-junit/app/src/main/assets` per `fixture-inputs.txt`; generated files are ignored by Git. Two clean runs produced byte-identical hashes in the verified Python/dependency environment, including fixed ZIP metadata, OOXML dates and chart-embedded worksheet normalization. Exact bytes can differ if Python or libraries change. Do not equate the new hashes or provenance with previously captured QA binaries.

## What is actually covered
- DOCX contains Arabic, comment, footnote, tracked insertion/deletion, bookmarks, header/footer, table and image. Edited pair changes only ordinary text. The original protected revision and comment mutation anchors exist.
- XLSX has two worksheets, formulas, chart, freeze/filter, conditional formatting, H2:H8 validation and BenchmarkRange. Edited pair changes only ordinary inline cell text.
- Eight-slide PPTX family includes embedded chart workbook, Arabic text, unique shape identities, reordered slides via relationships, two duplicate ordinary runs, linked and bold neighbors, slide-number fields, and table-cell edits. Merged-table and multirun-table adversaries are independent generated packages. Speaker-note tests have alternate DrawingML prefix, two duplicate ordinary runs, hyperlink, slide-number field and foreign namespace text.
- ODT/ODS use stored first mimetype, styled text/table, embedded image; spreadsheet formula and two sheets; edited pair leaves other parts intact. EPUB preserves the required Arabic/English markers, image, two chapters, navigation and CSS. Standard UI harness DOCX has the existing rich benchmark layout.
- Edited pairs use explicitly bounded XML changes, not actual interactive editor saves. This restores package-validation and recovery regression coverage, not an assertion that the app's editing engine independently reproduced the prior historical export. Run actual Android UI and editor round-trip QA separately. Do not substitute unrelated fixtures or weaken test assertions.

## Test
After generation, normal Android Gradle unit tests should be run using the project's locked toolchain. A separate optional host test command validates fixture-dependent JVM classes without a device:
```sh
bash tools/run_fixture_jvm_tests.sh . /path/to/verified-jars
```

Required Maven jars: Kotlin compiler-embeddable, stdlib and script-runtime 2.2.21; Kotlin reflect 2.0.21; kotlinx-coroutines-core-jvm 1.10.2; JetBrains annotations 23.0.0; JUnit 4.13.2; Hamcrest core 1.3; Eclipse ECJ 3.39.0. Use a Java 17+ runtime and official Maven Central artifacts; locally reviewed jars are supplied separately, never bundled into repository. The command compiles original Java/Kotlin production policies and unmodified test files. On Java 21, all 36 fixture-dependent tests passed, including original DeckExport, NotesExport, OfficePreservation, ODF, EPUB, V6/ODF recovery and NativeRecoveryIndex tests. No Android execution inferred. The separate structural verifier checks exact modified-part sets, lexical mutation anchors, independent python-pptx/python-docx/openpyxl reopening, protected package objects and EPUB/ODF layout.
