#!/usr/bin/env bash
# Source-derived restricted PPTX candidate, PRIVATE local QA only. No network except explicitly requested notice recovery.
set -euo pipefail
# Optional private stage marker. Standalone invocation has no side effect if unset.
deck_mark() {
 if [[ -n "${OFFICE_DECK_QA_STAGE_FILE:-}" ]];then
  [[ -f "$OFFICE_DECK_QA_STAGE_FILE" && ! -L "$OFFICE_DECK_QA_STAGE_FILE" ]]
  printf '%s\n' "$1" > "$OFFICE_DECK_QA_STAGE_FILE"
 fi
}
deck_mark build_inputs_verify
[[ $# == 1 ]] || { echo 'usage: build-local-qa.sh NEW_OUT'; exit 2; }
: "${DECKCRAFT_SRC:?pinned checkout}" "${CRAFTBRIDGE_SRC:?pinned checkout}" "${CRAFT_FONTS_DIR:?pinned checkout}" "${CARGO_HOME:?prepared locked cache}" "${FFLATE_TGZ:?exact npm fflate@0.8.3 archive}" "${ESBUILD_BIN:?verified esbuild linux-x64 binary}"
HERE=$(cd "$(dirname "$0")" && pwd); PREV=$(cd "$HERE/../web-assets/deck" && pwd)
[[ ! -e "$1" && ! -L "$1" ]] || { echo 'Refuse existing output'; exit 1; }
mkdir -p "$1"; OUT=$(cd "$1" && pwd -P); WORK="$OUT/build-work"; ASSET="$OUT/deck/assets"; mkdir -p "$WORK/engine" "$WORK/worker" "$ASSET"
# Exact upstream pins; use git archive/show, never modify existing source checkouts.
[[ $(git -C "$DECKCRAFT_SRC" rev-parse HEAD) == d3772b9718807b45cbd0d1aa26d2e987150822b3 ]]
[[ $(git -C "$CRAFTBRIDGE_SRC" rev-parse HEAD) == 15b6799b5321f7ddc31cef33659fac45c5dad204 ]]
[[ $(git -C "$CRAFT_FONTS_DIR" rev-parse HEAD) == aced4137c022f1f587624d48e81ec77e1914a9cc ]]
[[ $(sha256sum "$FFLATE_TGZ" | cut -d' ' -f1) == 38c2cd824402407b43153c782274aec2ea83ea688e4aa0b743c5f2c305857d92 ]]
[[ $(sha256sum "$ESBUILD_BIN" | cut -d' ' -f1) == 98f635ee88526a7d9dd7a82c8a79f341c0247de8aa56d38158c0963892957829 ]]
rustc --version | grep -q '^rustc 1.99.1 ' ; [[ $(wasm-bindgen --version) == 'wasm-bindgen 0.2.129' ]] ; wasm-opt --version | grep -q 'version 133'; [[ $("$ESBUILD_BIN" --version) == 0.25.0 ]]
deck_mark build_source_archive
git -C "$DECKCRAFT_SRC" archive d3772b9718807b45cbd0d1aa26d2e987150822b3 | tar -xf - -C "$WORK/engine"
[[ $(sha256sum "$WORK/engine/Cargo.lock"|cut -d' ' -f1) == 73af4cc2bd177bdddcb844fd5c9e612ca56e9ce0dda79868131e63144acda2a6 ]]
deck_mark build_restrict_patch
(cd "$WORK/engine" && git apply --check "$HERE/patches/wasm-preview-no-av-decoders.patch" && git apply "$HERE/patches/wasm-preview-no-av-decoders.patch")
# Header-only WASM media probe; no craft-video/craft-audio/Symphonia decode nodes. Native source behavior unchanged.
deck_mark cargo_tree
(cd "$WORK/engine" && cargo tree --locked --offline -p deckcraft-wasm --target wasm32-unknown-unknown --no-default-features -e normal,build --prefix none --format '{p}|{l}|{f}') > "$OUT/DECKCRAFT-CARGO-TARGET-TREE.txt"
if grep -E '^craft-video v|^craft-audio v|^symphonia[^ ]* v' "$OUT/DECKCRAFT-CARGO-TARGET-TREE.txt"; then echo 'Audio/video decoder dependency unexpectedly present'; exit 1; fi
. "$PREV/pins/size-profile.sh"
# Remap all build-local source roots to stable synthetic paths. Do not retain externally injected flags.
export CARGO_TARGET_DIR="$WORK/target"
CARGO_HOME=$(cd "$CARGO_HOME" && pwd -P); export CARGO_HOME
SYSROOT=$(rustc --print sysroot)
unset RUSTFLAGS CARGO_BUILD_RUSTFLAGS
# Cargo supplies flags to the wasm target only; generated source under target also maps.
export CARGO_ENCODED_RUSTFLAGS=$(printf '%s\037%s\037%s\037%s' \
  "--remap-path-prefix=$CARGO_HOME=/cargo" \
  "--remap-path-prefix=$SYSROOT=/rust/toolchain" \
  "--remap-path-prefix=$WORK=/deckcraft-build" \
  "--remap-path-prefix=$CARGO_TARGET_DIR=/deckcraft-build/target")
export SOURCE_DATE_EPOCH=0 TZ=UTC LC_ALL=C
export CARGO_BUILD_JOBS="${CARGO_BUILD_JOBS:-2}"
deck_mark font_inputs_verify
# Copy exact embedded font inputs from the pinned Git object, not mutable checkout files.
mkdir -p "$WORK/font-input/fonts/inter"
for f in latin-manifest.txt manifest.txt inter/Inter-Regular.ttf inter/Inter-Bold.ttf; do
  git -C "$CRAFT_FONTS_DIR" show "aced4137c022f1f587624d48e81ec77e1914a9cc:fonts/$f" > "$WORK/font-input/fonts/$f"
done
[[ $(sha256sum "$WORK/font-input/fonts/inter/Inter-Regular.ttf"|cut -d' ' -f1) == 40d692fce188e4471e2b3cba937be967878f631ad3ebbbdcd587687c7ebe0c82 ]]
[[ $(sha256sum "$WORK/font-input/fonts/inter/Inter-Bold.ttf"|cut -d' ' -f1) == 288316099b1e0a47a4716d159098005eef7c0066921f34e3200393dbdb01947f ]]
deck_mark cargo_build
(cd "$WORK/engine" && CRAFT_FONTS_EXTERNAL_CJK=1 CRAFT_FONTS_DIR="$WORK/font-input" CARGO_PROFILE_RELEASE_LTO=fat CARGO_PROFILE_RELEASE_CODEGEN_UNITS=1 cargo build -p deckcraft-wasm --no-default-features --target wasm32-unknown-unknown --release --locked --offline $SIZE_CONFIG)
deck_mark wasm_bindgen
wasm-bindgen --target web --omit-default-module-path --out-dir "$WORK/worker" --out-name deckcraft_wasm "$CARGO_TARGET_DIR/wasm32-unknown-unknown/release/deckcraft_wasm.wasm"
deck_mark wasm_opt
wasm-opt -Oz --enable-bulk-memory --enable-nontrapping-float-to-int --enable-sign-ext --enable-mutable-globals --enable-simd "$WORK/worker/deckcraft_wasm_bg.wasm" -o "$ASSET/deckcraft_wasm_bg.wasm"
deck_mark worker_source
for f in engine.ts protocol.ts;do git -C "$CRAFTBRIDGE_SRC" show "15b6799b5321f7ddc31cef33659fac45c5dad204:src/deck/$f" > "$WORK/worker/$f";done
cp "$HERE/src/worker.ts" "$WORK/worker/worker.ts"
deck_mark worker_bundle
"$ESBUILD_BIN" "$WORK/worker/worker.ts" --bundle --platform=browser --format=iife --target=chrome91 --minify --outfile="$ASSET/worker.js" --metafile="$OUT/DECKCRAFT-WORKER-METAFILE.json"
deck_mark worker_inputs_verify
# Verify raw worker has no bundled JS Brotli decoder or CacheStorage API.
if grep -E 'caches\.open|brotli/decompress|craftbridge-engines' "$ASSET/worker.js";then echo 'Unexpected cache or Brotli code';exit 1;fi
git -C "$CRAFT_FONTS_DIR" show aced4137c022f1f587624d48e81ec77e1914a9cc:fonts/noto-sans-arabic/NotoSansArabic.ttf > "$ASSET/NotoSansArabic-BtkkNFXq.ttf"
[[ $(sha256sum "$ASSET/NotoSansArabic-BtkkNFXq.ttf"|cut -d' ' -f1) == 63111b5b2e074dd48cc67692e0a2726d86ee94c1c37fe8598257b7b4e87e869e ]]
tar -xzOf "$FFLATE_TGZ" package/esm/browser.js > "$ASSET/fflate.js"
[[ $(sha256sum "$ASSET/fflate.js"|cut -d' ' -f1) == b7ca4450b19559a1d50eb381adcee94b82449674be4cd17789d9beba7e6122a1 ]]
deck_mark wrapper_patch
python3 "$HERE/patch-wrapper.py" "$PREV/wrapper" "$OUT/deck"
deck_mark notices_collect
# Prior full-tree conservative notices, regenerated and checksum-verified; no public duplicate text.
NOTICE_ARGS=(); if [[ -n "${EXTRA_NOTICE_ROOT:-}" ]];then NOTICE_ARGS+=(--extra-root "$EXTRA_NOTICE_ROOT");fi
if [[ "${ALLOW_PINNED_NOTICE_FETCH:-NO}" == YES ]];then NOTICE_ARGS+=(--fetch-missing);fi
python3 "$PREV/collect-notices.py" --cargo-home "$CARGO_HOME" --deckcraft "$DECKCRAFT_SRC" --craftbridge "$CRAFTBRIDGE_SRC" --craft-fonts "$CRAFT_FONTS_DIR" "${NOTICE_ARGS[@]}" --output "$OUT/deck/licenses/verified-source-notices"
deck_mark stage_manifests
# Actual included source/patch notices; prior collector includes broader conservative graph. Do not invent missing legal notices.
mkdir -p "$OUT/deck/licenses/adapter"; cp "$PREV/notices/"{Craftbridge-MIT.txt,DeckCraft-MIT.txt,Apache-2.0.txt,Inter-OFL.txt,NotoSansArabic-OFL.txt,fflate-0.8.3-MIT.txt} "$OUT/deck/licenses/adapter/"
# Historical JS Brotli decoder not bundled, so its header/license is historical-only and not copied.
(cd "$OUT" && find deck -type f -print0 |sort -z|xargs -0 sha256sum > DECKCRAFT-ASSET-SHA256SUMS && sha256sum -c DECKCRAFT-ASSET-SHA256SUMS >/dev/null)
(cd "$OUT" && find deck/licenses -type f -print0|sort -z|xargs -0 sha256sum > DECKCRAFT-NOTICE-SHA256SUMS)
printf 'PRIVATE QA ONLY; source-compiled restricted raw WASM, not historical identity; no Android runtime or final license clearance.\n' > "$OUT/DECKCRAFT-QA-STATUS.txt"
echo "Private local deck/ staged and checksums recorded. No copy into app or publication."
deck_mark build_complete
