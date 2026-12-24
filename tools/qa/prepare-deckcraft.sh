#!/usr/bin/env bash
# Build-host-only source/cache preparation. Every fetched source is pinned.
# No user input, runtime download, app write, upload, or unreviewed deployment asset.
set -euo pipefail
# Optional private stage marker. Standalone invocation has no side effect if unset.
deck_mark() {
 if [[ -n "${OFFICE_DECK_QA_STAGE_FILE:-}" ]];then
  [[ -f "$OFFICE_DECK_QA_STAGE_FILE" && ! -L "$OFFICE_DECK_QA_STAGE_FILE" ]]
  printf '%s\n' "$1" > "$OFFICE_DECK_QA_STAGE_FILE"
 fi
}
umask 077
HERE="$(cd -- "$(dirname -- "$0")" && pwd)"
ROOT="$(cd "$HERE/../.." && pwd)"
WORK=${1:?new private prepare directory}
[[ ! -e "$WORK" && ! -L "$WORK" ]]
mkdir "$WORK"
: "${CARGO_HOME:?isolated Cargo home}"
checkout() {
 local url=$1 rev=$2 dest=$3
 git init -q "$dest"
 git -C "$dest" fetch --no-tags --depth=1 "$url" "$rev"
 git -C "$dest" checkout --detach "$rev"
 [[ "$(git -C "$dest" rev-parse HEAD)" == "$rev" ]]
 [[ -z "$(git -C "$dest" status --porcelain --untracked-files=all)" ]]
}
deck_mark source_deckcraft_checkout
checkout https://github.com/hikashop-nicolas/deckcraft.git d3772b9718807b45cbd0d1aa26d2e987150822b3 "$WORK/deckcraft"
deck_mark source_craftbridge_checkout
checkout https://github.com/hikashop-nicolas/craftbridge.git 15b6799b5321f7ddc31cef33659fac45c5dad204 "$WORK/craftbridge"
deck_mark source_fonts_checkout
checkout https://github.com/storytold/craft-fonts.git aced4137c022f1f587624d48e81ec77e1914a9cc "$WORK/craft-fonts"
deck_mark source_lock_compare
echo "73af4cc2bd177bdddcb844fd5c9e612ca56e9ce0dda79868131e63144acda2a6  $WORK/deckcraft/Cargo.lock" | sha256sum -c -
cmp "$WORK/deckcraft/Cargo.lock" "$ROOT/tools/web-assets/deck/pins/DeckCraft.Cargo.lock"
# Fetch the exact five VCS-only notices before any costly offline compilation.
deck_mark notice_prefetch
python3 "$HERE/prefetch-deck-notices.py" "$ROOT/tools/web-assets/deck/pins/NOTICE-INVENTORY.tsv" "$WORK/vcs-notices"
# Populate locked registry and Git cache, then compile only offline. No alternate package source.
# The historical conservative notice inventory has 195 registry archives and 3 pinned Git dependency repos.
deck_mark cargo_fetch
(cd "$WORK/deckcraft"; cargo fetch --locked --target wasm32-unknown-unknown)
deck_mark cargo_cache_verify
python3 "$ROOT/tools/qa/verify-cargo-cache.py" "$CARGO_HOME" "$ROOT/tools/web-assets/deck/pins/runtime-dependency-manifest.json"

# cargo fetch --target does not populate all metadata/resolution-only registry
# archives needed by cargo tree on a fresh Linux x86_64 cache after the WASM
# decoder exclusion patch. Materialize the exact target graph once while the
# preparation stage is network-enabled. Use the same lock, patch and target;
# compilation and subsequent target resolution remain strictly offline.
deck_mark resolver_archive
RESOLVER="$WORK/restricted-resolver"
mkdir "$RESOLVER"
git -C "$WORK/deckcraft" archive d3772b9718807b45cbd0d1aa26d2e987150822b3 | tar -xf - -C "$RESOLVER"
cmp "$RESOLVER/Cargo.lock" "$ROOT/tools/web-assets/deck/pins/DeckCraft.Cargo.lock"
(cd "$RESOLVER" && git apply --check "$ROOT/tools/deckcraft/patches/wasm-preview-no-av-decoders.patch" && git apply "$ROOT/tools/deckcraft/patches/wasm-preview-no-av-decoders.patch")
deck_mark resolver_online_tree
(cd "$RESOLVER" && cargo tree --locked -p deckcraft-wasm --target wasm32-unknown-unknown --no-default-features -e normal,build --prefix none --format '{p}|{l}|{f}') > "$WORK/resolver-online.txt"
deck_mark resolver_offline_tree
(cd "$RESOLVER" && cargo tree --locked --offline -p deckcraft-wasm --target wasm32-unknown-unknown --no-default-features -e normal,build --prefix none --format '{p}|{l}|{f}') > "$WORK/resolver-offline.txt"
cmp "$WORK/resolver-online.txt" "$WORK/resolver-offline.txt"
(cd "$RESOLVER" && cargo tree --locked --offline -p deckcraft-wasm --target wasm32-unknown-unknown --no-default-features -e normal --prefix none --format '{p}|{l}|{f}') > "$WORK/resolver-normal.txt"
cmp "$RESOLVER/Cargo.lock" "$ROOT/tools/web-assets/deck/pins/DeckCraft.Cargo.lock"
deck_mark resolver_cache_verify
python3 "$ROOT/tools/qa/verify-deckcraft-resolver-cache.py" "$CARGO_HOME" "$ROOT/tools/web-assets/deck/pins/DeckCraft.Cargo.lock" "$ROOT/tools/qa/DECKCRAFT-RESOLUTION-ONLY-ARCHIVES.sha256" "$WORK/resolver-offline.txt" "$WORK/resolver-normal.txt" "$ROOT/tools/deckcraft/RESTRICTED-TARGET-INVENTORY.txt" "$RESOLVER"
deck_mark resolver_cleanup
rm -rf -- "$RESOLVER"

# Pin archive and exact extracted member; no npm lifecycle or arbitrary installer.
deck_mark npm_archives_fetch
curl -fsSL --proto '=https' --proto-redir '=https' --max-time 120 https://registry.npmjs.org/fflate/-/fflate-0.8.3.tgz -o "$WORK/fflate.tgz"
curl -fsSL --proto '=https' --proto-redir '=https' --max-time 120 https://registry.npmjs.org/@esbuild/linux-x64/-/linux-x64-0.25.0.tgz -o "$WORK/esbuild.tgz"
deck_mark npm_archives_verify
echo "38c2cd824402407b43153c782274aec2ea83ea688e4aa0b743c5f2c305857d92  $WORK/fflate.tgz" | sha256sum -c -
echo "822e9d5ff45b588f5af388f3ae17a4cd4d0d1b93d04220ee92956e941e7b8d9d  $WORK/esbuild.tgz" | sha256sum -c -
tar -xzOf "$WORK/esbuild.tgz" package/bin/esbuild > "$WORK/esbuild"
echo "98f635ee88526a7d9dd7a82c8a79f341c0247de8aa56d38158c0963892957829  $WORK/esbuild" | sha256sum -c -
chmod 0700 "$WORK/esbuild"
deck_mark prepare_complete
