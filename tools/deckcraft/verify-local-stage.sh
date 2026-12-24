#!/usr/bin/env bash
# Exact acceptance check for the source-built restricted DeckCraft candidate.
set -euo pipefail
[[ $# == 1 ]] || { echo 'usage: verify-local-stage.sh NEW_OUT'; exit 2; }
HERE=$(cd "$(dirname "$0")" && pwd -P)
OUT=$(cd "$1" && pwd -P)
(cd "$OUT" && sha256sum -c "$HERE/EXPECTED-DECKCRAFT-ASSETS.sha256" && sha256sum -c "$HERE/EXPECTED-DECKCRAFT-NOTICES.sha256")
# Checking only listed files misses additions; regenerated manifests must also match.
cmp "$HERE/EXPECTED-DECKCRAFT-ASSETS.sha256" "$OUT/DECKCRAFT-ASSET-SHA256SUMS"
cmp "$HERE/EXPECTED-DECKCRAFT-NOTICES.sha256" "$OUT/DECKCRAFT-NOTICE-SHA256SUMS"
(cd "$OUT" && find deck -type f -print0 | LC_ALL=C sort -z | xargs -0 sha256sum | cmp - "$HERE/EXPECTED-DECKCRAFT-ASSETS.sha256")
if find "$OUT/deck" -type l -print -quit | grep -q .; then echo 'Symlink asset refused'; exit 1; fi
echo 'Exact source-derived restricted DeckCraft stage verified.'
