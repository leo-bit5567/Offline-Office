#!/bin/sh
set -eu
mkdir -p dist/licenses
cp vendor/sheetedit/LICENSE dist/licenses/sheetedit.MIT.txt
cp vendor/fontshelf/LICENSE dist/licenses/fontshelf.MIT.txt
for p in fflate chart.js chartjs-plugin-datalabels emf-converter fast-formula-parser @kurkle/color bahttext bessel chevrotain jstat regexp-to-ast; do
 dir="node_modules/$p"; name=$(printf '%s' "$p"|tr / _); find "$dir" -maxdepth 1 -type f \( -iname 'license*' -o -iname 'notice*' -o -iname 'copying*' \) | while read -r f; do cp "$f" "dist/licenses/$name-$(basename "$f")"; done
 done
