#!/usr/bin/env bash
# Manual-only synthetic QA. No publication, artifact upload, source mutation, or device outside fresh AVD.
set -euo pipefail
umask 077
export PYTHONDONTWRITEBYTECODE=1
HERE="$(cd -- "$(dirname -- "$0")" && pwd)"
ROOT="$(cd "$HERE/../.." && pwd)"
COMMIT="${1:?reviewed 40-character commit required}"
ACK="${2:?explicit acknowledgment required}"
LOCK_SHA="${3:?reviewed lock SHA256 required}"
PHASE=review
STATUS=BLOCKED
WORK=""
EMU_PID=""
ADB=""
PASSED_JVM=0
PASSED_DOCX=0
PASSED_SAF=0
PASSED_INDEPENDENT=0
ACCEL=0
DISPLAY_PROFILE=not_run
GRADLE_SUBSTAGE=not_applicable
GRADLE_FAILURE=not_applicable
DOCX_COMMAND=not_run
DOCX_PARSER=not_run
SAF_COMMAND=not_run
SAF_PARSER=not_run
# Optional private stage marker. Standalone invocation has no side effect if unset.
deck_mark() {
 if [[ -n "${OFFICE_DECK_QA_STAGE_FILE:-}" ]];then
  [[ -f "$OFFICE_DECK_QA_STAGE_FILE" && ! -L "$OFFICE_DECK_QA_STAGE_FILE" ]]
  printf '%s\n' "$1" > "$OFFICE_DECK_QA_STAGE_FILE"
 fi
}
SUMMARY_PATH="${GITHUB_STEP_SUMMARY:-}"
exec 3>&1
finish(){
 local rc=$?
 trap - EXIT
 local deck_stage=not_applicable marker="" gradle_stage=not_applicable gradle_category=not_applicable
 local gradle_detail="- Gradle verification detail: not_applicable"
 local runtime_docx="- DOCX runner diagnostics: $DOCX_COMMAND / $DOCX_PARSER" runtime_saf="- SAF runner diagnostics: $SAF_COMMAND / $SAF_PARSER"
 local runtime_ax="- DOCX AX (diagnostic only): NOT_RUN"
 local runtime_marker="- DOCX marker locator attempts (diagnostic only): NOT_RUN"
 local postboot="- Synthetic postboot: not_run"
 # Read only schema-checked, enum-only reports before private workspace cleanup.
 if [[ -n "$WORK" && -f "$WORK/docx-summary.json" && ! -L "$WORK/docx-summary.json" ]];then
  runtime_docx=$(python3 "$HERE/verify-instrumentation.py" report "$WORK/docx-summary.json" qa.officeshell.labqa.DocxSmokeTest 2>/dev/null || printf '%s' "- DOCX runner diagnostics: $DOCX_COMMAND / $DOCX_PARSER / unavailable")
 fi
 if [[ -n "$WORK" && -f "$WORK/saf-summary.json" && ! -L "$WORK/saf-summary.json" ]];then
  runtime_saf=$(python3 "$HERE/verify-instrumentation.py" report "$WORK/saf-summary.json" qa.officeshell.labqa.SafFaultTest 2>/dev/null || printf '%s' "- SAF runner diagnostics: $SAF_COMMAND / $SAF_PARSER / unavailable")
 fi
 if [[ -n "$WORK" && -f "$WORK/docx-ax-summary.json" && ! -L "$WORK/docx-ax-summary.json" ]];then
  runtime_ax=$(python3 "$HERE/capture-ax-diagnostic.py" report "$WORK/docx-ax-summary.json" "$WORK/docx-summary.json" 2>/dev/null || printf '%s' "- DOCX AX (diagnostic only): UNAVAILABLE")
 fi
 if [[ -n "$WORK" && -f "$WORK/docx-marker-summary.json" && ! -L "$WORK/docx-marker-summary.json" ]];then
  runtime_marker=$(python3 "$HERE/capture-marker-diagnostic.py" report "$WORK/docx-marker-summary.json" "$WORK/docx-summary.json" 2>/dev/null || printf '%s' "- DOCX marker locator attempts (diagnostic only): UNAVAILABLE")
 fi
 if [[ -n "$WORK" && ( -e "$WORK/postboot-status.txt" || -L "$WORK/postboot-status.txt" ) ]];then
  postboot=$(python3 "$HERE/report-postboot-status.py" "$WORK/postboot-status.txt" 2>/dev/null || printf '%s' "- Synthetic postboot: unavailable")
 elif [[ "$PHASE" == emulator_postboot ]];then
  postboot="- Synthetic postboot: unavailable"
 fi
 if [[ "$PHASE" == gradle_build ]];then
  case "$GRADLE_SUBSTAGE" in disk_before_gradle|app_gradle|verify_jvm|runner_gradle|verify_apk_paths|complete) gradle_stage="$GRADLE_SUBSTAGE";;esac
  case "$GRADLE_FAILURE" in insufficient_disk|dependency_verification|dependency_resolution|graph_mismatch|sdk_configuration|daemon_failure|task_failure|unknown|jvm_inventory|missing_apk|not_applicable) gradle_category="$GRADLE_FAILURE";;esac
  if [[ "$gradle_category" == dependency_verification && ( "$gradle_stage" == app_gradle || "$gradle_stage" == runner_gradle ) ]];then
   gradle_detail=$(python3 "$HERE/classify-gradle-failure.py" detail "$WORK/gradle-command.log" "$gradle_stage" 2>/dev/null || printf '%s' "- Gradle verification detail: unavailable")
  fi
 fi
 # Read a bounded private marker before cleanup. Never allow arbitrary stage data in public output.
 if [[ "$PHASE" == deckcraft_build ]];then
  deck_stage=unavailable
  if [[ -n "${OFFICE_DECK_QA_STAGE_FILE:-}" && -f "$OFFICE_DECK_QA_STAGE_FILE" && ! -L "$OFFICE_DECK_QA_STAGE_FILE" ]];then
   if [[ "$(stat -c %s -- "$OFFICE_DECK_QA_STAGE_FILE" 2>/dev/null || echo 999)" -le 64 ]];then
    marker=$(head -c 64 -- "$OFFICE_DECK_QA_STAGE_FILE" 2>/dev/null || true)
    case "$marker" in
      deck_space|tool_install|prepare_launch|source_deckcraft_checkout|source_craftbridge_checkout|source_fonts_checkout|source_lock_compare|notice_prefetch|cargo_fetch|cargo_cache_verify|resolver_archive|resolver_online_tree|resolver_offline_tree|resolver_cache_verify|resolver_cleanup|npm_archives_fetch|npm_archives_verify|prepare_complete|build_launch|build_inputs_verify|build_source_archive|build_restrict_patch|cargo_tree|font_inputs_verify|cargo_build|wasm_bindgen|wasm_opt|worker_source|worker_bundle|worker_inputs_verify|wrapper_patch|notices_collect|stage_manifests|build_complete|asset_checksum|stage_copy|asset_lock_verify|deck_cleanup|complete)
        deck_stage="$marker";;
    esac
   fi
  fi
 fi
 if [[ -n "$ADB" && -n "$EMU_PID" ]]; then "$ADB" -s emulator-5554 emu kill >/dev/null 2>&1 || true; fi
 if [[ -n "$EMU_PID" ]];then kill "$EMU_PID" 2>/dev/null || true;wait "$EMU_PID" 2>/dev/null || true;fi
 if [[ -n "$WORK" && -d "$WORK" ]]; then rm -rf -- "$WORK" >/dev/null 2>&1 || true;fi
 # Never emit raw process output, paths, key fingerprints, package bytes, screenshots or provider data.
 # Phase is assigned literals only; commit output allowed only when exact validated hex.
 local report display_profile=not_run
 case "${DISPLAY_PROFILE:-not_run}" in not_run|prepare_failed|prepared|verify_failed|verified)display_profile="${DISPLAY_PROFILE:-not_run}";;esac
 report=$(printf '## Synthetic Android QA\n\n- Outcome: %s\n- Stage: %s\n- DeckCraft substage: %s\n- Gradle substage: %s\n- Gradle failure category: %s\n%s\n- Exit status: %s\n- Hardware acceleration verified: %s\n- Synthetic display profile: %s\n%s\n- Public JVM tests passed: %s / 117 (2 browser-fixture tests outside scope)\n- DOCX tests passed: %s / 3\n- SAF tests passed: %s / 6\n- Independent synthetic package verification: %s\n%s\n%s\n%s\n%s\n\nNo release or physical-device performance claim.\n' "$STATUS" "$PHASE" "$deck_stage" "$gradle_stage" "$gradle_category" "$gradle_detail" "$rc" "$ACCEL" "$display_profile" "$postboot" "$PASSED_JVM" "$PASSED_DOCX" "$PASSED_SAF" "$PASSED_INDEPENDENT" "$runtime_docx" "$runtime_saf" "$runtime_ax" "$runtime_marker")
 printf '%s\n' "$report" >&3
 if [[ -n "$SUMMARY_PATH" ]];then printf '%s\n' "$report" >> "$SUMMARY_PATH";fi
 exit "$rc"
}
trap finish EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
# Several pinned synthetic verification scripts use assertions; never run optimized.
[[ "${PYTHONOPTIMIZE:-0}" == 0 ]]
# This script only executes on the specified standard public runner, after a manual dispatch.
# Local reviewers may run preflight.py and the static tests without creating a VM.
[[ "${GITHUB_ACTIONS:-}" == true && "${GITHUB_EVENT_NAME:-}" == workflow_dispatch && "${GITHUB_REPOSITORY:-}" == leo-bit5567/Offline-Office && ( "${GITHUB_REF:-}" == refs/heads/main || "${GITHUB_REF:-}" == refs/heads/qa/integrated-runtime ) && "${GITHUB_SHA:-}" == "$COMMIT" && "${RUNNER_OS:-}" == Linux && "${RUNNER_ARCH:-}" == X64 ]]
python3 - "$GITHUB_EVENT_PATH" <<'PY'
import json,sys
e=json.load(open(sys.argv[1]));assert e["repository"]["private"] is False
PY
[[ "$ACK" == SYNTHETIC-QA-ONLY-FREE-RUNNER && "$COMMIT" =~ ^[0-9a-f]{40}$ && "$LOCK_SHA" =~ ^[0-9a-f]{64}$ ]]
# Missing review lock, missing reviewed sources, or pending DeckCraft/SAF/a11y integration stops here.
python3 "$HERE/preflight.py" review "$ROOT" "$COMMIT" "$ACK" "$LOCK_SHA"
PHASE=kvm_preflight
[[ "$(uname -m)" == x86_64 && -c /dev/kvm ]]
# Avoid attempting a large build on insufficient standard-host disk. Never select a paid runner.
# Stage-specific conservative free-space floors (KiB), not promises of peak fit.
[[ "$(df -Pk "${RUNNER_TEMP:?}" | awk 'NR==2{print $4}')" -ge 10485760 ]]
[[ "$(awk '/^MemAvailable:/{print $2}' /proc/meminfo)" -ge 8388608 ]]
[[ "$(nproc)" -ge 4 ]]
# Runner is disposable. Grant only the current runner group access, not all users.
sudo chgrp "$(id -gn)" /dev/kvm >/dev/null 2>&1 && sudo chmod g+rw /dev/kvm >/dev/null 2>&1
[[ -r /dev/kvm && -w /dev/kvm ]]
PHASE=provider_sdk_license
python3 "$HERE/check-provider-sdk-licenses.py" "${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}"
PROVIDER_SDK="${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}"
WORK=$(mktemp -d "${RUNNER_TEMP:?}/offline-office-qa.XXXXXXXX")
LOG="$WORK/build.log"
# All subsequent commands, including shell error messages, are private scratch only.
exec >>"$LOG" 2>&1
# No raw logs are sent to Actions logs. All subprocesses are bounded by job timeout; explicit
# emulator boot and instrumentation timeouts below. Use a fresh source copy and tool homes.
STATUS=FAILED
PHASE=source_copy
mkdir "$WORK/source" "$WORK/home" "$WORK/gradle" "$WORK/android-home" "$WORK/avd" "$WORK/downloads" "$WORK/signing"
{ git -C "$ROOT" archive "$COMMIT" | tar -xf - -C "$WORK/source"; } >>"$LOG" 2>&1
cd "$WORK/source"
python3 tools/qa/preflight.py copy "$PWD" >>"$LOG" 2>&1
export HOME="$WORK/home" GRADLE_USER_HOME="$WORK/gradle" ANDROID_USER_HOME="$WORK/android-home" ANDROID_AVD_HOME="$WORK/avd"
export XDG_CACHE_HOME="$WORK/home/.cache" CARGO_HOME="$WORK/home/.cargo"
unset GITHUB_TOKEN GH_TOKEN GOOGLE_APPLICATION_CREDENTIALS AWS_ACCESS_KEY_ID AWS_SECRET_ACCESS_KEY AWS_SESSION_TOKEN
unset ACTIONS_RUNTIME_TOKEN ACTIONS_ID_TOKEN_REQUEST_TOKEN ACTIONS_ID_TOKEN_REQUEST_URL GITHUB_STEP_SUMMARY GITHUB_ENV GITHUB_OUTPUT GITHUB_PATH
export GIT_TERMINAL_PROMPT=0
space(){ [[ "$(df -Pk "$WORK" | awk 'NR==2{print $4}')" -ge "$1" ]]; }
install_phase(){
 python3 tools/qa/install-tools.py tools/qa/review-lock.json "$WORK/tools" "$1" >>"$LOG" 2>&1
}
PHASE=verified_web_tools
space 9437184
install_phase web
export PATH="$WORK/tools/node/bin:$PATH"
PHASE=fixture_generation
python3 -m venv "$WORK/fixture-env" >>"$LOG" 2>&1
PY="$WORK/fixture-env/bin/python"
"$PY" -m pip --isolated install --disable-pip-version-check --require-hashes --only-binary=:all: -r tools/qa/fixture-wheel-lock.txt >>"$LOG" 2>&1
"$PY" tools/generate_regression_fixtures.py --root "$PWD" >>"$LOG" 2>&1
"$PY" tools/verify_regression_fixtures.py --root "$PWD" >>"$LOG" 2>&1
FIXTURE="$PWD/qa/standard-junit/app/src/main/assets/office-rich.docx"
ORIGINAL_SHA=$(sha256sum "$FIXTURE" | cut -d' ' -f1)
PHASE=web_asset_build
mkdir "$WORK/web-build"
bash tools/web-assets/candidate/build-candidate.sh "$WORK/web-build" >>"$LOG" 2>&1
python3 tools/web-assets/candidate/verify-candidate.py verify "$WORK/web-build/candidate-assets" >>"$LOG" 2>&1
python3 tools/qa/preflight.py outputs tools/qa/review-lock.json web "$WORK/web-build/candidate-assets" >>"$LOG" 2>&1
# Candidate-specific stage contains the 68 reviewed web files, not historical DOCX.
mkdir "$WORK/web-stage"; cp -a "$WORK/web-build/candidate-assets/." "$WORK/web-stage/"
rm -rf "$WORK/web-build"
PHASE=deckcraft_build
export OFFICE_DECK_QA_STAGE_FILE="$WORK/deck-substage"
: > "$OFFICE_DECK_QA_STAGE_FILE"
deck_mark deck_space
space 8388608
deck_mark tool_install
install_phase deck
export PATH="$WORK/tools/rust/bin:$WORK/tools/wasm-bindgen:$WORK/tools/binaryen:$WORK/tools/binaryen/bin:$PATH"
export CARGO_BUILD_JOBS=2
# Restricted source worker/raw WASM candidate; compile actual pinned sources.
# Build recipe emits deck/ plus build-work and evidence; stage only its verified deck subtree.
deck_mark prepare_launch
timeout 1200 bash tools/qa/prepare-deckcraft.sh "$WORK/deck-deps" >>"$LOG" 2>&1
export DECKCRAFT_SRC="$WORK/deck-deps/deckcraft" CRAFTBRIDGE_SRC="$WORK/deck-deps/craftbridge" CRAFT_FONTS_DIR="$WORK/deck-deps/craft-fonts"
export FFLATE_TGZ="$WORK/deck-deps/fflate.tgz" ESBUILD_BIN="$WORK/deck-deps/esbuild"
# VCS-only notices were verified during preparation. Final collection must be offline.
unset ALLOW_PINNED_NOTICE_FETCH
export EXTRA_NOTICE_ROOT="$WORK/deck-deps/vcs-notices"
deck_mark build_launch
bash tools/deckcraft/build-local-qa.sh "$WORK/deck-build" >>"$LOG" 2>&1
deck_mark asset_checksum
(cd "$WORK/deck-build"; sha256sum -c DECKCRAFT-ASSET-SHA256SUMS) >>"$LOG" 2>&1
deck_mark stage_copy
mkdir "$WORK/deck-stage"; cp -a "$WORK/deck-build/deck" "$WORK/deck-stage/"
deck_mark asset_lock_verify
python3 tools/qa/preflight.py outputs tools/qa/review-lock.json deck "$WORK/deck-stage" >>"$LOG" 2>&1
deck_mark deck_cleanup
rm -rf "$WORK/deck-build" "$WORK/deck-deps" "$CARGO_HOME" "$WORK/tools/rust" "$WORK/tools/wasm-bindgen" "$WORK/tools/binaryen" "$WORK/tools/node" "$WORK/home/.npm"
deck_mark complete
unset DECKCRAFT_SRC CRAFTBRIDGE_SRC CRAFT_FONTS_DIR FFLATE_TGZ ESBUILD_BIN ALLOW_PINNED_NOTICE_FETCH EXTRA_NOTICE_ROOT OFFICE_DECK_QA_STAGE_FILE
PHASE=pdf_build
space 6291456
sh native/pdf/prepare-dependencies.sh "$WORK/downloads" --fetch >>"$LOG" 2>&1
sh native/pdf/build-local-qa.sh "$WORK/downloads" "$WORK/pdf-stage" >>"$LOG" 2>&1
(cd "$WORK/pdf-stage"; sha256sum -c QA-SHA256SUMS) >>"$LOG" 2>&1
python3 tools/qa/preflight.py outputs tools/qa/review-lock.json pdf "$WORK/pdf-stage" >>"$LOG" 2>&1
PHASE=stage_assets
[[ ! -e app/src/main/assets && ! -e app/src/main/jniLibs ]]
mkdir app/src/main/assets app/src/main/jniLibs
for a in docx sheet odt ods;do cp -a "$WORK/web-stage/$a" app/src/main/assets/;done
cp -a "$WORK/deck-stage/deck" app/src/main/assets/
cp -a "$WORK/pdf-stage/assets/pdf" app/src/main/assets/
cp -a "$WORK/pdf-stage/jniLibs/." app/src/main/jniLibs/
# Remove large temporary build trees after validation to free standard-runner disk; retain staged source.
rm -rf "$WORK/web-stage" "$WORK/deck-stage" "$WORK/pdf-stage" "$WORK/downloads"
PHASE=android_build_tools
space 6291456
install_phase android_build
export JAVA_HOME="$WORK/tools/jdk" ANDROID_HOME="$WORK/tools/sdk" ANDROID_SDK_ROOT="$WORK/tools/sdk"
export PATH="$JAVA_HOME/bin:$WORK/tools/gradle/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/cmdline-tools/24.0/bin:$PATH"
python3 tools/qa/check-provider-sdk-licenses.py "$PROVIDER_SDK" "$ANDROID_HOME" >>"$LOG" 2>&1
ADB="$ANDROID_HOME/platform-tools/adb"
PHASE=gradle_build
GRADLE_SUBSTAGE=disk_before_gradle
GRADLE_FAILURE=insufficient_disk
space 4194304
GRADLE_FAILURE=not_applicable
# Strict metadata + enforcement-only graph guard for app; runner native strict lock in its own build script.
# No --write-locks / --write-verification-metadata or dependency bypass.
G="$WORK/tools/gradle/bin/gradle"
# Console verbosity only: full verification detail remains in the private command log.
GFLAGS=(--no-daemon --max-workers=2 --dependency-verification=strict -Pandroid.builder.sdkDownload=false -Porg.gradle.dependency.verification.console=verbose)
checked_gradle(){
 local private_log="$WORK/gradle-command.log" rc
 # Separate private command log, never emitted to public summary.
 if "$G" "$@" >"$private_log" 2>&1;then
  cat "$private_log" >>"$LOG"
 else
  rc=$?
  GRADLE_FAILURE=$(python3 tools/qa/classify-gradle-failure.py "$private_log" 2>/dev/null || echo unknown)
  cat "$private_log" >>"$LOG"
  return "$rc"
 fi
}
GRADLE_SUBSTAGE=app_gradle
checked_gradle "${GFLAGS[@]}" --init-script "$PWD/tools/qa/public-jvm-fixture-scope.gradle" -PofficeAbi=x86_64 :app:testDebugUnitTest :app:assembleRelease
GRADLE_SUBSTAGE=verify_jvm
GRADLE_FAILURE=jvm_inventory
python3 tools/qa/verify-jvm-results.py app/build/test-results/testDebugUnitTest tools/qa/observed/JVM-TEST-INVENTORY.json >>"$LOG" 2>&1
GRADLE_FAILURE=not_applicable
PASSED_JVM=117
GRADLE_SUBSTAGE=runner_gradle
checked_gradle -p qa/standard-junit "${GFLAGS[@]}" :app:assembleRelease
GRADLE_SUBSTAGE=verify_apk_paths
GRADLE_FAILURE=missing_apk
APP_UNSIGNED="$PWD/app/build/outputs/apk/release/app-release-unsigned.apk"
TEST_UNSIGNED="$PWD/qa/standard-junit/app/build/outputs/apk/release/app-release-unsigned.apk"
[[ -s "$APP_UNSIGNED" && -s "$TEST_UNSIGNED" ]]
GRADLE_FAILURE=not_applicable
GRADLE_SUBSTAGE=complete
PHASE=sign_disposable
BT="$ANDROID_HOME/build-tools/36.0.0"
PASS=$(python3 -c 'import secrets;print(secrets.token_hex(24))')
export QA_KEY_PASS="$PASS"
"$JAVA_HOME/bin/keytool" -genkeypair -storetype PKCS12 -keyalg RSA -keysize 2048 -validity 2 -alias qa-disposable -dname 'CN=Ephemeral Synthetic QA' -keystore "$WORK/signing/qa.p12" -storepass:env QA_KEY_PASS -keypass:env QA_KEY_PASS >>"$LOG" 2>&1
for n in app test;do
 if [[ "$n" == app ]];then input="$APP_UNSIGNED";else input="$TEST_UNSIGNED";fi
 "$BT/zipalign" -P 16 -f 4 "$input" "$WORK/signing/$n-aligned.apk" >>"$LOG" 2>&1
 "$BT/apksigner" sign --ks "$WORK/signing/qa.p12" --ks-key-alias qa-disposable --ks-pass env:QA_KEY_PASS --key-pass env:QA_KEY_PASS --out "$WORK/signing/$n.apk" "$WORK/signing/$n-aligned.apk" >>"$LOG" 2>&1
 "$BT/zipalign" -c -P 16 4 "$WORK/signing/$n.apk" >>"$LOG" 2>&1
 "$BT/apksigner" verify --verbose --print-certs "$WORK/signing/$n.apk" >"$WORK/signing/$n-sign.txt" 2>&1
done
unset QA_KEY_PASS PASS
rm -f -- "$WORK/signing/qa.p12" "$WORK/signing/app-aligned.apk" "$WORK/signing/test-aligned.apk"
APP="$WORK/signing/app.apk";TEST="$WORK/signing/test.apk"
APP_SHA=$(sha256sum "$APP" | cut -d' ' -f1)
APP_SIGNER=$(sed -n 's/^Signer #1 certificate SHA-256 digest: //p' "$WORK/signing/app-sign.txt")
TEST_SIGNER=$(sed -n 's/^Signer #1 certificate SHA-256 digest: //p' "$WORK/signing/test-sign.txt")
[[ "$APP_SHA" =~ ^[0-9a-f]{64}$ && "$APP_SIGNER" =~ ^[0-9a-f]{64}$ && "$APP_SIGNER" == "$TEST_SIGNER" ]]
"$BT/aapt" dump badging "$APP" >"$WORK/app-badging.txt"
"$BT/aapt" dump badging "$TEST" >"$WORK/test-badging.txt"
"$BT/aapt" dump permissions "$APP" >"$WORK/app-permissions.txt"
grep -q "package: name='org.example.officeshell.office.qa' versionCode='9'" "$WORK/app-badging.txt"
grep -q "package: name='qa.officeshell.labqa.junit'" "$WORK/test-badging.txt"
if grep -Eq 'android.permission\.(INTERNET|ACCESS_NETWORK_STATE)' "$WORK/app-permissions.txt"; then exit 1; fi
python3 tools/qa/verify-apk-assets.py tools/qa/review-lock.json "$APP" >>"$LOG" 2>&1
# The exact APKs are already aligned/signed and verified; no further Gradle build.
# Remove only this run's generated build outputs/caches, never runner preinstalled SDKs.
cd "$WORK"
rm -rf "$WORK/source/app/build" "$WORK/source/qa/standard-junit/app/build" "$WORK/source/.gradle" "$WORK/source/qa/standard-junit/.gradle" "$WORK/gradle" "$WORK/tools/gradle"
# Retain fixture source and QA scripts; ensure the later readback/verification paths stay valid.
cd "$WORK/source"
PHASE=emulator_tools
space 7340032
install_phase emulator
EMULATOR="$ANDROID_HOME/emulator/emulator"
"$EMULATOR" -accel-check >"$WORK/accel.log" 2>&1
grep -qi 'KVM' "$WORK/accel.log"
PHASE=emulator_boot
[[ "$(awk '/^MemAvailable:/{print $2}' /proc/meminfo)" -ge 6291456 ]]
space 2097152
# Explicitly use reviewed API35 google_apis x86_64 archive; no Play account, no existing AVD.
export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
unset ANDROID_I_WANT_MY_TCG
printf 'no\n' | avdmanager create avd --force --name office-synthetic --package 'system-images;android-35;google_apis;x86_64' >>"$LOG" 2>&1
AVD_CONFIG="$ANDROID_AVD_HOME/office-synthetic.avd/config.ini"
test -f "$AVD_CONFIG"
grep -Fxq 'abi.type=x86_64' "$AVD_CONFIG"
grep -Fxq 'image.sysdir.1=system-images/android-35/google_apis/x86_64/' "$AVD_CONFIG"
grep -Fxq 'target=android-35' "$AVD_CONFIG"
# Calibrate only the fresh synthetic AVD, not a user device or a wm override.
PHASE=emulator_display_profile
DISPLAY_PROFILE=prepare_failed
python3 tools/qa/synthetic-avd-display.py prepare "$AVD_CONFIG" >>"$LOG" 2>&1
DISPLAY_PROFILE=prepared
PHASE=emulator_boot
"$EMULATOR" -avd office-synthetic -accel on -gpu swiftshader -no-window -no-audio -no-snapshot -wipe-data -no-boot-anim -port 5554 -memory 3072 >"$WORK/emulator.log" 2>&1 &
EMU_PID=$!
# Require hardware acceleration; no -accel off, no TCG, no software CPU fallback.
timeout 240 "$ADB" -s emulator-5554 wait-for-device >>"$LOG" 2>&1
deadline=$((SECONDS+240))
until [[ "$("$ADB" -s emulator-5554 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]];do
 kill -0 "$EMU_PID";((SECONDS<deadline));sleep 3
done
[[ "$("$ADB" -s emulator-5554 shell getprop ro.product.cpu.abi |tr -d '\r')" == x86_64 ]]
[[ "$("$ADB" -s emulator-5554 shell getprop ro.build.version.sdk |tr -d '\r')" == 35 ]]
ACCEL=1
PHASE=emulator_display_profile
DISPLAY_PROFILE=verify_failed
python3 tools/qa/synthetic-avd-display.py verify "$AVD_CONFIG" "$ADB" >>"$LOG" 2>&1
DISPLAY_PROFILE=verified
PHASE=emulator_postboot
# Bounded readiness, unlock, connectivity disable/readback and exact active WebView gate.
# Helper writes only a finite private stage/reason marker; raw outputs stay private.
python3 tools/qa/synthetic-avd-postboot.py "$ADB" "$WORK/webview.txt" "$WORK/postboot-status.txt" >>"$LOG" 2>&1
PHASE=install
"$ADB" -s emulator-5554 install "$APP" >>"$LOG" 2>&1
"$ADB" -s emulator-5554 install "$TEST" >>"$LOG" 2>&1
# Retain the exact 480-second time limit. Even a nonzero adb/timeout exit gets a
# bounded diagnostic parse before the failing return; no raw output leaves WORK.
# Only the already installed, exact synthetic QA packages on the disposable AVD.
# Finish previous instrumentation/activity processes before beginning independent SAF.
prepare_saf_group(){
 local pkg pids rc i absent state boot pid_err="$WORK/saf-pid-check.err"
 if ! state=$(timeout 10 "$ADB" -s emulator-5554 get-state 2>>"$LOG");then return 1;fi
 [[ "$state" == device ]] || return 1
 if ! boot=$(timeout 10 "$ADB" -s emulator-5554 shell getprop sys.boot_completed 2>>"$LOG" | tr -d '\r');then return 1;fi
 [[ "$boot" == 1 ]] || return 1
 for pkg in org.example.officeshell.office.qa qa.officeshell.labqa.junit;do
  timeout 20 "$ADB" -s emulator-5554 shell am force-stop "$pkg" >>"$LOG" 2>&1 || return 1
 done
 for pkg in org.example.officeshell.office.qa qa.officeshell.labqa.junit;do
  absent=0
  for ((i=0;i<10;i++));do
   rc=0;pids=$(timeout 5 "$ADB" -s emulator-5554 shell pidof "$pkg" 2>"$pid_err") || rc=$?
   # pidof no match is exit 1, empty output AND empty stderr. ADB loss must not masquerade as absence.
   if [[ "$rc" == 1 && -z "$pids" && ! -s "$pid_err" ]];then absent=1;break;fi
   [[ "$rc" == 0 && ! -s "$pid_err" && "$pids" =~ ^[0-9]+([[:space:]][0-9]+)*[[:space:]]*$ ]] || return 1
   sleep 1
  done
  [[ "$absent" == 1 ]] || return 1
 done
 if ! state=$(timeout 10 "$ADB" -s emulator-5554 get-state 2>>"$LOG");then return 1;fi
 [[ "$state" == device ]] || return 1
 # SAF itself establishes nonce-bound control prefix after target instrumentation starts.
 return 0
}
run_runtime(){
 local kind="$1" klass="$2" total="$3" command_rc=0 parser_rc=0 passed=0
 local raw="$WORK/$kind-test.txt" summary="$WORK/$kind-summary.json"
 local native_args=() fixture_args=()
 if [[ "$kind" == saf ]];then fixture_args=(-e expectedFixtureSha "$ORIGINAL_SHA");fi
 if [[ "$kind" == docx ]];then DOCX_COMMAND=running;DOCX_PARSER=pending;else SAF_COMMAND=running;SAF_PARSER=pending;fi
 timeout 480 "$ADB" -s emulator-5554 shell am instrument -w -r -e class "$klass" -e expectedSha "$APP_SHA" -e expectedSignerSha "$APP_SIGNER" "${fixture_args[@]}" qa.officeshell.labqa.junit/androidx.test.runner.AndroidJUnitRunner >"$raw" 2>&1 || command_rc=$?
 local command_label=OK
 if [[ "$command_rc" == 124 ]];then command_label=TIMEOUT;elif [[ "$command_rc" != 0 ]];then command_label=ADB_COMMAND_EXIT;fi
 if [[ "$kind" == docx ]];then DOCX_COMMAND="$command_label";else SAF_COMMAND="$command_label";fi
 if [[ "$kind" == docx ]];then
  # Optional existing native fixed breadcrumbs, never a pass gate or public raw log.
  if timeout 15 "$ADB" -s emulator-5554 logcat -d -v threadtime -s 'OfflineOfficeWeb:I' '*:S' >"$WORK/docx-native.txt" 2>&1;then
   native_args=("$WORK/docx-native.txt")
  fi
 fi
 python3 tools/qa/verify-instrumentation.py diagnose "$raw" "$total" "$klass" "$command_rc" "$summary" "${native_args[@]}" >>"$LOG" 2>&1 || parser_rc=$?
 # AX capture checks the verified DOCX summary for an eligible terminal edit case.
 # Diagnostic output can neither alter parser_rc nor upgrade the actual test gate.
 if [[ "$kind" == docx ]];then
  python3 tools/qa/capture-ax-diagnostic.py capture "$summary" "$ADB" "$WORK/docx-ax-summary.json" >>"$LOG" 2>&1 || true
  python3 tools/qa/capture-marker-diagnostic.py capture "$summary" "$ADB" "$WORK/docx-marker-summary.json" >>"$LOG" 2>&1 || true
 fi
 if ! passed=$(python3 tools/qa/verify-instrumentation.py count "$summary" "$klass" 2>/dev/null);then passed=0;parser_rc=1;fi
 if [[ "$kind" == docx ]];then
  case "$passed" in 0|1|2|3)PASSED_DOCX="$passed";;*)PASSED_DOCX=0;parser_rc=1;;esac
 else
  case "$passed" in 0|1|2|3|4|5|6)PASSED_SAF="$passed";;*)PASSED_SAF=0;parser_rc=1;;esac
 fi
 local parser_label=PASS
 if [[ "$parser_rc" != 0 ]];then parser_label=REFUSED;fi
 if [[ "$kind" == docx ]];then DOCX_PARSER="$parser_label";else SAF_PARSER="$parser_label";fi
 if [[ "$command_rc" != 0 ]];then return "$command_rc";fi
 return "$parser_rc"
}
PHASE=visible_docx
DOCX_RC=0
if run_runtime docx qa.officeshell.labqa.DocxSmokeTest 3;then
 [[ "$PASSED_DOCX" == 3 ]]
 PHASE=independent_export
 "$ADB" -s emulator-5554 pull /sdcard/Android/data/org.example.officeshell.office.qa/files/qa-junit-results/edited-output.docx "$WORK/edited-output.docx" >>"$LOG" 2>&1
 [[ "$(sha256sum "$FIXTURE" |cut -d' ' -f1)" == "$ORIGINAL_SHA" ]]
 "$PY" tools/qa/verify-docx-export.py "$FIXTURE" "$WORK/edited-output.docx" >>"$LOG" 2>&1
 PASSED_INDEPENDENT=1
else
 DOCX_RC=$?
 # Only a precise terminal UI failure with verified prior identity/launch/source proof
 # may expose the independent SAF gate. All transport, parser, grant and integrity failures stop.
 [[ "$DOCX_RC" == 1 && "$DOCX_COMMAND" == OK && "$DOCX_PARSER" == REFUSED ]] || exit "$DOCX_RC"
 python3 tools/qa/allow-saf-after-docx.py "$WORK/docx-test.txt" "$WORK/docx-summary.json" >>"$LOG" 2>&1 || exit "$DOCX_RC"
 [[ "$(sha256sum "$FIXTURE" |cut -d' ' -f1)" == "$ORIGINAL_SHA" ]] || exit "$DOCX_RC"
fi
PHASE=saf_initialization
prepare_saf_group
PHASE=saf_faults
run_runtime saf qa.officeshell.labqa.SafFaultTest 6
[[ "$PASSED_SAF" == 6 ]]
if [[ "$DOCX_RC" != 0 ]];then
 PHASE=docx_failure_saf_completed
 exit "$DOCX_RC"
fi
PHASE=complete
[[ "$PASSED_DOCX" == 3 && "$PASSED_INDEPENDENT" == 1 && "$PASSED_SAF" == 6 ]]
STATUS=PASS
