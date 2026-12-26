#!/bin/bash
# Builds distinct private QA candidate; never modifies historical recipe/artifacts.
set -euo pipefail
export PYTHONDONTWRITEBYTECODE=1
HERE=$(cd -- "$(dirname -- "$0")" && pwd)
ROOT=${1:?pass a new empty absolute build directory}; mkdir -p "$ROOT"; ROOT=$(cd "$ROOT" && pwd); test -z "$(ls -A "$ROOT")"
# First recreate exact historical assets with unchanged public recipe. This also resolves pinned source.
bash "$HERE/../build.sh" "$ROOT/historical"
mkdir "$ROOT/docx-candidate"
cp -a "$ROOT/historical/docx/"{vendor,index.html,style.css,vite.config.js,copy-licenses.sh} "$ROOT/docx-candidate/"
cp "$HERE/"{src.js,package.json,package-lock.json} "$ROOT/docx-candidate/"
patch -d "$ROOT/docx-candidate/vendor/richdoc" -p1 < "$HERE/notes-preservation.patch"
(cd "$ROOT/docx-candidate"; npm ci --ignore-scripts --no-audit --no-fund; npm run build)
mkdir "$ROOT/candidate-assets"
cp -a "$ROOT/docx-candidate/dist" "$ROOT/candidate-assets/docx"
for fmt in sheet odt ods; do cp -a "$ROOT/historical/assets/$fmt" "$ROOT/candidate-assets/"; done
# Apply only to the distinct XLSX candidate after copying verified historical assets.
# ODS shares the historical sheet CSS; leave it and all other modules byte-identical.
sheet_css="$ROOT/candidate-assets/sheet/assets/index-BtshtH98.css"
[[ -f "$sheet_css" && ! -L "$sheet_css" && "$(stat -c %h -- "$sheet_css")" == 1 ]]
printf '%s  %s\n' '73549232f665e8652417442bac4b544489ea4d73614b075a57bd0a14009b8c56' "$sheet_css" | sha256sum -c -
printf '%s  %s\n' '594869883801740fb9c145b59791506ed8801b3c079159817c7b86140abb4589' "$HERE/sheet-short-height.css" | sha256sum -c -
printf '\n' >> "$sheet_css"
cat "$HERE/sheet-short-height.css" >> "$sheet_css"
printf '%s  %s\n' 'd3a1e7beb3da09a62fe211159a328264eecc5fbfd16f07374d9edcb470d3d67c' "$sheet_css" | sha256sum -c -
cp "$HERE/notices/"* "$ROOT/candidate-assets/docx/licenses/"
python3 "$HERE/verify-candidate.py" verify "$ROOT/candidate-assets"
