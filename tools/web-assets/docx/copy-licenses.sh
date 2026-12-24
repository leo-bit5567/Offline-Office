#!/bin/sh
set -eu
mkdir -p dist/licenses
cp vendor/richdoc/LICENSE dist/licenses/richdoc.MIT.txt
cp vendor/fontshelf/LICENSE dist/licenses/fontshelf.MIT.txt
cp node_modules/fflate/LICENSE dist/licenses/fflate.MIT.txt
cp node_modules/temml/LICENSE dist/licenses/temml.MIT.txt
cp node_modules/dompurify/LICENSE dist/licenses/DOMPurify.LICENSE.txt
cp vendor/richdoc/src/adapters/docx/*LICENSE.md dist/licenses/
