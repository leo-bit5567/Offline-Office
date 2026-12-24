#!/usr/bin/env bash
# Build the small real native instrumentation runner (same test certificate as QA app).
set -euo pipefail
: "${ANDROID_HOME:?set to official SDK root}"
: "${JAVA_HOME:?set to pinned JDK17}"
: "${OFFICE_QA_KEYSTORE:?ephemeral QA signing key, never package}"
: "${OFFICE_QA_ALIAS:?}"
: "${OFFICE_QA_STOREPASS:?}"
: "${OFFICE_QA_KEYPASS:?}"
cd "$(dirname "$0")"
bt="$ANDROID_HOME/build-tools/36.0.0"; jar="$ANDROID_HOME/platforms/android-36/android.jar"
mkdir -p build/classes build/dex
"$JAVA_HOME/bin/javac" --release 8 -cp "$jar" -d build/classes $(find src -name '*.java')
"$bt/d8" --min-api 31 --lib "$jar" --output build/dex build/classes/org/example/officeshell/uiqa/OfficeUiInstrumentation.class
"$bt/aapt" package -f -M AndroidManifest.xml -I "$jar" -F build/unsigned.apk
(cd build/dex && zip -q -0 ../unsigned.apk classes.dex)
"$bt/zipalign" -f 4 build/unsigned.apk build/aligned.apk
"$bt/apksigner" sign --ks "$OFFICE_QA_KEYSTORE" --ks-key-alias "$OFFICE_QA_ALIAS" --ks-pass env:OFFICE_QA_STOREPASS --key-pass env:OFFICE_QA_KEYPASS --out build/office-uiqa.apk build/aligned.apk
"$bt/apksigner" verify --verbose build/office-uiqa.apk
