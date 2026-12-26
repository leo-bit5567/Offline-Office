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
printf '%s  %s\n' '1a7ba4a26a84a4f30517d5615e47669d94303e9bea6fd817918df3ae3e77f879' "$HERE/sheet-short-height.css" | sha256sum -c -
printf '\n' >> "$sheet_css"
cat "$HERE/sheet-short-height.css" >> "$sheet_css"
printf '%s  %s\n' '325e55e62e4560e79563b1fd9947bc6341f9565f5c9e51cb3371f87c8efdca89' "$sheet_css" | sha256sum -c -
cp "$HERE/notices/"* "$ROOT/candidate-assets/docx/licenses/"
python3 "$HERE/verify-candidate.py" verify "$ROOT/candidate-assets"
