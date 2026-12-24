# Historical v9 web asset reproduction (local QA only)

This source-only recipe reconstructs the historical DOCX, XLSX, ODT and ODS web assets. It is not a public release or a claim that the APK is safe, finished, or licensed for redistribution. Do not install or distribute these historical assets to users. No GitHub publication, APK, binary fixture, font binary or precompiled editor bundle is supplied here. Build and test on an isolated local QA machine after reviewing upstream packages, project source and the remaining security/license gaps.

## Reproduction

Tested with Linux x86_64, Node 24.24.0, npm 11.21.3, Python 3, Git, curl, patch, sha256sum. The pinned esbuild Linux package is a build tool, not an app dependency. Network access is needed **only during build** to clone official Git repositories and acquire pinned npm packages; lifecycle scripts disabled during installation. The Android runtime must retain no INTERNET permission, strict WebView origin and resource interception, CSP, and native bounded import/export checks. Do not bypass these for QA.

From repository root:

```sh
build_dir=$(mktemp -d)
bash tools/web-assets/build.sh "$build_dir"
python3 tools/web-assets/verify-stage.py verify "$build_dir/assets"
python3 tools/web-assets/test-verify-stage.py "$build_dir/assets"
# Stage in a NEW destination, not into the tracked repository or existing assets.
qa_assets="$build_dir/qa-assets"
python3 tools/web-assets/verify-stage.py stage "$build_dir/assets" "$qa_assets" --acknowledge-historical-qa
```

The expected manifest contains **65 exact relative paths and SHA256 hashes**. Verification refuses missing or extra files/directories, symlinks in the tree or its ancestors, non-regular files, hardlinks, oversized assets and byte mismatch. Staging refuses an existing destination, verifies all input before creating a private new output, then verifies copied bytes. Do not permit a concurrent untrusted writer to modify the build/staging tree; this is a local QA integrity check, not a sandbox against malicious filesystem races. It verifies historical identity, not security approval, legal clearance, authenticity of arbitrary upstream inputs or Android compatibility. No Gradle change, no automatic staging in normal builds; remaining format assets (DeckCraft/PDF/etc.) are outside this recipe.

For an isolated **private QA checkout only** after review, copy these four verified module directories into an otherwise appropriately populated Android `app/src/main/assets/` only if all four destinations are absent and no symlink is present. Never overwrite another editor version or tracked data. Do not copy into the public repo; do not build a distributable APK on the strength of this check alone. In particular, historical DOCX sanitizer version is affected by upstream advisories; see SECURITY-REVIEW.md. A full app build needs separately verified remaining assets and toolchain plus the documented device QA gate.

## Host test using generated synthetic fixtures

Use the reviewed public fixture generator at the current repository revision (see `docs/FIXTURES.md`), not private or user files. Install its exact pinned build-time requirements in an isolated venv. The host harness takes four explicit paths: verified asset root, reviewed Chromium executable, a new output directory, and a directory containing `office-rich.docx`, `office-formulas.xlsx`, `fixture.odt`, `fixture.ods`. It uses Playwright, python-docx, openpyxl and lxml; Playwright and browser are test-only, install the locally reviewed compatible versions. See the repository's fixture requirements file for versions of the document dependencies.

```sh
# In a prepared, isolated fixture-generator venv, from repository root:
fixture_work=$(mktemp -d)
cp tools/generate_synthetic_fixtures.py "$fixture_work/"
python "$fixture_work/generate_synthetic_fixtures.py"
python tools/generate_regression_fixtures.py --root "$fixture_work/regression"
mkdir "$fixture_work/host-fixtures"
cp "$fixture_work/fixtures/office-rich.docx" "$fixture_work/fixtures/office-formulas.xlsx" "$fixture_work/host-fixtures/"
cp "$fixture_work/regression/app/src/test/resources/odf/fixtures/fixture.odt" "$fixture_work/regression/app/src/test/resources/odf/fixtures/fixture.ods" "$fixture_work/host-fixtures/"
python tools/web-assets/test-host.py "$qa_assets" /path/to/reviewed/chromium "$fixture_work/host-output" "$fixture_work/host-fixtures"
```

Host proof uses actual local editor entrypoints: no-op byte-identical, keyboard edits, independent format reading, snapshot and Save ZIP members equal, embedded images unchanged, actual reopening, request routing verifies local-only. It does not substitute for physical Android runtime, accessibility, large-document performance, fuzzing or format coverage. Generated fixtures, screenshots, QA outputs and build logs stay outside the repository. No personal data is used.
