#!/bin/sh
# Build-only recipe. No remotely sourced runtime artifacts. Paths supplied explicitly.
set -eu
: "${PDFCRAFT_SRC:?verified patched engine checkout}"
: "${CRAFTBRIDGE_SRC:?verified pinned craftbridge checkout}"
: "${CARGO_TARGET_DIR:?private cargo target path}"
: "${CRAFT_FONTS_DIR:?official prepared font input directory}"
: "${VITE_BIN:?verified Vite executable}"
git -C "$PDFCRAFT_SRC" diff --no-ext-diff b6b28cf021ec740acba11814c4b6a66a6d9f6ce6 | cmp - offline-engine.patch
[ "$(git -C "$PDFCRAFT_SRC" merge-base HEAD b6b28cf021ec740acba11814c4b6a66a6d9f6ce6)" = b6b28cf021ec740acba11814c4b6a66a6d9f6ce6 ]
[ "$(git -C "$CRAFTBRIDGE_SRC" rev-parse HEAD)" = 4b2e8986e296907ca6319e8db4892b1b2194de3b ]
[ "$(rustc --version | cut -d' ' -f2)" = 1.99.1 ]
[ "$(wasm-bindgen --version | cut -d' ' -f2)" = 0.2.129 ]
[ "$(wasm-opt --version | cut -d' ' -f3)" = 133 ]
export CRAFT_FONTS_EXTERNAL_CJK=1 CRAFT_FONTS_EXTERNAL=Arab,Thai,Deva,Hebr
export CARGO_PROFILE_RELEASE_LTO=fat CARGO_PROFILE_RELEASE_CODEGEN_UNITS=1
. "$CRAFTBRIDGE_SRC/scripts/size-profile.sh"
(cd "$PDFCRAFT_SRC" && cargo build -p pdfcraft-wasm --target wasm32-unknown-unknown --release --locked --offline -p pdfcraft-edit --features pdfcraft-edit/lstm-line-break $SIZE_CONFIG)
mkdir -p vendor/craftbridge/wasm/pdf
wasm-bindgen --target web --omit-default-module-path --out-dir vendor/craftbridge/wasm/pdf --out-name pdfcraft_wasm "$CARGO_TARGET_DIR/wasm32-unknown-unknown/release/pdfcraft_wasm.wasm"
wasm-opt -Oz --enable-bulk-memory --enable-nontrapping-float-to-int --enable-sign-ext --enable-mutable-globals vendor/craftbridge/wasm/pdf/pdfcraft_wasm_bg.wasm -o vendor/craftbridge/wasm/pdf/pdfcraft_wasm_bg.wasm
mkdir -p vendor/craftbridge/wasm/fonts
for f in biz-ud-pgothic/BIZUDPGothic-Regular.ttf nanum-gothic/NanumGothic-Regular.ttf omnitext-hans/OmnitextHans-Regular.otf noto-sans-arabic/NotoSansArabic.ttf noto-sans-hebrew/NotoSansHebrew-Regular.ttf noto-sans-thai/NotoSansThai.ttf; do
 name=$(basename "$f")
 cp "$CRAFT_FONTS_DIR/fonts/$f" "vendor/craftbridge/wasm/fonts/$name"
 cp "$CRAFT_FONTS_DIR/fonts/$(dirname "$f")/OFL.txt" "vendor/craftbridge/wasm/fonts/${name%.*}.OFL.txt"
done
node tests/transport.mjs
"$VITE_BIN" build
