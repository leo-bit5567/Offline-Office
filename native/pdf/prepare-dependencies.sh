#!/bin/sh
# Build-host only. By default verify local archives; optional explicit fetch.
set -eu
[ "$#" -eq 1 ] || [ "$#" -eq 2 ] || { echo "usage: prepare-dependencies.sh <archive directory> [--fetch]" >&2; exit 2; }
src=$(CDPATH= cd -- "$(dirname -- "$0")"&&pwd)
mkdir -p "$1"; dest=$(CDPATH= cd -- "$1"&&pwd)
cd "$dest"
if [ "${2:-}" = --fetch ];then
 fetch(){ [ -f "$1" ] || curl --fail --location --retry 2 -o "$1" "$2"; }
 fetch pdfium-android-arm64.tgz https://github.com/bblanchon/pdfium-binaries/releases/download/chromium/7999/pdfium-android-arm64.tgz
 fetch pdfium-android-x64.tgz https://github.com/bblanchon/pdfium-binaries/releases/download/chromium/7999/pdfium-android-x64.tgz
 fetch harfbuzz-12.3.2.tar.xz https://github.com/harfbuzz/harfbuzz/releases/download/12.3.2/harfbuzz-12.3.2.tar.xz
 fetch android-ndk-r27c-linux.zip https://dl.google.com/android/repository/android-ndk-r27c-linux.zip
 fetch fonts-dejavu-core_2.37-8.deb https://deb.debian.org/debian/pool/main/f/fonts-dejavu/fonts-dejavu-core_2.37-8_all.deb
 fetch fonts-dejavu_2.37-8.dsc https://deb.debian.org/debian/pool/main/f/fonts-dejavu/fonts-dejavu_2.37-8.dsc
 fetch fonts-dejavu_2.37-8.debian.tar.xz https://deb.debian.org/debian/pool/main/f/fonts-dejavu/fonts-dejavu_2.37-8.debian.tar.xz
 fetch fonts-dejavu_2.37.orig.tar.bz2 https://deb.debian.org/debian/pool/main/f/fonts-dejavu/fonts-dejavu_2.37.orig.tar.bz2
elif [ "$#" -eq 2 ];then
 echo "Unknown option" >&2;exit 2
fi
sha256sum -c "$src/SHA256SUMS.deps"
echo '090e8083a715fdb1a3e402d0763c388abb03fb4e  android-ndk-r27c-linux.zip'|sha1sum -c
echo "Pinned archives verified. No extraction or executable launched. Run build-local-qa.sh separately."
