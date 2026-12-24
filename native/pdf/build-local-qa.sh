#!/bin/sh
# Local QA staging only: never modifies app sources, publishes, installs, or contacts network.
set -eu
[ "$#" -eq 2 ] || { echo "usage: build-local-qa.sh <verified archive dir> <new output dir>" >&2; exit 2; }
src=$(CDPATH= cd -- "$(dirname -- "$0")"&&pwd)
archives=$(CDPATH= cd -- "$1"&&pwd)
dest_parent=$(CDPATH= cd -- "$(dirname -- "$2")"&&pwd)
dest="$dest_parent/$(basename -- "$2")"
[ ! -e "$dest" ] && [ ! -L "$dest" ] || { echo "Output must not exist: $dest" >&2;exit 2; }
work=$(mktemp -d "$dest_parent/.pdf-qa-staging.XXXXXX")
trap 'rm -rf -- "$work"' EXIT HUP INT TERM
mkdir "$work/deps" "$work/stage"
# Copy archive bytes into private work area; verify immediately before extraction.
# Archive names are exact checked-in constants, never external instructions.
while read -r hash file;do cp "$archives/$file" "$work/deps/$file";done < "$src/SHA256SUMS.deps"
sh "$src/prepare-dependencies.sh" "$work/deps"
(cd "$src" && sha256sum -c NOTICE-SHA256SUMS)
cd "$work/deps"
mkdir pdfium-android-arm64 pdfium-android-x64 font-2.37-8
tar xzf pdfium-android-arm64.tgz -C pdfium-android-arm64
tar xzf pdfium-android-x64.tgz -C pdfium-android-x64
tar xf harfbuzz-12.3.2.tar.xz
unzip -q android-ndk-r27c-linux.zip
dpkg-deb -x fonts-dejavu-core_2.37-8.deb font-2.37-8
font=font-2.37-8/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf
echo "57f73e11f51999432bf7ab22ce55b6f945d5eca1bf824404cfa9ec2e3718c84e  $font"|sha256sum -c
cmp font-2.37-8/usr/share/doc/fonts-dejavu-core/copyright "$src/notices/DejaVuSans-Debian-copyright.txt"
cmp harfbuzz-12.3.2/COPYING "$src/notices/HarfBuzz-COPYING"
cmp harfbuzz-12.3.2/src/ms-use/COPYING "$src/notices/HarfBuzz-ms-use-COPYING"
diff -qr --exclude=freetype.txt pdfium-android-arm64/licenses "$src/notices/pdfium"
diff -qr pdfium-android-arm64/licenses pdfium-android-x64/licenses
cmp pdfium-android-arm64/LICENSE "$src/notices/pdfium-binaries-LICENSE"
cmp pdfium-android-x64/LICENSE "$src/notices/pdfium-binaries-LICENSE"
cmp android-ndk-r27c/NOTICE "$src/notices/NDK-NOTICE"
cmp android-ndk-r27c/NOTICE.toolchain "$src/notices/NDK-NOTICE.toolchain"
cmp android-ndk-r27c/source.properties "$src/notices/NDK-source.properties"
tar -xOf fonts-dejavu_2.37.orig.tar.bz2 dejavu-fonts-2.37/LICENSE > "$work/font-upstream-license.txt"
cmp "$work/font-upstream-license.txt" "$src/notices/DejaVuSans-upstream-LICENSE.txt"
mkdir -p "$work/stage/jniLibs" "$work/stage/assets/pdf/licenses"
cp "$font" "$work/stage/assets/pdf/DejaVuSans.ttf"
cp "$src/notices/DejaVuSans-Debian-copyright.txt" "$work/stage/assets/pdf/FONT-LICENSE.txt"
cp -R "$src/notices/." "$work/stage/assets/pdf/licenses/"
# Preserve exact non-UTF8 upstream FreeType notice locally, rather than recoding it in public source.
cp pdfium-android-arm64/licenses/freetype.txt "$work/stage/assets/pdf/licenses/pdfium/"
for f in hb-ucd-table.hh hb-unicode-emoji-table.hh hb-ot-tag-table.hh hb-ot-shaper-use-table.hh;do
 sed -n '1,/^#ifndef/p' "harfbuzz-12.3.2/src/$f"
done > "$work/stage/assets/pdf/licenses/HarfBuzz-generated-data-attribution.txt"
python3 "$src/extract-harfbuzz-notices.py" harfbuzz-12.3.2/src "$work/stage/assets/pdf/licenses/HarfBuzz-source-notices.txt"
(cd "$work/stage/assets/pdf/licenses" && sha256sum -c "$src/LOCAL-QA-NOTICE-SHA256SUMS")
# All archives and notices verified before compiler is invoked. No remote build scripts.
sh "$src/build-native.sh" "$work/deps" "$work/stage/jniLibs"
(cd "$work/stage" && find assets jniLibs -type f -print0 | sort -z | xargs -0 sha256sum > QA-SHA256SUMS)
# No-overwrite destination; rename private complete stage only after success.
cd "$dest_parent"
[ ! -e "$dest" ] && [ ! -L "$dest" ] || { echo "Output appeared during build" >&2;exit 2; }
mv -T --no-clobber "$work/stage" "$dest"
[ ! -e "$work/stage" ] || { echo "Output appeared during build" >&2;exit 2; }
echo "Local QA stage complete. Not an APK, release, or published binary."
