#!/usr/bin/env bash
# Separate manual-only native synthetic QA. No publication, upload, source mutation or non-synthetic device.
set -euo pipefail
umask 077
export PYTHONDONTWRITEBYTECODE=1
HERE="$(cd -- "$(dirname -- "$0")" && pwd)"
ROOT="$(cd "$HERE/../.." && pwd)"
COMMIT="${1:?reviewed 40-character commit required}"
ACK="${2:?explicit acknowledgment required}"
LOCK_SHA="${3:?reviewed lock SHA256 required}"
COHORT="${4:?exact native cohort required}"
[[ $# == 4 ]]
case "$COHORT" in
 NOTEBOOK) NATIVE_CLASS=qa.officeshell.labqa.NotebookUiTest;NATIVE_TOTAL=2;NATIVE_CAP=600;;
 FORMAT) NATIVE_CLASS=qa.officeshell.labqa.EpubPdfUiTest;NATIVE_TOTAL=5;NATIVE_CAP=900;;
 XLSX) NATIVE_CLASS=qa.officeshell.labqa.XlsxUiTest;NATIVE_TOTAL=1;NATIVE_CAP=900;;
 XLSX_STRUCTURAL) NATIVE_CLASS=qa.officeshell.labqa.XlsxStructuralSuite;NATIVE_TOTAL=2;NATIVE_CAP=900;;
 NOTEBOOK_GEOMETRY) NATIVE_CLASS=qa.officeshell.labqa.NotebookGeometryUiTest;NATIVE_TOTAL=2;NATIVE_CAP=900;;
 EPUB_IMAGE) NATIVE_CLASS=qa.officeshell.labqa.EpubImageUiTest;NATIVE_TOTAL=2;NATIVE_CAP=900;;
 *) exit 2;;
esac
PHASE=review
STATUS=BLOCKED
WORK=""
EMU_PID=""
ADB=""
PASSED_JVM=0
PASSED_NATIVE=0
NATIVE_INDEPENDENT=not_run
NOTEBOOK_CANVAS_RESOURCE=not_run
ACCEL=0
DISPLAY_PROFILE=not_run
GRADLE_SUBSTAGE=not_applicable
GRADLE_FAILURE=not_applicable
NATIVE_COMMAND=not_run
NATIVE_PARSER=not_run
# Optional private stage marker. Standalone invocation has no side effect if unset.
deck_mark() {
 if [[ -n "${OFFICE_DECK_QA_STAGE_FILE:-}" ]];then
  [[ -f "$OFFICE_DECK_QA_STAGE_FILE" && ! -L "$OFFICE_DECK_QA_STAGE_FILE" ]]
  printf '%s\n' "$1" > "$OFFICE_DECK_QA_STAGE_FILE"
 fi
 if declare -F qa_substage >/dev/null;then qa_substage deck "$1";fi
}
SUMMARY_PATH="${GITHUB_STEP_SUMMARY:-}"
exec 3>&1
# Fixed, trusted shell checkpoints survive loss of the final summary. No command
# output, paths, timestamps, arguments, or untrusted marker-file content is printed.
CHECKPOINT_PHASE=""
CHECKPOINT_DOMAIN=""
CHECKPOINT_STAGE=""
CHECKPOINT_SIGNAL=""
qa_allowed(){
 [[ $# == 2 ]] || return 1
 case "$1:$2" in
  phase:review|phase:kvm_preflight|phase:provider_sdk_license|phase:source_copy|phase:verified_web_tools|phase:fixture_generation|phase:web_asset_build|phase:deckcraft_build|phase:pdf_build|phase:stage_assets|phase:android_build_tools|phase:gradle_build|phase:sign_disposable|phase:emulator_tools|phase:emulator_boot|phase:emulator_display_profile|phase:emulator_postboot|phase:install|phase:native_runtime|phase:native_independent_export|phase:complete) return 0;;
  gradle:disk_before_gradle|gradle:app_gradle|gradle:verify_jvm|gradle:runner_gradle|gradle:verify_apk_paths|gradle:complete) return 0;;
  deck:deck_space|deck:tool_install|deck:prepare_launch|deck:build_launch|deck:asset_checksum|deck:stage_copy|deck:asset_lock_verify|deck:deck_cleanup|deck:complete) return 0;;
  fixture:venv|fixture:pip_install|fixture:generate|fixture:verify|fixture:native_generate|fixture:native_verify) return 0;;
  web:candidate_build|web:candidate_verify|web:candidate_lock|web:candidate_stage) return 0;;
  pdf:prepare_dependencies|pdf:native_build|pdf:native_checksum|pdf:native_lock) return 0;;
  sign:keygen|sign:sign_pair|sign:verify_packaging|sign:native_fixture_assets|sign:notebook_canvas_resource) return 0;;
  boot:avd_create|boot:guest_launch|boot:wait_device|boot:boot_poll|boot:identity) return 0;;
  install:app_install|install:test_install|export:pull|export:verify) return 0;;
  *) return 1;;
 esac
}
qa_emit(){
 [[ $# == 4 ]] && qa_allowed "$1" "$2" || return 0
 case "$3:$4" in
  enter:pending|leave:transition|result_ready:zero|exit:not_verified|exit:failed|exit:rc124|exit:rc137|exit:rc130|exit:rc143|exit:cancel_int|exit:cancel_term)
   # fd3 is the existing preserved public channel. A failed diagnostic write
   # must not change test acceptance, process exit, or cancellation semantics.
   printf 'QA_CHECKPOINT1 domain=%s stage=%s event=%s rc=%s\n' "$1" "$2" "$3" "$4" 2>/dev/null >&3 || true;;
 esac
}
qa_close_substage(){
 if [[ -n "$CHECKPOINT_DOMAIN" ]];then
  qa_emit "$CHECKPOINT_DOMAIN" "$CHECKPOINT_STAGE" leave transition
  CHECKPOINT_DOMAIN="";CHECKPOINT_STAGE=""
 fi
}
qa_phase(){
 [[ $# == 1 ]] && qa_allowed phase "$1" || return 0
 # Explicit normal/independent-continuation path; a malformed transition is
 # ignored, never used to override actual PHASE or the release gate.
 case "$CHECKPOINT_PHASE:$1" in
  :review|review:kvm_preflight|kvm_preflight:provider_sdk_license|provider_sdk_license:source_copy|source_copy:verified_web_tools|verified_web_tools:fixture_generation|fixture_generation:web_asset_build|web_asset_build:deckcraft_build|deckcraft_build:pdf_build|pdf_build:stage_assets|stage_assets:android_build_tools|android_build_tools:gradle_build|gradle_build:sign_disposable|sign_disposable:emulator_tools|emulator_tools:emulator_boot|emulator_boot:emulator_display_profile|emulator_display_profile:emulator_boot|emulator_display_profile:emulator_postboot|emulator_postboot:install|install:native_runtime|native_runtime:native_independent_export|native_runtime:complete|native_independent_export:complete) ;;
  *) return 0;;
 esac
 qa_close_substage
 if [[ -n "$CHECKPOINT_PHASE" ]];then qa_emit phase "$CHECKPOINT_PHASE" leave transition;fi
 CHECKPOINT_PHASE="$1"
 qa_emit phase "$CHECKPOINT_PHASE" enter pending
}
qa_substage(){
 [[ $# == 2 ]] && qa_allowed "$1" "$2" || return 0
 case "$CHECKPOINT_PHASE:$1" in
  gradle_build:gradle|deckcraft_build:deck|fixture_generation:fixture|web_asset_build:web|pdf_build:pdf|sign_disposable:sign|emulator_boot:boot|install:install|native_independent_export:export) ;;
  *) return 0;;
 esac
 if [[ "$CHECKPOINT_DOMAIN" == "$1" && "$CHECKPOINT_STAGE" == "$2" ]];then return 0;fi
 qa_close_substage
 CHECKPOINT_DOMAIN="$1";CHECKPOINT_STAGE="$2"
 qa_emit "$CHECKPOINT_DOMAIN" "$CHECKPOINT_STAGE" enter pending
}
qa_terminal(){
 [[ $# == 1 && -n "$CHECKPOINT_PHASE" ]] || return 0
 local event=exit bucket=failed
 case "$1" in
  0) if [[ "$STATUS" == PASS ]];then event=result_ready;bucket=zero;else bucket=not_verified;fi;;
  # Numeric child exit codes can coincide with timeout/signal status.
  124) bucket=rc124;;
  137) bucket=rc137;;
  130) if [[ "$CHECKPOINT_SIGNAL" == int ]];then bucket=cancel_int;else bucket=rc130;fi;;
  143) if [[ "$CHECKPOINT_SIGNAL" == term ]];then bucket=cancel_term;else bucket=rc143;fi;;
 esac
 if [[ -n "$CHECKPOINT_DOMAIN" ]];then qa_emit "$CHECKPOINT_DOMAIN" "$CHECKPOINT_STAGE" "$event" "$bucket";fi
 qa_emit phase "$CHECKPOINT_PHASE" "$event" "$bucket"
}
finish(){
 local rc=$?
 trap - EXIT
 if declare -F qa_terminal >/dev/null;then qa_terminal "$rc";fi
 local deck_stage=not_applicable marker="" gradle_stage=not_applicable gradle_category=not_applicable
 local gradle_detail="- Gradle verification detail: not_applicable"
 local runtime_native="- Native runner diagnostics: $NATIVE_COMMAND / $NATIVE_PARSER"
 local postboot="- Synthetic postboot: not_run"
 # Only existing schema-checked enum summary is public, never raw native logs.
 if [[ -n "$WORK" && -f "$WORK/native-summary.json" && ! -L "$WORK/native-summary.json" ]];then
  local parser_script=verify-instrumentation.py
  if [[ "$COHORT" == EPUB_IMAGE ]];then parser_script=verify-epub-image-instrumentation.py;fi
  if [[ "$COHORT" == XLSX_STRUCTURAL ]];then parser_script=verify-xlsx-structural-instrumentation.py;fi
  runtime_native=$(timeout -k 1 5 python3 "$HERE/$parser_script" report "$WORK/native-summary.json" "$NATIVE_CLASS" 3>&- 2>/dev/null || printf '%s' "- Native runner diagnostics: $NATIVE_COMMAND / $NATIVE_PARSER / unavailable")
 fi
 # Optional failure-only XLSX diagnostic. The helper validates the exact
 # original failed summary and prints finite enums only; absence is not a gate.
 if [[ "$COHORT" == XLSX && -n "$WORK" && "$NATIVE_COMMAND" == OK && "$NATIVE_PARSER" == REFUSED ]];then
  local breadcrumb=""
  if breadcrumb=$(timeout -k 1 5 python3 "$HERE/capture-xlsx-ready-breadcrumb.py" report "$WORK" 3>&- 2>/dev/null);then
   runtime_native+=$'\n'"$breadcrumb"
  fi
 fi
 if [[ -n "$WORK" && ( -e "$WORK/postboot-status.txt" || -L "$WORK/postboot-status.txt" ) ]];then
  postboot=$(timeout -k 1 5 python3 "$HERE/report-postboot-status.py" "$WORK/postboot-status.txt" "$WORK/postboot-provenance.txt" 3>&- 2>/dev/null || printf '%s' "- Synthetic postboot: unavailable")
 elif [[ "$PHASE" == emulator_postboot ]];then
  postboot="- Synthetic postboot: unavailable"
 fi
 if [[ "$PHASE" == gradle_build ]];then
  case "$GRADLE_SUBSTAGE" in disk_before_gradle|app_gradle|verify_jvm|runner_gradle|verify_apk_paths|complete) gradle_stage="$GRADLE_SUBSTAGE";;esac
  case "$GRADLE_FAILURE" in insufficient_disk|dependency_verification|dependency_resolution|graph_mismatch|sdk_configuration|daemon_failure|task_failure|unknown|jvm_inventory|missing_apk|not_applicable) gradle_category="$GRADLE_FAILURE";;esac
  if [[ "$gradle_category" == dependency_verification && ( "$gradle_stage" == app_gradle || "$gradle_stage" == runner_gradle ) ]];then
   gradle_detail=$(timeout -k 1 5 python3 "$HERE/classify-gradle-failure.py" detail "$WORK/gradle-command.log" "$gradle_stage" 3>&- 2>/dev/null || printf '%s' "- Gradle verification detail: unavailable")
  fi
 fi
 # Read a bounded private marker before cleanup. Never allow arbitrary stage data in public output.
 if [[ "$PHASE" == deckcraft_build ]];then
  deck_stage=unavailable
  if [[ -n "${OFFICE_DECK_QA_STAGE_FILE:-}" && -f "$OFFICE_DECK_QA_STAGE_FILE" && ! -L "$OFFICE_DECK_QA_STAGE_FILE" ]];then
   if [[ "$(timeout -k 1 3 stat -c %s -- "$OFFICE_DECK_QA_STAGE_FILE" 3>&- 2>/dev/null || echo 999)" -le 64 ]];then
    marker=$(timeout -k 1 3 head -c 64 -- "$OFFICE_DECK_QA_STAGE_FILE" 3>&- 2>/dev/null || true)
    case "$marker" in
      deck_space|tool_install|prepare_launch|source_deckcraft_checkout|source_craftbridge_checkout|source_fonts_checkout|source_lock_compare|notice_prefetch|cargo_fetch|cargo_cache_verify|resolver_archive|resolver_online_tree|resolver_offline_tree|resolver_cache_verify|resolver_cleanup|npm_archives_fetch|npm_archives_verify|prepare_complete|build_launch|build_inputs_verify|build_source_archive|build_restrict_patch|cargo_tree|font_inputs_verify|cargo_build|wasm_bindgen|wasm_opt|worker_source|worker_bundle|worker_inputs_verify|wrapper_patch|notices_collect|stage_manifests|build_complete|asset_checksum|stage_copy|asset_lock_verify|deck_cleanup|complete)
        deck_stage="$marker";;
    esac
   fi
  fi
 fi
 # Construct the sanitized result before cleanup, but mark it provisional.
 # The original terminal report is emitted ONLY after cleanup.
 local display_profile=not_run original_rc="$rc" cleanup=not_needed summary_delivery=not_requested report
 case "${DISPLAY_PROFILE:-not_run}" in not_run|prepare_failed|prepared|verify_failed|verified)display_profile="${DISPLAY_PROFILE:-not_run}";;esac
 format_report(){
  local heading="$1" status_label="$2" exit_label="$3"
  printf '## %s\n\n- %s: %s\n- Cohort: %s\n- Stage: %s\n- DeckCraft substage: %s\n- Gradle substage: %s\n- Gradle failure category: %s\n%s\n- %s: %s\n- Hardware acceleration verified: %s\n- Synthetic display profile: %s\n%s\n- Public JVM tests passed: %s / 172 (2 browser-fixture tests outside scope)\n- Native trace-verified tests: %s / %s\n- Independent synthetic package verification: %s\n%s\n- DOCX and SAF baseline: not run in this separate lane\n' "$heading" "$status_label" "$STATUS" "$COHORT" "$PHASE" "$deck_stage" "$gradle_stage" "$gradle_category" "$gradle_detail" "$exit_label" "$rc" "$ACCEL" "$display_profile" "$postboot" "$PASSED_JVM" "$PASSED_NATIVE" "$NATIVE_TOTAL" "$NATIVE_INDEPENDENT" "$runtime_native"
  if [[ "$COHORT" == NOTEBOOK_GEOMETRY ]];then
   case "$NOTEBOOK_CANVAS_RESOURCE" in not_run|refused|verified) printf '%s\n' "- Notebook canvas resource preflight: $NOTEBOOK_CANVAS_RESOURCE";; *) printf '%s\n' "- Notebook canvas resource preflight: unavailable";; esac
  fi
  if [[ "$1" == "Native synthetic Android QA" ]];then
   printf '%s\n' "- Pre-cleanup test exit status: $original_rc" "- Cleanup: $cleanup" "- Summary write: $summary_delivery"
  else
   printf '%s\n' '- Cleanup pending; this is not a terminal job result.'
  fi
  printf '\nNo release or physical-device performance claim.\n'
 }
 report=$(format_report 'Provisional QA results (cleanup pending)' 'Provisional result' 'Provisional test exit status')
 printf '%s\n' "$report" 2>/dev/null >&3 || true
 printf 'QA_CLEANUP1 event=enter state=pending\n' 2>/dev/null >&3 || true
 # Never signal an arbitrary PID. Only the exact recorded live Bash background
 # job can receive local signals; a completed job cannot match -pr/-ps.
 owned_active(){
  [[ "$EMU_PID" =~ ^[1-9][0-9]*$ ]] || return 1
  local id
  for id in $(jobs -pr) $(jobs -ps);do
   if [[ "$id" == "$EMU_PID" ]];then return 0;fi
  done
  return 1
 }
 owned_recorded(){
  [[ "$EMU_PID" =~ ^[1-9][0-9]*$ ]] || return 1
  local id
  for id in $(jobs -p);do
   if [[ "$id" == "$EMU_PID" ]];then return 0;fi
  done
  return 1
 }
 if [[ -n "$EMU_PID" ]];then
  cleanup=complete
  if owned_active;then
   # Graceful guest kill only after prior exact display/identity verification
   # AND a fresh exact bounded console-name read from the same serial.
   if [[ "$ACCEL" == 1 && "$display_profile" == verified && -n "$ADB" ]];then
    local name=""
    if name=$(if timeout -k 1 4 "$ADB" -s emulator-5554 emu avd name 3>&- 2>/dev/null | head -c 129 3>&-;then printf '\036';else exit 1;fi);then
     if [[ "$name" == $'office-synthetic\nOK\n\036' || "$name" == $'office-synthetic\r\nOK\r\n\036' || "$name" == $'office-synthetic\nOK\036' || "$name" == $'office-synthetic\r\nOK\036' ]] && owned_active;then
      timeout -k 2 5 "$ADB" -s emulator-5554 emu kill 3>&- >/dev/null 2>&1 || true
     fi
    fi
   fi
   if owned_active;then kill -TERM "$EMU_PID" 2>/dev/null || true;fi
   local n
   for ((n=0;n<5;n++));do
    owned_active || break
    sleep 1 3>&- || true
   done
   if owned_active;then kill -KILL "$EMU_PID" 2>/dev/null || true;fi
   for ((n=0;n<2;n++));do
    owned_active || break
    sleep 1 3>&- || true
   done
  fi
  # wait is safe only when the exact job is no longer active. Do not wait on a
  # live/stopped child, and do not signal or wait on an unowned numeric PID.
  if owned_active;then
   cleanup=incomplete
  elif owned_recorded;then
   wait "$EMU_PID" 3>&- 2>/dev/null || true
  elif [[ ! "$EMU_PID" =~ ^[1-9][0-9]*$ ]] || kill -0 "$EMU_PID" 2>/dev/null;then
   cleanup=incomplete
  fi
 fi
 if [[ -n "$WORK" ]];then
  if [[ "$cleanup" == not_needed ]];then cleanup=complete;fi
  if [[ -L "$WORK" ]];then
   cleanup=incomplete
  elif [[ -d "$WORK" ]];then
   if ! timeout -k 2 20 rm -rf -- "$WORK" 3>&- >/dev/null 2>&1;then cleanup=incomplete;fi
   if [[ -e "$WORK" || -L "$WORK" ]];then cleanup=incomplete;fi
  elif [[ -e "$WORK" ]];then cleanup=incomplete
  fi
 fi
 case "$cleanup" in complete|incomplete|not_needed)
  printf 'QA_CLEANUP1 event=leave state=%s\n' "$cleanup" 2>/dev/null >&3 || true;;
 esac
 # Never upgrade a failed gate. If tests returned zero but cleanup could not
 # be verified, refuse overall success while preserving the original counters.
 if [[ "$cleanup" == incomplete && "$rc" == 0 ]];then STATUS=CLEANUP_INCOMPLETE;rc=1;fi
 # Attempt the summary file before definitive public stdout. A refused
 # summary must not leave a terminal PASS/0 line on the preserved channel.
 if [[ -n "$SUMMARY_PATH" ]];then summary_delivery=complete;fi
 report=$(format_report 'Native synthetic Android QA' 'Outcome' 'Exit status')
 if [[ -n "$SUMMARY_PATH" ]];then
  if ! printf '%s\n' "$report" 2>/dev/null >> "$SUMMARY_PATH";then
   summary_delivery=unavailable
   if [[ "$rc" == 0 ]];then STATUS=REPORT_INCOMPLETE;rc=1;fi
   report=$(format_report 'Native synthetic Android QA' 'Outcome' 'Exit status')
  fi
 fi
 # If stdout itself is unavailable after writing the summary, the process exit
 # remains authoritative; two independent output sinks cannot be atomic.
 if ! printf '%s\n' "$report" 2>/dev/null >&3;then if [[ "$rc" == 0 ]];then rc=1;fi;fi
 exit "$rc"
}
trap finish EXIT
trap 'CHECKPOINT_SIGNAL=int;exit 130' INT
trap 'CHECKPOINT_SIGNAL=term;exit 143' TERM
source "$HERE/qa-work-deadline.sh"
qa_work_start
qa_phase review
# Several pinned synthetic verification scripts use assertions; never run optimized.
[[ "${PYTHONOPTIMIZE:-0}" == 0 ]]
# This script only executes on the specified standard public runner, after a manual dispatch.
# Local reviewers may run preflight.py and the static tests without creating a VM.
[[ "${GITHUB_ACTIONS:-}" == true && "${GITHUB_EVENT_NAME:-}" == workflow_dispatch && "${GITHUB_REPOSITORY:-}" == leo-bit5567/Offline-Office && "${GITHUB_REF:-}" == refs/heads/qa/native-runtime && "${GITHUB_WORKFLOW_REF:-}" == leo-bit5567/Offline-Office/.github/workflows/native-synthetic-qa.yml@refs/heads/qa/native-runtime && "${GITHUB_SHA:-}" == "$COMMIT" && "${RUNNER_OS:-}" == Linux && "${RUNNER_ARCH:-}" == X64 ]]
python3 - "$GITHUB_EVENT_PATH" "$COMMIT" "$LOCK_SHA" "$ACK" "$COHORT" 3>&- <<'PY'
import json,sys
try:
    with open(sys.argv[1]) as f:e=json.load(f)
    expected={'reviewed_commit':sys.argv[2],'review_lock_sha256':sys.argv[3],'acknowledgment':sys.argv[4],'cohort':sys.argv[5]}
    if e['repository']['private'] is not False or e.get('inputs')!=expected:raise ValueError()
except (OSError,ValueError,TypeError,KeyError):raise SystemExit('Native dispatch identity refused')
PY
[[ "$ACK" == SYNTHETIC-QA-ONLY-FREE-RUNNER && "$COMMIT" =~ ^[0-9a-f]{40}$ && "$LOCK_SHA" =~ ^[0-9a-f]{64}$ ]]
# Missing review lock, missing reviewed sources, or pending DeckCraft/SAF/a11y integration stops here.
qa_bounded 60 python3 "$HERE/preflight.py" review "$ROOT" "$COMMIT" "$ACK" "$LOCK_SHA"
qa_bounded 60 python3 "$HERE/verify-native-lane-source.py" "$ROOT"
PHASE=kvm_preflight
qa_phase kvm_preflight
[[ "$(uname -m 3>&-)" == x86_64 && -c /dev/kvm ]]
# Avoid attempting a large build on insufficient standard-host disk. Never select a paid runner.
# Stage-specific conservative free-space floors (KiB), not promises of peak fit.
[[ "$(df -Pk "${RUNNER_TEMP:?}" 3>&- | awk 'NR==2{print $4}' 3>&-)" -ge 10485760 ]]
[[ "$(awk '/^MemAvailable:/{print $2}' /proc/meminfo 3>&-)" -ge 8388608 ]]
[[ "$(nproc 3>&-)" -ge 4 ]]
# Runner is disposable. Grant only the current runner group access, not all users.
sudo chgrp "$(id -gn 3>&-)" /dev/kvm 3>&- >/dev/null 2>&1 && sudo chmod g+rw /dev/kvm 3>&- >/dev/null 2>&1
[[ -r /dev/kvm && -w /dev/kvm ]]
PHASE=provider_sdk_license
qa_phase provider_sdk_license
qa_bounded 60 python3 "$HERE/check-provider-sdk-licenses.py" "${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}"
PROVIDER_SDK="${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}"
WORK=$(mktemp -d "${RUNNER_TEMP:?}/offline-office-qa.XXXXXXXX" 3>&-)
LOG="$WORK/build.log"
# All subsequent commands, including shell error messages, are private scratch only.
exec >>"$LOG" 2>&1
# No raw logs are sent to Actions logs. All subprocesses are bounded by job timeout; explicit
# emulator boot and instrumentation timeouts below. Use a fresh source copy and tool homes.
STATUS=FAILED
PHASE=source_copy
qa_phase source_copy
mkdir "$WORK/source" "$WORK/home" "$WORK/gradle" "$WORK/android-home" "$WORK/avd" "$WORK/downloads" "$WORK/signing" 3>&-
{ qa_bounded 60 git -C "$ROOT" archive "$COMMIT" | qa_bounded 60 tar -xf - -C "$WORK/source"; } >>"$LOG" 2>&1
cd "$WORK/source"
qa_bounded 60 python3 tools/qa/preflight.py copy "$PWD" >>"$LOG" 2>&1
export HOME="$WORK/home" GRADLE_USER_HOME="$WORK/gradle" ANDROID_USER_HOME="$WORK/android-home" ANDROID_AVD_HOME="$WORK/avd"
export XDG_CACHE_HOME="$WORK/home/.cache" CARGO_HOME="$WORK/home/.cargo"
unset GITHUB_TOKEN GH_TOKEN GOOGLE_APPLICATION_CREDENTIALS AWS_ACCESS_KEY_ID AWS_SECRET_ACCESS_KEY AWS_SESSION_TOKEN
unset ACTIONS_RUNTIME_TOKEN ACTIONS_ID_TOKEN_REQUEST_TOKEN ACTIONS_ID_TOKEN_REQUEST_URL GITHUB_STEP_SUMMARY GITHUB_ENV GITHUB_OUTPUT GITHUB_PATH
export GIT_TERMINAL_PROMPT=0
space(){ [[ "$(df -Pk "$WORK" 3>&- | awk 'NR==2{print $4}' 3>&-)" -ge "$1" ]]; }
install_phase(){
 qa_bounded 1800 python3 tools/qa/install-tools.py tools/qa/review-lock.json "$WORK/tools" "$1" >>"$LOG" 2>&1
}
PHASE=verified_web_tools
qa_phase verified_web_tools
space 9437184
install_phase web
export PATH="$WORK/tools/node/bin:$PATH"
PHASE=fixture_generation
qa_phase fixture_generation
qa_substage fixture venv
qa_bounded 120 python3 -m venv "$WORK/fixture-env" >>"$LOG" 2>&1
PY="$WORK/fixture-env/bin/python"
qa_substage fixture pip_install
qa_bounded 300 "$PY" -m pip --isolated install --disable-pip-version-check --require-hashes --only-binary=:all: -r tools/qa/fixture-wheel-lock.txt >>"$LOG" 2>&1
qa_substage fixture generate
qa_bounded 180 "$PY" tools/generate_regression_fixtures.py --root "$PWD" >>"$LOG" 2>&1
qa_substage fixture verify
qa_bounded 120 "$PY" tools/verify_regression_fixtures.py --root "$PWD" >>"$LOG" 2>&1
FIXTURE="$PWD/qa/standard-junit/app/src/main/assets/office-rich.docx"
ORIGINAL_SHA=$(sha256sum "$FIXTURE" 3>&- | cut -d' ' -f1 3>&-)
[[ "$ORIGINAL_SHA" == 6ddfdcd0bf94b4ba8a5f39d6f5f8abe57c056f16b6752dde23604323dbf0adbf ]]
NATIVE_FIXTURES="$PWD/qa/standard-junit/app/src/main/assets/format-fixtures"
XLSX_FIXTURES="$PWD/qa/standard-junit/app/src/main/assets/xlsx-fixtures"
EP_IMAGE_FIXTURES="$PWD/qa/standard-junit/app/src/main/assets/epub-image-fixtures"
[[ ! -e "$EP_IMAGE_FIXTURES" && ! -L "$EP_IMAGE_FIXTURES" ]]
[[ ! -e "$NATIVE_FIXTURES" && ! -L "$NATIVE_FIXTURES" && ! -e "$XLSX_FIXTURES" && ! -L "$XLSX_FIXTURES" ]]
if [[ "$COHORT" == XLSX || "$COHORT" == XLSX_STRUCTURAL ]];then
 qa_substage fixture native_generate
 qa_bounded 120 "$PY" tools/qa/prepare-xlsx-fixture.py app/src/test/resources/complex.xlsx "$XLSX_FIXTURES" >>"$LOG" 2>&1
 qa_substage fixture native_verify
 qa_bounded 60 python3 tools/qa/verify-native-runner-assets.py xlsx-fixture "$XLSX_FIXTURES" >>"$LOG" 2>&1
elif [[ "$COHORT" == EPUB_IMAGE ]];then
 qa_substage fixture native_generate
 qa_bounded 120 "$PY" host-test/EpubImageAndroidGate.py prepare app/src/test/resources/book.epub "$EP_IMAGE_FIXTURES" >>"$LOG" 2>&1
 qa_substage fixture native_verify
 qa_bounded 60 python3 tools/qa/verify-native-runner-assets.py epub-image-fixture "$EP_IMAGE_FIXTURES" >>"$LOG" 2>&1
 # Keep the host checker separate from the large build downloads removed later.
 mkdir "$WORK/epubcheck" 3>&-
 qa_bounded 120 python3 tools/qa/fetch-epubcheck-qa.py "$WORK/epubcheck/epubcheck-5.4.0.zip" >>"$LOG" 2>&1
else
 qa_substage fixture native_generate
 qa_bounded 120 "$PY" tools/qa/generate-epub-pdf-fixtures.py app/src/test/resources/book.epub "$NATIVE_FIXTURES" >>"$LOG" 2>&1
 qa_substage fixture native_verify
 qa_bounded 60 "$PY" tools/qa/verify-native-format-fixtures.py "$NATIVE_FIXTURES" >>"$LOG" 2>&1
fi
PHASE=web_asset_build
qa_phase web_asset_build
mkdir "$WORK/web-build" 3>&-
qa_substage web candidate_build
qa_bounded 1200 bash tools/web-assets/candidate/build-candidate.sh "$WORK/web-build" >>"$LOG" 2>&1
qa_substage web candidate_verify
qa_bounded 120 python3 tools/web-assets/candidate/verify-candidate.py verify "$WORK/web-build/candidate-assets" >>"$LOG" 2>&1
qa_substage web candidate_lock
qa_bounded 120 python3 tools/qa/preflight.py outputs tools/qa/review-lock.json web "$WORK/web-build/candidate-assets" >>"$LOG" 2>&1
# Candidate-specific stage contains the 68 reviewed web files, not historical DOCX.
qa_substage web candidate_stage
mkdir "$WORK/web-stage" 3>&-; qa_bounded 120 cp -a "$WORK/web-build/candidate-assets/." "$WORK/web-stage/"
qa_bounded 120 rm -rf "$WORK/web-build"
PHASE=deckcraft_build
qa_phase deckcraft_build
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
qa_bounded 1200 bash tools/qa/prepare-deckcraft.sh "$WORK/deck-deps" >>"$LOG" 2>&1
export DECKCRAFT_SRC="$WORK/deck-deps/deckcraft" CRAFTBRIDGE_SRC="$WORK/deck-deps/craftbridge" CRAFT_FONTS_DIR="$WORK/deck-deps/craft-fonts"
export FFLATE_TGZ="$WORK/deck-deps/fflate.tgz" ESBUILD_BIN="$WORK/deck-deps/esbuild"
# VCS-only notices were verified during preparation. Final collection must be offline.
unset ALLOW_PINNED_NOTICE_FETCH
export EXTRA_NOTICE_ROOT="$WORK/deck-deps/vcs-notices"
deck_mark build_launch
qa_bounded 1800 bash tools/deckcraft/build-local-qa.sh "$WORK/deck-build" >>"$LOG" 2>&1
deck_mark asset_checksum
(cd "$WORK/deck-build"; qa_bounded 120 sha256sum -c DECKCRAFT-ASSET-SHA256SUMS) >>"$LOG" 2>&1
deck_mark stage_copy
mkdir "$WORK/deck-stage" 3>&-; qa_bounded 120 cp -a "$WORK/deck-build/deck" "$WORK/deck-stage/"
deck_mark asset_lock_verify
qa_bounded 120 python3 tools/qa/preflight.py outputs tools/qa/review-lock.json deck "$WORK/deck-stage" >>"$LOG" 2>&1
deck_mark deck_cleanup
qa_bounded 120 rm -rf "$WORK/deck-build" "$WORK/deck-deps" "$CARGO_HOME" "$WORK/tools/rust" "$WORK/tools/wasm-bindgen" "$WORK/tools/binaryen" "$WORK/tools/node" "$WORK/home/.npm"
deck_mark complete
unset DECKCRAFT_SRC CRAFTBRIDGE_SRC CRAFT_FONTS_DIR FFLATE_TGZ ESBUILD_BIN ALLOW_PINNED_NOTICE_FETCH EXTRA_NOTICE_ROOT OFFICE_DECK_QA_STAGE_FILE
PHASE=pdf_build
qa_phase pdf_build
space 6291456
qa_substage pdf prepare_dependencies
qa_bounded 1200 sh native/pdf/prepare-dependencies.sh "$WORK/downloads" --fetch >>"$LOG" 2>&1
qa_substage pdf native_build
qa_bounded 1200 sh native/pdf/build-local-qa.sh "$WORK/downloads" "$WORK/pdf-stage" >>"$LOG" 2>&1
qa_substage pdf native_checksum
(cd "$WORK/pdf-stage"; qa_bounded 120 sha256sum -c QA-SHA256SUMS) >>"$LOG" 2>&1
qa_substage pdf native_lock
qa_bounded 120 python3 tools/qa/preflight.py outputs tools/qa/review-lock.json pdf "$WORK/pdf-stage" >>"$LOG" 2>&1
PHASE=stage_assets
qa_phase stage_assets
[[ ! -e app/src/main/assets && ! -e app/src/main/jniLibs ]]
mkdir app/src/main/assets app/src/main/jniLibs 3>&-
for a in docx sheet odt ods;do qa_bounded 120 cp -a "$WORK/web-stage/$a" app/src/main/assets/;done
qa_bounded 120 cp -a "$WORK/deck-stage/deck" app/src/main/assets/
qa_bounded 120 cp -a "$WORK/pdf-stage/assets/pdf" app/src/main/assets/
qa_bounded 120 cp -a "$WORK/pdf-stage/jniLibs/." app/src/main/jniLibs/
# Remove large temporary build trees after validation to free standard-runner disk; retain staged source.
qa_bounded 120 rm -rf "$WORK/web-stage" "$WORK/deck-stage" "$WORK/pdf-stage" "$WORK/downloads"
PHASE=android_build_tools
qa_phase android_build_tools
space 6291456
install_phase android_build
export JAVA_HOME="$WORK/tools/jdk" ANDROID_HOME="$WORK/tools/sdk" ANDROID_SDK_ROOT="$WORK/tools/sdk"
export PATH="$JAVA_HOME/bin:$WORK/tools/gradle/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/cmdline-tools/24.0/bin:$PATH"
qa_bounded 60 python3 tools/qa/check-provider-sdk-licenses.py "$PROVIDER_SDK" "$ANDROID_HOME" >>"$LOG" 2>&1
ADB="$ANDROID_HOME/platform-tools/adb"
PHASE=gradle_build
qa_phase gradle_build
GRADLE_SUBSTAGE=disk_before_gradle
qa_substage gradle disk_before_gradle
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
 if qa_bounded 1800 "$G" "$@" >"$private_log" 2>&1;then
  cat "$private_log" >>"$LOG" 3>&-
 else
  rc=$?
  GRADLE_FAILURE=$(python3 tools/qa/classify-gradle-failure.py "$private_log" 3>&- 2>/dev/null || echo unknown)
  cat "$private_log" >>"$LOG" 3>&-
  return "$rc"
 fi
}
GRADLE_SUBSTAGE=app_gradle
qa_substage gradle app_gradle
checked_gradle "${GFLAGS[@]}" --init-script "$PWD/tools/qa/public-jvm-fixture-scope.gradle" -PofficeAbi=x86_64 :app:testDebugUnitTest :app:assembleRelease
GRADLE_SUBSTAGE=verify_jvm
qa_substage gradle verify_jvm
GRADLE_FAILURE=jvm_inventory
qa_bounded 60 python3 tools/qa/verify-native-jvm-results.py app/build/test-results/testDebugUnitTest tools/qa/observed/JVM-TEST-INVENTORY.json tools/qa/observed/NATIVE-JVM-TEST-INVENTORY.json >>"$LOG" 2>&1
GRADLE_FAILURE=not_applicable
PASSED_JVM=172
GRADLE_SUBSTAGE=runner_gradle
qa_substage gradle runner_gradle
checked_gradle -p qa/standard-junit "${GFLAGS[@]}" :app:assembleRelease
GRADLE_SUBSTAGE=verify_apk_paths
qa_substage gradle verify_apk_paths
GRADLE_FAILURE=missing_apk
APP_UNSIGNED="$PWD/app/build/outputs/apk/release/app-release-unsigned.apk"
TEST_UNSIGNED="$PWD/qa/standard-junit/app/build/outputs/apk/release/app-release-unsigned.apk"
[[ -s "$APP_UNSIGNED" && -s "$TEST_UNSIGNED" ]]
GRADLE_FAILURE=not_applicable
GRADLE_SUBSTAGE=complete
qa_substage gradle complete
PHASE=sign_disposable
qa_phase sign_disposable
BT="$ANDROID_HOME/build-tools/36.0.0"
PASS=$(python3 -c 'import secrets;print(secrets.token_hex(24))' 3>&-)
export QA_KEY_PASS="$PASS"
qa_substage sign keygen
qa_bounded 120 "$JAVA_HOME/bin/keytool" -genkeypair -storetype PKCS12 -keyalg RSA -keysize 2048 -validity 2 -alias qa-disposable -dname 'CN=Ephemeral Synthetic QA' -keystore "$WORK/signing/qa.p12" -storepass:env QA_KEY_PASS -keypass:env QA_KEY_PASS >>"$LOG" 2>&1
qa_substage sign sign_pair
for n in app test;do
 if [[ "$n" == app ]];then input="$APP_UNSIGNED";else input="$TEST_UNSIGNED";fi
 qa_bounded 120 "$BT/zipalign" -P 16 -f 4 "$input" "$WORK/signing/$n-aligned.apk" >>"$LOG" 2>&1
 qa_bounded 120 "$BT/apksigner" sign --ks "$WORK/signing/qa.p12" --ks-key-alias qa-disposable --ks-pass env:QA_KEY_PASS --key-pass env:QA_KEY_PASS --out "$WORK/signing/$n.apk" "$WORK/signing/$n-aligned.apk" >>"$LOG" 2>&1
 qa_bounded 120 "$BT/zipalign" -c -P 16 4 "$WORK/signing/$n.apk" >>"$LOG" 2>&1
 qa_bounded 120 "$BT/apksigner" verify --verbose --print-certs "$WORK/signing/$n.apk" >"$WORK/signing/$n-sign.txt" 2>&1
done
unset QA_KEY_PASS PASS
rm -f -- "$WORK/signing/qa.p12" "$WORK/signing/app-aligned.apk" "$WORK/signing/test-aligned.apk" 3>&-
APP="$WORK/signing/app.apk";TEST="$WORK/signing/test.apk"
APP_SHA=$(sha256sum "$APP" 3>&- | cut -d' ' -f1 3>&-)
APP_SIGNER=$(sed -n 's/^Signer #1 certificate SHA-256 digest: //p' "$WORK/signing/app-sign.txt" 3>&-)
TEST_SIGNER=$(sed -n 's/^Signer #1 certificate SHA-256 digest: //p' "$WORK/signing/test-sign.txt" 3>&-)
[[ "$APP_SHA" =~ ^[0-9a-f]{64}$ && "$APP_SIGNER" =~ ^[0-9a-f]{64}$ && "$APP_SIGNER" == "$TEST_SIGNER" ]]
qa_substage sign verify_packaging
qa_bounded 60 "$BT/aapt" dump badging "$APP" >"$WORK/app-badging.txt"
qa_bounded 60 "$BT/aapt" dump badging "$TEST" >"$WORK/test-badging.txt"
qa_bounded 60 "$BT/aapt" dump permissions "$APP" >"$WORK/app-permissions.txt"
grep -q "package: name='org.example.officeshell.office.qa' versionCode='9'" "$WORK/app-badging.txt" 3>&-
grep -q "package: name='qa.officeshell.labqa.junit'" "$WORK/test-badging.txt" 3>&-
if grep -Eq 'android.permission\.(INTERNET|ACCESS_NETWORK_STATE)' "$WORK/app-permissions.txt" 3>&-; then exit 1; fi
qa_bounded 120 python3 tools/qa/verify-apk-assets.py tools/qa/review-lock.json "$APP" >>"$LOG" 2>&1
qa_substage sign native_fixture_assets
qa_bounded 60 "$BT/aapt" dump permissions "$TEST" >"$WORK/test-permissions.txt"
if grep -Eq 'android.permission\.(INTERNET|ACCESS_NETWORK_STATE)' "$WORK/test-permissions.txt" 3>&-; then exit 1;fi
if [[ "$COHORT" == XLSX || "$COHORT" == XLSX_STRUCTURAL ]];then
 qa_bounded 60 python3 tools/qa/verify-native-runner-assets.py xlsx-fixture "$XLSX_FIXTURES" >>"$LOG" 2>&1
 qa_bounded 60 python3 tools/qa/verify-native-runner-assets.py xlsx-apk "$TEST" >>"$LOG" 2>&1
elif [[ "$COHORT" == EPUB_IMAGE ]];then
 qa_bounded 60 python3 tools/qa/verify-native-runner-assets.py epub-image-fixture "$EP_IMAGE_FIXTURES" >>"$LOG" 2>&1
 qa_bounded 60 python3 tools/qa/verify-native-runner-assets.py epub-image-apk "$TEST" >>"$LOG" 2>&1
else
 qa_bounded 60 "$PY" tools/qa/verify-native-format-fixtures.py "$NATIVE_FIXTURES" >>"$LOG" 2>&1
 qa_bounded 60 python3 tools/qa/verify-native-runner-assets.py "$TEST" >>"$LOG" 2>&1
fi
[[ "$(sha256sum "$FIXTURE" 3>&- |cut -d' ' -f1 3>&-)" == "$ORIGINAL_SHA" ]]
# Notebook geometry requires the stable native canvas ID on this exact signed
# package, not just source or resource-only build evidence. No device action.
if [[ "$COHORT" == NOTEBOOK_GEOMETRY ]];then
 qa_substage sign notebook_canvas_resource
 NOTEBOOK_CANVAS_RESOURCE=refused
 qa_bounded 30 python3 tools/qa/verify-notebook-canvas-resource.py "$BT/aapt2" "$APP" "$APP_SHA" >>"$LOG" 2>&1
 NOTEBOOK_CANVAS_RESOURCE=verified
fi
# The exact APKs are already aligned/signed and verified; no further Gradle build.
# Remove only this run's generated build outputs/caches, never runner preinstalled SDKs.
cd "$WORK"
qa_bounded 120 rm -rf "$WORK/source/app/build" "$WORK/source/qa/standard-junit/app/build" "$WORK/source/.gradle" "$WORK/source/qa/standard-junit/.gradle" "$WORK/gradle" "$WORK/tools/gradle"
# Retain fixture source and QA scripts; ensure the later readback/verification paths stay valid.
cd "$WORK/source"
PHASE=emulator_tools
qa_phase emulator_tools
space 7340032
install_phase emulator
EMULATOR="$ANDROID_HOME/emulator/emulator"
qa_bounded 30 "$EMULATOR" -accel-check >"$WORK/accel.log" 2>&1
grep -qi 'KVM' "$WORK/accel.log" 3>&-
PHASE=emulator_boot
qa_phase emulator_boot
[[ "$(awk '/^MemAvailable:/{print $2}' /proc/meminfo 3>&-)" -ge 6291456 ]]
space 2097152
# Explicitly use reviewed API35 google_apis x86_64 archive; no Play account, no existing AVD.
export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
unset ANDROID_I_WANT_MY_TCG
qa_substage boot avd_create
printf 'no\n' | qa_bounded 120 avdmanager create avd --force --name office-synthetic --package 'system-images;android-35;google_apis;x86_64' >>"$LOG" 2>&1
AVD_CONFIG="$ANDROID_AVD_HOME/office-synthetic.avd/config.ini"
test -f "$AVD_CONFIG"
grep -Fxq 'abi.type=x86_64' "$AVD_CONFIG" 3>&-
grep -Fxq 'image.sysdir.1=system-images/android-35/google_apis/x86_64/' "$AVD_CONFIG" 3>&-
grep -Fxq 'target=android-35' "$AVD_CONFIG" 3>&-
# Calibrate only the fresh synthetic AVD, not a user device or a wm override.
PHASE=emulator_display_profile
qa_phase emulator_display_profile
DISPLAY_PROFILE=prepare_failed
qa_bounded 60 python3 tools/qa/synthetic-avd-display.py prepare "$AVD_CONFIG" >>"$LOG" 2>&1
DISPLAY_PROFILE=prepared
PHASE=emulator_boot
qa_phase emulator_boot
qa_substage boot guest_launch
qa_budget_check
"$EMULATOR" -avd office-synthetic -accel on -gpu swiftshader -no-window -no-audio -no-snapshot -wipe-data -no-boot-anim -port 5554 -memory 3072 >"$WORK/emulator.log" 2>&1 3>&- &
EMU_PID=$!
# Require hardware acceleration; no -accel off, no TCG, no software CPU fallback.
qa_substage boot wait_device
qa_bounded 240 "$ADB" -s emulator-5554 wait-for-device >>"$LOG" 2>&1
qa_substage boot boot_poll
deadline=$((SECONDS+240))
while :; do
 kill -0 "$EMU_PID";((SECONDS<deadline)) || exit 124;qa_budget_check
 boot_cap=$((deadline-SECONDS));((boot_cap<=10)) || boot_cap=10
 if boot_state=$(qa_bounded "$boot_cap" "$ADB" -s emulator-5554 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' 3>&-) && [[ "$boot_state" == 1 ]];then break;fi
 ((SECONDS<deadline)) || exit 124;qa_budget_check;sleep 3 3>&-
done
qa_substage boot identity
boot_abi=$(qa_bounded 10 "$ADB" -s emulator-5554 shell getprop ro.product.cpu.abi |tr -d '\r' 3>&-)
boot_sdk=$(qa_bounded 10 "$ADB" -s emulator-5554 shell getprop ro.build.version.sdk |tr -d '\r' 3>&-)
[[ "$boot_abi" == x86_64 && "$boot_sdk" == 35 ]]
ACCEL=1
PHASE=emulator_display_profile
qa_phase emulator_display_profile
DISPLAY_PROFILE=verify_failed
qa_bounded 60 python3 tools/qa/synthetic-avd-display.py verify "$AVD_CONFIG" "$ADB" >>"$LOG" 2>&1
DISPLAY_PROFILE=verified
PHASE=emulator_postboot
qa_phase emulator_postboot
# Bounded readiness, unlock, connectivity disable/readback and exact active WebView gate.
# Helper writes only a finite private stage/reason marker; raw outputs stay private.
QA_NATIVE_POSTBOOT_PROVENANCE_WINDOW=$((QA_WORK_DEADLINE-SECONDS)) qa_bounded 600 python3 tools/qa/synthetic-avd-postboot.py "$ADB" "$WORK/webview.txt" "$WORK/postboot-status.txt" >>"$LOG" 2>&1
PHASE=install
qa_phase install
qa_substage install app_install
qa_bounded 120 "$ADB" -s emulator-5554 install "$APP" >>"$LOG" 2>&1
qa_substage install test_install
qa_bounded 120 "$ADB" -s emulator-5554 install "$TEST" >>"$LOG" 2>&1
# Exactly one fixed cohort on this freshly installed, verified guest. No baseline DOCX/SAF execution.
PHASE=native_runtime
qa_phase native_runtime
NATIVE_COMMAND=running
NATIVE_PARSER=pending
native_rc=0;parser_rc=0
qa_bounded "$NATIVE_CAP" "$ADB" -s emulator-5554 shell am instrument -w -r -e class "$NATIVE_CLASS" -e expectedSha "$APP_SHA" -e expectedSignerSha "$APP_SIGNER" qa.officeshell.labqa.junit/androidx.test.runner.AndroidJUnitRunner >"$WORK/native-test.txt" 2>&1 || native_rc=$?
NATIVE_COMMAND=OK
if [[ "$native_rc" == 124 ]];then NATIVE_COMMAND=TIMEOUT;elif [[ "$native_rc" != 0 ]];then NATIVE_COMMAND=ADB_COMMAND_EXIT;fi
# Retain finite independent parser diagnostics even if child failed. No raw bytes public.
parser_script=verify-instrumentation.py
parser_python=python3
if [[ "$COHORT" == EPUB_IMAGE ]];then parser_script=verify-epub-image-instrumentation.py;parser_python="$PY";fi
if [[ "$COHORT" == XLSX_STRUCTURAL ]];then parser_script=verify-xlsx-structural-instrumentation.py;fi
qa_bounded 60 "$parser_python" "tools/qa/$parser_script" diagnose "$WORK/native-test.txt" "$NATIVE_TOTAL" "$NATIVE_CLASS" "$native_rc" "$WORK/native-summary.json" >>"$LOG" 2>&1 || parser_rc=$?
passed=0
if ! passed=$(qa_bounded 15 python3 "tools/qa/$parser_script" count "$WORK/native-summary.json" "$NATIVE_CLASS" 2>/dev/null);then passed=0;parser_rc=1;fi
case "$COHORT:$passed" in NOTEBOOK:0|NOTEBOOK:1|NOTEBOOK:2|FORMAT:0|FORMAT:1|FORMAT:2|FORMAT:3|FORMAT:4|FORMAT:5|XLSX:0|XLSX:1|XLSX_STRUCTURAL:0|XLSX_STRUCTURAL:1|XLSX_STRUCTURAL:2|NOTEBOOK_GEOMETRY:0|NOTEBOOK_GEOMETRY:1|NOTEBOOK_GEOMETRY:2|EPUB_IMAGE:0|EPUB_IMAGE:2)PASSED_NATIVE="$passed";;*)PASSED_NATIVE=0;parser_rc=1;;esac
NATIVE_PARSER=PASS
if [[ "$parser_rc" != 0 ]];then NATIVE_PARSER=REFUSED;fi
# After exact initial XLSX READY failure only, capture one read-only finite
# breadcrumb on the same owned synthetic guest. Never change the gate variables.
if [[ "$COHORT" == XLSX && "$native_rc" == 0 && "$parser_rc" == 1 && "$PASSED_NATIVE" == 0 && "${ACCEL:-0}" == 1 && "${DISPLAY_PROFILE:-not_run}" == verified && "${EMU_PID:-}" =~ ^[1-9][0-9]*$ ]];then
 for owned_pid in $(jobs -pr);do
  if [[ "$owned_pid" == "$EMU_PID" ]];then
   qa_bounded 100 python3 tools/qa/capture-xlsx-ready-breadcrumb.py capture "$WORK" "$ADB" "$EMU_PID" >>"$LOG" 2>&1 || true
   break
  fi
 done
fi
[[ "$native_rc" == 0 ]] || exit "$native_rc"
if [[ "$COHORT" == XLSX_STRUCTURAL ]];then
 # Only an exact completed real two-case transcript permits the independent
 # workbook proof. The same-provider control may fail, never rescue workbook.
 [[ "$PASSED_JVM" == 172 ]]
 [[ "$parser_rc:$PASSED_NATIVE" == 0:2 || "$parser_rc:$PASSED_NATIVE" == 1:1 ]]
 qa_bounded 15 python3 "tools/qa/$parser_script" workbook "$WORK/native-summary.json" "$NATIVE_CLASS" >>"$LOG" 2>&1
 [[ "${ACCEL:-0}" == 1 && "${DISPLAY_PROFILE:-not_run}" == verified && "${EMU_PID:-}" =~ ^[1-9][0-9]*$ ]]
 owned=0
 for owned_pid in $(jobs -pr);do
  if [[ "$owned_pid" == "$EMU_PID" ]];then owned=1;break;fi
 done
 [[ "$owned" == 1 ]]
else
 [[ "$parser_rc" == 0 && "$PASSED_NATIVE" == "$NATIVE_TOTAL" ]]
fi
# Independent package checks are demanded only for the exact actual tested cohort.
if [[ "$COHORT" == FORMAT ]];then
 PHASE=native_independent_export
 qa_phase native_independent_export
 NATIVE_INDEPENDENT=not_verified
 qa_substage export pull
 mkdir "$WORK/native-exports" 3>&-
 for name in epub-output.epub pdf-output.pdf;do
  qa_bounded 120 "$ADB" -s emulator-5554 pull "/sdcard/Android/data/org.example.officeshell.office.qa/files/qa-junit-results/$name" "$WORK/native-exports/$name" >>"$LOG" 2>&1
 done
 qa_substage export verify
 qa_bounded 60 python3 tools/qa/verify-native-runner-assets.py exports "$WORK/native-exports" >>"$LOG" 2>&1
 qa_bounded 60 "$PY" tools/qa/verify-native-format-fixtures.py "$NATIVE_FIXTURES" >>"$LOG" 2>&1
 qa_bounded 120 "$PY" tools/qa/verify-epub-pdf-results.py "$NATIVE_FIXTURES/book.epub" "$WORK/native-exports/epub-output.epub" "$NATIVE_FIXTURES/edit-supported.pdf" "$WORK/native-exports/pdf-output.pdf" >>"$LOG" 2>&1
 NATIVE_INDEPENDENT=host_export_verified
elif [[ "$COHORT" == XLSX || "$COHORT" == XLSX_STRUCTURAL ]];then
 PHASE=native_independent_export
 qa_phase native_independent_export
 NATIVE_INDEPENDENT=not_verified
 qa_substage export pull
 mkdir "$WORK/native-exports" 3>&-
 qa_bounded 120 "$ADB" -s emulator-5554 pull "/sdcard/Android/data/org.example.officeshell.office.qa/files/qa-junit-results/xlsx-output.xlsx" "$WORK/native-exports/xlsx-output.xlsx" >>"$LOG" 2>&1
 qa_substage export verify
 qa_bounded 60 python3 tools/qa/verify-native-runner-assets.py xlsx-export "$WORK/native-exports" >>"$LOG" 2>&1
 qa_bounded 60 python3 tools/qa/verify-native-runner-assets.py xlsx-fixture "$XLSX_FIXTURES" >>"$LOG" 2>&1
 qa_bounded 120 "$PY" tools/qa/verify-xlsx-results.py "$XLSX_FIXTURES/complex.xlsx" "$WORK/native-exports/xlsx-output.xlsx" >>"$LOG" 2>&1
 if [[ "$COHORT" == XLSX_STRUCTURAL ]];then
  [[ "$(sha256sum "$FIXTURE" 3>&- |cut -d' ' -f1 3>&-)" == "$ORIGINAL_SHA" ]]
 fi
 NATIVE_INDEPENDENT=host_export_verified
 # A genuine passed workbook may be reported independently, but a failed
 # control always leaves the overall cohort failed.
 if [[ "$COHORT" == XLSX_STRUCTURAL ]];then
  [[ "$parser_rc" == 0 && "$PASSED_NATIVE" == "$NATIVE_TOTAL" ]]
 fi
elif [[ "$COHORT" == NOTEBOOK_GEOMETRY || "$COHORT" == EPUB_IMAGE ]];then
 PHASE=native_independent_export
 qa_phase native_independent_export
 NATIVE_INDEPENDENT=not_verified
 qa_substage export pull
 mkdir "$WORK/native-exports" 3>&-
 if [[ "$COHORT" == NOTEBOOK_GEOMETRY ]];then
  for name in notebook-geometry-original.onb notebook-geometry-erased.onb notebook-geometry-rotation-before.onb notebook-geometry-rotation.onb;do
   qa_bounded 120 "$ADB" -s emulator-5554 pull "/sdcard/Android/data/org.example.officeshell.office.qa/files/qa-junit-results/$name" "$WORK/native-exports/$name" >>"$LOG" 2>&1
  done
  qa_substage export verify
  qa_bounded 60 python3 tools/qa/verify-native-runner-assets.py geometry-exports "$WORK/native-exports" >>"$LOG" 2>&1
  qa_bounded 60 python3 tools/qa/verify-notebook-geometry.py erase "$WORK/native-exports/notebook-geometry-original.onb" "$WORK/native-exports/notebook-geometry-erased.onb" >>"$LOG" 2>&1
  qa_bounded 60 python3 tools/qa/verify-notebook-geometry.py rotation "$WORK/native-exports/notebook-geometry-rotation-before.onb" "$WORK/native-exports/notebook-geometry-rotation.onb" >>"$LOG" 2>&1
  NATIVE_INDEPENDENT=host_geometry_verified
 else
  for name in epub-image-output.epub epub-image-refusal-output.epub;do
   qa_bounded 120 "$ADB" -s emulator-5554 pull "/sdcard/Android/data/org.example.officeshell.office.qa/files/qa-junit-results/$name" "$WORK/native-exports/$name" >>"$LOG" 2>&1
  done
  qa_substage export verify
  qa_bounded 60 python3 tools/qa/verify-native-runner-assets.py epub-image-exports "$WORK/native-exports" >>"$LOG" 2>&1
  qa_bounded 60 python3 tools/qa/verify-native-runner-assets.py epub-image-fixture "$EP_IMAGE_FIXTURES" >>"$LOG" 2>&1
  qa_bounded 300 "$PY" host-test/EpubImageAndroidGate.py verify "$EP_IMAGE_FIXTURES" "$WORK/native-exports/epub-image-output.epub" "$WORK/native-exports/epub-image-refusal-output.epub" "$WORK/native-test.txt" "$WORK/epubcheck/epubcheck-5.4.0.zip" "$native_rc" >>"$LOG" 2>&1
  NATIVE_INDEPENDENT=host_epub_image_verified
 fi
elif [[ "$COHORT" == NOTEBOOK ]];then
 # Both complete in-device traces require independently decoded ONB1 and exact SAF bytes.
 NATIVE_INDEPENDENT=onb_in_device_verified
fi
if [[ "$COHORT" == XLSX || "$COHORT" == XLSX_STRUCTURAL ]];then
 qa_bounded 60 python3 tools/qa/verify-native-runner-assets.py xlsx-fixture "$XLSX_FIXTURES" >>"$LOG" 2>&1
elif [[ "$COHORT" == EPUB_IMAGE ]];then
 qa_bounded 60 python3 tools/qa/verify-native-runner-assets.py epub-image-fixture "$EP_IMAGE_FIXTURES" >>"$LOG" 2>&1
else
 qa_bounded 60 "$PY" tools/qa/verify-native-format-fixtures.py "$NATIVE_FIXTURES" >>"$LOG" 2>&1
fi
[[ "$(sha256sum "$FIXTURE" 3>&- |cut -d' ' -f1 3>&-)" == "$ORIGINAL_SHA" ]]
PHASE=complete
qa_phase complete
[[ "$PASSED_JVM" == 172 && "$PASSED_NATIVE" == "$NATIVE_TOTAL" ]]
[[ "$COHORT:$NATIVE_INDEPENDENT" == NOTEBOOK:onb_in_device_verified || "$COHORT:$NATIVE_INDEPENDENT" == FORMAT:host_export_verified || "$COHORT:$NATIVE_INDEPENDENT" == XLSX:host_export_verified || "$COHORT:$NATIVE_INDEPENDENT" == XLSX_STRUCTURAL:host_export_verified || "$COHORT:$NATIVE_INDEPENDENT" == NOTEBOOK_GEOMETRY:host_geometry_verified || "$COHORT:$NATIVE_INDEPENDENT" == EPUB_IMAGE:host_epub_image_verified ]]
qa_budget_check
STATUS=PASS
