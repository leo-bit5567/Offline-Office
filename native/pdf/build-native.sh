#!/bin/sh
# Offline native compilation after verified dependencies have been provisioned.
set -eu
[ "$#" -eq 2 ] || { echo "usage: build-native.sh <verified extracted dependencies directory> <output dir>" >&2; exit 2; }
src=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
deps=$(CDPATH= cd -- "$1" && pwd)
mkdir -p "$2"; out=$(CDPATH= cd -- "$2" && pwd)
echo "1bb6faac6db487c79109515417988c13a3f461f5ef1b5e9c8c83224cc59d2dc8  $deps/pdfium-android-arm64/lib/libpdfium.so
a445bcbf4e3665db292430969d081bd3d0df458ee7b992eefb8de13ca61cd315  $deps/pdfium-android-x64/lib/libpdfium.so" | sha256sum -c
# Preserve original input path spellings: HarfBuzz uses __FILE__ in assertions;
# absolute include/source paths would otherwise change release bytes.
work=$(mktemp -d "$out/.pdf-native-layout.XXXXXX")
trap 'rm -rf -- "$work"' EXIT HUP INT TERM
mkdir -p "$work/native-pdf-proof-v1" "$work/native-pdf-editor-v2" "$work/native-pdf-editor-v3" "$out/arm64-v8a" "$out/x86_64"
ln -s "$deps/android-ndk-r27c" "$work/native-pdf-proof-v1/android-ndk-r27c"
ln -s "$deps/harfbuzz-12.3.2" "$work/native-pdf-proof-v1/harfbuzz-12.3.2"
ln -s "$deps/pdfium-android-arm64" "$work/native-pdf-proof-v1/pdfium"
ln -s "$deps/pdfium-android-x64" "$work/native-pdf-editor-v2/pdfium-x64"
ln -s "$src/src" "$work/native-pdf-editor-v3/src"
cd "$work/native-pdf-editor-v2"
P=../native-pdf-proof-v1
NDK="$P/android-ndk-r27c/toolchains/llvm/prebuilt/linux-x86_64/bin"
"$NDK/aarch64-linux-android23-clang++" -std=c++17 -O1 -fPIC -c "$P/harfbuzz-12.3.2/src/harfbuzz.cc" -I "$P/harfbuzz-12.3.2/src" -o android-hb.o
cd "$work/native-pdf-editor-v3"
P=../native-pdf-proof-v1;V=../native-pdf-editor-v2
NDK="$P/android-ndk-r27c/toolchains/llvm/prebuilt/linux-x86_64/bin"
mkdir -p jniLibs/arm64-v8a jniLibs/x86_64
"$NDK/aarch64-linux-android23-clang++" -std=c++17 -O1 -fPIC -shared -static-libstdc++ -Wl,--no-undefined -Wl,-z,max-page-size=16384 -I "$P/pdfium/include" -I "$P/harfbuzz-12.3.2/src" src/jni.cpp "$V/android-hb.o" -L "$P/pdfium/lib" -lpdfium -o jniLibs/arm64-v8a/libofflinepdf.so
"$NDK/llvm-strip" --strip-unneeded jniLibs/arm64-v8a/libofflinepdf.so
cp "$P/pdfium/lib/libpdfium.so" jniLibs/arm64-v8a/
"$NDK/x86_64-linux-android23-clang++" -std=c++17 -O1 -fPIC -shared -static-libstdc++ -Wl,--no-undefined -Wl,-z,max-page-size=16384 -I "$V/pdfium-x64/include" -I "$P/harfbuzz-12.3.2/src" src/jni.cpp "$P/harfbuzz-12.3.2/src/harfbuzz.cc" -L "$V/pdfium-x64/lib" -lpdfium -o jniLibs/x86_64/libofflinepdf.so
"$NDK/llvm-strip" --strip-unneeded jniLibs/x86_64/libofflinepdf.so
cp "$V/pdfium-x64/lib/libpdfium.so" jniLibs/x86_64/
cp jniLibs/arm64-v8a/*.so "$out/arm64-v8a/"
cp jniLibs/x86_64/*.so "$out/x86_64/"
sha256sum "$out"/arm64-v8a/*.so "$out"/x86_64/*.so
cd "$src"
