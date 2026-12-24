#!/usr/bin/env bash
# Independent source build recipe using already verified official pinned checkout/tools; no automatic upload/install.
set -euo pipefail
: "${DECKCRAFT_SRC:?exact source checkout}" "${CRAFT_FONTS_DIR:?pinned font checkout root}" "${OUTPUT_DIR:?new output directory}"
HERE=$(cd "$(dirname "$0")" && pwd)
[[ $(git -C "$DECKCRAFT_SRC" rev-parse HEAD) == d3772b9718807b45cbd0d1aa26d2e987150822b3 ]]
[[ $(git -C "$CRAFT_FONTS_DIR" rev-parse HEAD) == aced4137c022f1f587624d48e81ec77e1914a9cc ]]
[[ $(sha256sum "$DECKCRAFT_SRC/Cargo.lock" | cut -d' ' -f1) == 73af4cc2bd177bdddcb844fd5c9e612ca56e9ce0dda79868131e63144acda2a6 ]]
rustc --version | grep -q '^rustc 1.99.1 '
[[ $(wasm-bindgen --version) == 'wasm-bindgen 0.2.129' ]]
wasm-opt --version | grep -q 'version 133'
mkdir -p "$OUTPUT_DIR"; OUTPUT_DIR=$(cd "$OUTPUT_DIR" && pwd)
[[ ! -e "$OUTPUT_DIR/deckcraft_wasm_bg.wasm" ]] || { echo 'Refuse overwrite existing artifact'; exit 1; }
. "$HERE/pins/size-profile.sh"
# Exact observed independent compile used sparse pinned font tree incl Inter; this filters BIZ external.
(cd "$DECKCRAFT_SRC" && CRAFT_FONTS_EXTERNAL_CJK=1 CRAFT_FONTS_DIR="$CRAFT_FONTS_DIR" CARGO_PROFILE_RELEASE_LTO=fat CARGO_PROFILE_RELEASE_CODEGEN_UNITS=1 cargo build -p deckcraft-wasm --no-default-features --target wasm32-unknown-unknown --release --locked --offline $SIZE_CONFIG)
wasm-bindgen --target web --omit-default-module-path --out-dir "$OUTPUT_DIR" --out-name deckcraft_wasm "${CARGO_TARGET_DIR:-$DECKCRAFT_SRC/target}/wasm32-unknown-unknown/release/deckcraft_wasm.wasm"
wasm-opt -Oz --enable-bulk-memory --enable-nontrapping-float-to-int --enable-sign-ext --enable-mutable-globals --enable-simd "$OUTPUT_DIR/deckcraft_wasm_bg.wasm" -o "$OUTPUT_DIR/deckcraft_wasm_bg.wasm"
node "$HERE/pins/compress-wasm.mjs" "$OUTPUT_DIR/deckcraft_wasm_bg.wasm"
sha256sum "$OUTPUT_DIR/deckcraft_wasm_bg.wasm" "$OUTPUT_DIR/deckcraft_wasm_bg.wasm.br"
