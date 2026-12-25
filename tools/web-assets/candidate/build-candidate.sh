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
cp "$HERE/"{src.js,native-status.css,native-viewport.js,package.json,package-lock.json} "$ROOT/docx-candidate/"
patch -d "$ROOT/docx-candidate/vendor/richdoc" -p1 < "$HERE/notes-preservation.patch"
(cd "$ROOT/docx-candidate"; npm ci --ignore-scripts --no-audit --no-fund; npm run build)
mkdir "$ROOT/candidate-assets"
cp -a "$ROOT/docx-candidate/dist" "$ROOT/candidate-assets/docx"
for fmt in sheet odt ods; do cp -a "$ROOT/historical/assets/$fmt" "$ROOT/candidate-assets/"; done
cp "$HERE/notices/"* "$ROOT/candidate-assets/docx/licenses/"
python3 "$HERE/verify-candidate.py" verify "$ROOT/candidate-assets"
