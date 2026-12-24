#!/bin/bash
# Builds only locally. No upload/publish. Node 24.24.0 and npm 11.21.3 tested; Linux x86_64 esbuild.
set -euo pipefail
export PYTHONDONTWRITEBYTECODE=1
HERE=$(cd -- "$(dirname -- "$0")" && pwd)
ROOT=${1:?pass a new empty absolute build directory}; mkdir -p "$ROOT"; ROOT=$(cd "$ROOT" && pwd); test -z "$(ls -A "$ROOT")"
[ "$(node -v)" = 'v24.24.0' ] && [ "$(npm -v)" = '11.21.3' ] || { echo 'Use pinned Node/npm'; exit 2; }
checkout(){ local repo=$1 rev=$2 dst=$3; git clone --no-checkout "https://github.com/hikashop-nicolas/$repo.git" "$dst"; git -C "$dst" checkout --detach "$rev"; test "$(git -C "$dst" rev-parse HEAD)" = "$rev"; }
for fmt in docx sheet; do mkdir -p "$ROOT/$fmt/vendor"; cp -a "$HERE/$fmt/"* "$ROOT/$fmt/"; done
checkout richdoc 028ef69277d7cea8257baf8f6f3772daa1efe7a3 "$ROOT/docx/vendor/richdoc"
checkout fontshelf d0c348af6f0921c7199a8af8dde36374359ee49e "$ROOT/docx/vendor/fontshelf"
checkout sheetedit 554b46148c4a4675fe726512a3d310f9c2b3ad18 "$ROOT/sheet/vendor/sheetedit"
checkout fontshelf af74062dc9e5364d5081ee7c922358dcfdeb85eb "$ROOT/sheet/vendor/fontshelf"
patch -d "$ROOT/docx/vendor/richdoc" -p1 < "$HERE/docx/richdoc.patch"
patch -d "$ROOT/sheet/vendor/sheetedit" -p1 < "$HERE/sheet/sheetedit.patch"
for fmt in docx sheet; do (cd "$ROOT/$fmt"; npm ci --ignore-scripts --no-audit --no-fund; npm run build); done
python3 "$HERE/overlay/apply.py" "$ROOT/docx/dist" "$ROOT/sheet/dist" "$ROOT/assets"
mkdir -p "$ROOT/odt-proof/odt-web" "$ROOT/odt-proof/node_modules" "$ROOT/odt-proof/tools"
cp -a "$HERE/odt/"{main.ts,screen.css,disabled-localml.ts,index.html,package.json} "$ROOT/odt-proof/odt-web/"
cp "$HERE/odt/odf-guard.js" "$ROOT/odt-proof/"
checkout richdoc 028ef69277d7cea8257baf8f6f3772daa1efe7a3 "$ROOT/odt-proof/richdoc"
checkout fontshelf d0c348af6f0921c7199a8af8dde36374359ee49e "$ROOT/odt-proof/fontshelf"
patch -d "$ROOT/odt-proof/richdoc" -p1 < "$HERE/odt/richdoc-workerless.patch"
cd "$ROOT/odt-proof"; cp -a "$ROOT/docx/node_modules/"{fflate,temml} node_modules/
curl -fsSL --max-time 120 'https://registry.npmjs.org/@esbuild/linux-x64/-/linux-x64-0.25.0.tgz' -o tools/esbuild.tgz
curl -fsSL --max-time 120 'https://registry.npmjs.org/dompurify/-/dompurify-3.5.2.tgz' -o tools/dompurify-3.5.2.tgz
grep -E 'tools/(esbuild|dompurify-3.5.2).tgz' "$HERE/odt/PINS.txt" | sha256sum -c -
tar -xzf tools/esbuild.tgz -C tools; mkdir node_modules/dompurify; tar -xzf tools/dompurify-3.5.2.tgz -C node_modules/dompurify --strip-components=1
mkdir odt-web/node_modules; cp -a node_modules/{fflate,dompurify,temml} odt-web/node_modules/
tools/package/bin/esbuild odt-web/main.ts --bundle --format=esm --platform=browser --target=chrome91 --minify --outfile=odt-web/assets/index.js --alias:fontshelf=./fontshelf/src/index.ts --alias:localml/generate=./odt-web/disabled-localml.ts --alias:localml/translate=./odt-web/disabled-localml.ts --loader:.ttf=dataurl --loader:.woff=dataurl --loader:.woff2=dataurl --loader:.svg=dataurl --metafile=ODT-metafile.json
mkdir "$ROOT/assets/odt"; cp -a odt-web/{assets,index.html} "$ROOT/assets/odt/"; cp -a "$HERE/notices/odt" "$ROOT/assets/odt/licenses"
python3 "$HERE/verify-stage.py" verify "$ROOT/assets"
