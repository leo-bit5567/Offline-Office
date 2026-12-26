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
COHORT="${4-FULL}"
[[ $# == 3 || $# == 4 ]]
[[ "$COHORT" == FULL || "$COHORT" == DOCX_SEMANTIC ]]
PHASE=review
STATUS=BLOCKED
WORK=""
EMU_PID=""
ADB=""
PASSED_JVM=0
PASSED_DOCX=0
PASSED_SAF=0
PASSED_INDEPENDENT=0
PASSED_SEMANTIC=0
PASSED_SEMANTIC_INDEPENDENT=0
SEMANTIC_COMMAND=not_run
SEMANTIC_PARSER=not_run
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
  phase:review|phase:kvm_preflight|phase:provider_sdk_license|phase:source_copy|phase:verified_web_tools|phase:fixture_generation|phase:web_asset_build|phase:deckcraft_build|phase:pdf_build|phase:stage_assets|phase:android_build_tools|phase:gradle_build|phase:sign_disposable|phase:emulator_tools|phase:emulator_boot|phase:emulator_display_profile|phase:emulator_postboot|phase:install|phase:visible_docx|phase:independent_export|phase:saf_initialization|phase:saf_faults|phase:semantic_initialization|phase:semantic_runtime|phase:semantic_independent_export|phase:docx_failure_saf_completed|phase:complete) return 0;;
  gradle:disk_before_gradle|gradle:app_gradle|gradle:verify_jvm|gradle:runner_gradle|gradle:verify_apk_paths|gradle:complete) return 0;;
  deck:deck_space|deck:tool_install|deck:prepare_launch|deck:build_launch|deck:asset_checksum|deck:stage_copy|deck:asset_lock_verify|deck:deck_cleanup|deck:complete) return 0;;
  fixture:venv|fixture:pip_install|fixture:generate|fixture:verify) return 0;;
  web:candidate_build|web:candidate_verify|web:candidate_lock|web:candidate_stage) return 0;;
  pdf:prepare_dependencies|pdf:native_build|pdf:native_checksum|pdf:native_lock) return 0;;
  sign:keygen|sign:sign_pair|sign:verify_packaging) return 0;;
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
  :review|review:kvm_preflight|kvm_preflight:provider_sdk_license|provider_sdk_license:source_copy|source_copy:verified_web_tools|verified_web_tools:fixture_generation|fixture_generation:web_asset_build|web_asset_build:deckcraft_build|deckcraft_build:pdf_build|pdf_build:stage_assets|stage_assets:android_build_tools|android_build_tools:gradle_build|gradle_build:sign_disposable|sign_disposable:emulator_tools|emulator_tools:emulator_boot|emulator_boot:emulator_display_profile|emulator_display_profile:emulator_boot|emulator_display_profile:emulator_postboot|emulator_postboot:install|install:visible_docx|visible_docx:independent_export|visible_docx:saf_initialization|independent_export:saf_initialization|saf_initialization:saf_faults|saf_faults:semantic_initialization|semantic_initialization:semantic_runtime|semantic_runtime:semantic_independent_export|semantic_independent_export:docx_failure_saf_completed|semantic_independent_export:complete) ;;
  install:semantic_runtime) [[ "${COHORT:-FULL}" == DOCX_SEMANTIC ]] || return 0;;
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
  gradle_build:gradle|deckcraft_build:deck|fixture_generation:fixture|web_asset_build:web|pdf_build:pdf|sign_disposable:sign|emulator_boot:boot|install:install|independent_export:export|semantic_independent_export:export) ;;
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
 local runtime_docx="- DOCX runner diagnostics: $DOCX_COMMAND / $DOCX_PARSER" runtime_saf="- SAF runner diagnostics: $SAF_COMMAND / $SAF_PARSER"
 local runtime_semantic="- DOCX semantic runner diagnostics: ${SEMANTIC_COMMAND:-not_run} / ${SEMANTIC_PARSER:-not_run}"
 local runtime_reset="- Supplemental semantic reset diagnostics: not_run"
 local runtime_ax="- DOCX AX (diagnostic only): NOT_RUN"
 local runtime_marker="- DOCX marker locator attempts (diagnostic only): NOT_RUN"
 local postboot="- Synthetic postboot: not_run"
 # Read only schema-checked, enum-only reports before private workspace cleanup.
 if [[ -n "$WORK" && -f "$WORK/docx-summary.json" && ! -L "$WORK/docx-summary.json" ]];then
  runtime_docx=$(timeout -k 1 5 python3 "$HERE/verify-instrumentation.py" report "$WORK/docx-summary.json" qa.officeshell.labqa.DocxSmokeTest 3>&- 2>/dev/null || printf '%s' "- DOCX runner diagnostics: $DOCX_COMMAND / $DOCX_PARSER / unavailable")
 fi
 if [[ -n "$WORK" && -f "$WORK/saf-summary.json" && ! -L "$WORK/saf-summary.json" ]];then
  runtime_saf=$(timeout -k 1 5 python3 "$HERE/verify-instrumentation.py" report "$WORK/saf-summary.json" qa.officeshell.labqa.SafFaultTest 3>&- 2>/dev/null || printf '%s' "- SAF runner diagnostics: $SAF_COMMAND / $SAF_PARSER / unavailable")
 fi
 if [[ -n "$WORK" && -f "$WORK/semantic-summary.json" && ! -L "$WORK/semantic-summary.json" ]];then
  runtime_semantic=$(timeout -k 1 5 python3 "$HERE/verify-instrumentation.py" report "$WORK/semantic-summary.json" qa.officeshell.labqa.DocxSemanticRoundTripTest 3>&- 2>/dev/null || printf '%s' "- DOCX semantic runner diagnostics: ${SEMANTIC_COMMAND:-not_run} / ${SEMANTIC_PARSER:-not_run} / unavailable")
 fi
 if [[ -n "$WORK" && ( -e "$WORK/semantic-snapshot-result.txt" || -L "$WORK/semantic-snapshot-result.txt" || -e "$WORK/semantic-reset-result.txt" || -L "$WORK/semantic-reset-result.txt" ) ]];then
  runtime_reset=$(timeout -k 1 5 python3 "$HERE/reset-semantic-install.py" report "$WORK/semantic-snapshot-result.txt" "$WORK/semantic-reset-result.txt" 3>&- 2>/dev/null || printf '%s' "- Supplemental semantic reset diagnostics: unavailable")
 fi
 if [[ -n "$WORK" && -f "$WORK/docx-ax-summary.json" && ! -L "$WORK/docx-ax-summary.json" ]];then
  runtime_ax=$(timeout -k 1 5 python3 "$HERE/capture-ax-diagnostic.py" report "$WORK/docx-ax-summary.json" "$WORK/docx-summary.json" 3>&- 2>/dev/null || printf '%s' "- DOCX AX (diagnostic only): UNAVAILABLE")
 fi
 if [[ -n "$WORK" && -f "$WORK/docx-marker-summary.json" && ! -L "$WORK/docx-marker-summary.json" ]];then
  runtime_marker=$(timeout -k 1 5 python3 "$HERE/capture-marker-diagnostic.py" report "$WORK/docx-marker-summary.json" "$WORK/docx-summary.json" 3>&- 2>/dev/null || printf '%s' "- DOCX marker locator attempts (diagnostic only): UNAVAILABLE")
 fi
 if [[ -n "$WORK" && ( -e "$WORK/postboot-status.txt" || -L "$WORK/postboot-status.txt" ) ]];then
  postboot=$(timeout -k 1 5 python3 "$HERE/report-postboot-status.py" "$WORK/postboot-status.txt" 3>&- 2>/dev/null || printf '%s' "- Synthetic postboot: unavailable")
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
  if [[ "${COHORT:-FULL}" == DOCX_SEMANTIC ]];then
   printf '## %s\n\n- %s: %s\n- Cohort: DOCX_SEMANTIC (fresh AVD; supplemental proof only)\n- Stage: %s\n- DeckCraft substage: %s\n- Gradle substage: %s\n- Gradle failure category: %s\n%s\n- %s: %s\n- Hardware acceleration verified: %s\n- Synthetic display profile: %s\n%s\n- Public JVM tests passed: %s / 125 (2 browser-fixture tests outside scope)\n- Original mandatory DOCX pointer gate: NOT RUN\n- SAF faults: NOT RUN\n- Original pointer independent package gate: NOT RUN\n- Supplemental DOCX semantic tests passed: %s / 1\n- Supplemental independent DOCX package verification: %s\n%s\n- Separate semantic evidence cannot satisfy the original mandatory DOCX pointer/SAF release gate.\n' "$heading" "$status_label" "$STATUS" "$PHASE" "$deck_stage" "$gradle_stage" "$gradle_category" "$gradle_detail" "$exit_label" "$rc" "$ACCEL" "$display_profile" "$postboot" "$PASSED_JVM" "${PASSED_SEMANTIC:-0}" "${PASSED_SEMANTIC_INDEPENDENT:-0}" "$runtime_semantic"
  else
  printf '## %s\n\n- %s: %s\n- Stage: %s\n- DeckCraft substage: %s\n- Gradle substage: %s\n- Gradle failure category: %s\n%s\n- %s: %s\n- Hardware acceleration verified: %s\n- Synthetic display profile: %s\n%s\n- Public JVM tests passed: %s / 125 (2 browser-fixture tests outside scope)\n- DOCX tests passed: %s / 3\n- SAF tests passed: %s / 6\n- Independent synthetic package verification: %s\n- Supplemental DOCX semantic tests passed: %s / 1\n- Supplemental independent DOCX package verification: %s\n%s\n%s\n%s\n%s\n%s\n' "$heading" "$status_label" "$STATUS" "$PHASE" "$deck_stage" "$gradle_stage" "$gradle_category" "$gradle_detail" "$exit_label" "$rc" "$ACCEL" "$display_profile" "$postboot" "$PASSED_JVM" "$PASSED_DOCX" "$PASSED_SAF" "$PASSED_INDEPENDENT" "${PASSED_SEMANTIC:-0}" "${PASSED_SEMANTIC_INDEPENDENT:-0}" "$runtime_docx" "$runtime_saf" "$runtime_ax" "$runtime_marker" "$runtime_semantic"
  printf '%s\n' "$runtime_reset"
  fi
  if [[ "$1" == "Synthetic Android QA" ]];then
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
 report=$(format_report 'Synthetic Android QA' 'Outcome' 'Exit status')
 if [[ -n "$SUMMARY_PATH" ]];then
  if ! printf '%s\n' "$report" 2>/dev/null >> "$SUMMARY_PATH";then
   summary_delivery=unavailable
   if [[ "$rc" == 0 ]];then STATUS=REPORT_INCOMPLETE;rc=1;fi
   report=$(format_report 'Synthetic Android QA' 'Outcome' 'Exit status')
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
[[ "${GITHUB_ACTIONS:-}" == true && "${GITHUB_EVENT_NAME:-}" == workflow_dispatch && "${GITHUB_REPOSITORY:-}" == leo-bit5567/Offline-Office && ( "${GITHUB_REF:-}" == refs/heads/main || "${GITHUB_REF:-}" == refs/heads/qa/integrated-runtime ) && "${GITHUB_SHA:-}" == "$COMMIT" && "${RUNNER_OS:-}" == Linux && "${RUNNER_ARCH:-}" == X64 ]]
# The new supplemental-only option is scoped to the exact registered workflow
# on its reviewed branch. Legacy FULL retains its pre-existing ref check.
if [[ "$COHORT" == DOCX_SEMANTIC ]];then
 [[ "$GITHUB_REF" == refs/heads/qa/integrated-runtime && "${GITHUB_WORKFLOW_REF:-}" == leo-bit5567/Offline-Office/.github/workflows/public-android-qa.yml@refs/heads/qa/integrated-runtime ]]
fi
python3 - "$GITHUB_EVENT_PATH" "$COHORT" "$COMMIT" "$ACK" "$LOCK_SHA" 3>&- <<'PY'
import json,sys
e=json.load(open(sys.argv[1]));assert e["repository"]["private"] is False
cohort=sys.argv[2];inputs=e.get("inputs",{})
if cohort=="FULL":
    # Preserve legacy schema1 dispatch and the new workflow default FULL.
    assert isinstance(inputs,dict) and inputs.get("cohort","FULL")=="FULL"
else:
    assert cohort=="DOCX_SEMANTIC" and inputs=={"reviewed_commit":sys.argv[3],"acknowledgment":sys.argv[4],"review_lock_sha256":sys.argv[5],"cohort":"DOCX_SEMANTIC"}
PY
[[ "$ACK" == SYNTHETIC-QA-ONLY-FREE-RUNNER && "$COMMIT" =~ ^[0-9a-f]{40}$ && "$LOCK_SHA" =~ ^[0-9a-f]{64}$ ]]
# Missing review lock, missing reviewed sources, or pending DeckCraft/SAF/a11y integration stops here.
qa_bounded 60 python3 "$HERE/preflight.py" review "$ROOT" "$COMMIT" "$ACK" "$LOCK_SHA"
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
qa_bounded 60 python3 tools/qa/verify-jvm-results.py app/build/test-results/testDebugUnitTest tools/qa/observed/JVM-TEST-INVENTORY.json >>"$LOG" 2>&1
GRADLE_FAILURE=not_applicable
PASSED_JVM=125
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
TEST_SHA=$(sha256sum "$TEST" 3>&- | cut -d' ' -f1 3>&-)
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
qa_bounded 600 python3 tools/qa/synthetic-avd-postboot.py "$ADB" "$WORK/webview.txt" "$WORK/postboot-status.txt" >>"$LOG" 2>&1
PHASE=install
qa_phase install
qa_substage install app_install
qa_bounded 120 "$ADB" -s emulator-5554 install "$APP" >>"$LOG" 2>&1
qa_substage install test_install
qa_bounded 120 "$ADB" -s emulator-5554 install "$TEST" >>"$LOG" 2>&1
# Optional capture for the supplemental reset only. Failure never relaxes or
# blocks the original strict pointer and SAF gates; the supplemental reset
# will refuse absent/unverifiable identity after those gates have completed.
if [[ "$COHORT" == FULL ]];then
qa_bounded 60 python3 tools/qa/reset-semantic-install.py snapshot "$ADB" "$WORK" "$EMU_PID" "$APP_SHA" "$TEST_SHA" >"$WORK/semantic-snapshot-result.txt" 2>&1 || true
fi
# Retain the exact 480-second time limit. Even a nonzero adb/timeout exit gets a
# bounded diagnostic parse before the failing return; no raw output leaves WORK.
# Only the already installed, exact synthetic QA packages on the disposable AVD.
# Finish previous instrumentation/activity processes before beginning independent SAF.
prepare_semantic_group(){
 # The fresh synthetic package reset is permitted only after the original
 # exact pointer/SAF evidence has been retained on the host.
 qa_bounded 600 python3 tools/qa/reset-semantic-install.py reset "$ADB" "$WORK" "$EMU_PID" "$APP_SHA" "$TEST_SHA" >"$WORK/semantic-reset-result.txt" 2>&1
}
run_semantic_runtime(){
 local command_rc=0 parser_rc=0 passed=0
 local klass=qa.officeshell.labqa.DocxSemanticRoundTripTest
 SEMANTIC_COMMAND=running;SEMANTIC_PARSER=pending
 qa_bounded 480 "$ADB" -s emulator-5554 shell am instrument -w -r -e class "$klass" -e expectedSha "$APP_SHA" -e expectedSignerSha "$APP_SIGNER" qa.officeshell.labqa.junit/androidx.test.runner.AndroidJUnitRunner >"$WORK/semantic-test.txt" 2>&1 || command_rc=$?
 SEMANTIC_COMMAND=OK
 if [[ "$command_rc" == 124 ]];then SEMANTIC_COMMAND=TIMEOUT;elif [[ "$command_rc" != 0 ]];then SEMANTIC_COMMAND=ADB_COMMAND_EXIT;fi
 qa_bounded 60 python3 tools/qa/verify-instrumentation.py diagnose "$WORK/semantic-test.txt" 1 "$klass" "$command_rc" "$WORK/semantic-summary.json" >>"$LOG" 2>&1 || parser_rc=$?
 if ! passed=$(qa_bounded 15 python3 tools/qa/verify-instrumentation.py count "$WORK/semantic-summary.json" "$klass" 2>/dev/null);then passed=0;parser_rc=1;fi
 case "$passed" in 0|1)PASSED_SEMANTIC="$passed";;*)PASSED_SEMANTIC=0;parser_rc=1;;esac
 SEMANTIC_PARSER=PASS
 if [[ "$parser_rc" != 0 ]];then SEMANTIC_PARSER=REFUSED;PASSED_SEMANTIC=0;fi
 if [[ "$command_rc" != 0 ]];then PASSED_SEMANTIC=0;return "$command_rc";fi
 return "$parser_rc"
}
# The existing full proof remains mandatory for release. This distinct cohort
# runs the exact supplemental test on the already verified fresh installation,
# never repeating pointer/SAF or the previously failed reinstall operation.
if [[ "$COHORT" == DOCX_SEMANTIC ]];then
 [[ "$PASSED_DOCX" == 0 && "$PASSED_SAF" == 0 && "$PASSED_INDEPENDENT" == 0 ]]
 [[ "$(sha256sum "$FIXTURE" 3>&- |cut -d' ' -f1 3>&-)" == "$ORIGINAL_SHA" ]]
 PHASE=semantic_runtime
 qa_phase semantic_runtime
 run_semantic_runtime
 [[ "$PASSED_SEMANTIC" == 1 ]]
 PHASE=semantic_independent_export
 qa_phase semantic_independent_export
 qa_substage export pull
 [[ ! -e "$WORK/semantic-edited-output.docx" && ! -L "$WORK/semantic-edited-output.docx" ]]
 qa_bounded 120 "$ADB" -s emulator-5554 pull /sdcard/Android/data/org.example.officeshell.office.qa/files/qa-junit-results/semantic-edited-output.docx "$WORK/semantic-edited-output.docx" >>"$LOG" 2>&1
 [[ -f "$WORK/semantic-edited-output.docx" && ! -L "$WORK/semantic-edited-output.docx" && "$(stat -c %h -- "$WORK/semantic-edited-output.docx" 3>&-)" == 1 && "$(stat -c %s -- "$WORK/semantic-edited-output.docx" 3>&-)" -gt 0 && "$(stat -c %s -- "$WORK/semantic-edited-output.docx" 3>&-)" -le 2097152 ]]
 [[ "$(sha256sum "$FIXTURE" 3>&- |cut -d' ' -f1 3>&-)" == "$ORIGINAL_SHA" ]]
 qa_substage export verify
 qa_bounded 120 "$PY" tools/qa/verify-docx-export.py "$FIXTURE" "$WORK/semantic-edited-output.docx" >>"$LOG" 2>&1
 PASSED_SEMANTIC_INDEPENDENT=1
 [[ "$(sha256sum "$FIXTURE" 3>&- |cut -d' ' -f1 3>&-)" == "$ORIGINAL_SHA" ]]
 PHASE=complete
 qa_phase complete
 [[ "$PASSED_JVM" == 125 && "$PASSED_SEMANTIC" == 1 && "$PASSED_SEMANTIC_INDEPENDENT" == 1 && "$PASSED_DOCX" == 0 && "$PASSED_INDEPENDENT" == 0 && "$PASSED_SAF" == 0 ]]
 qa_budget_check
 STATUS=PASS
 exit 0
fi
prepare_saf_group(){
 local pkg pids rc i absent state boot pid_err="$WORK/saf-pid-check.err"
 if ! state=$(qa_bounded 10 "$ADB" -s emulator-5554 get-state 2>>"$LOG");then return 1;fi
 [[ "$state" == device ]] || return 1
 if ! boot=$(qa_bounded 10 "$ADB" -s emulator-5554 shell getprop sys.boot_completed 2>>"$LOG" | tr -d '\r' 3>&-);then return 1;fi
 [[ "$boot" == 1 ]] || return 1
 for pkg in org.example.officeshell.office.qa qa.officeshell.labqa.junit;do
  qa_bounded 20 "$ADB" -s emulator-5554 shell am force-stop "$pkg" >>"$LOG" 2>&1 || return 1
 done
 for pkg in org.example.officeshell.office.qa qa.officeshell.labqa.junit;do
  absent=0
  for ((i=0;i<10;i++));do
   rc=0;pids=$(qa_bounded 5 "$ADB" -s emulator-5554 shell pidof "$pkg" 2>"$pid_err") || rc=$?
   # pidof no match is exit 1, empty output AND empty stderr. ADB loss must not masquerade as absence.
   if [[ "$rc" == 1 && -z "$pids" && ! -s "$pid_err" ]];then absent=1;break;fi
   [[ "$rc" == 0 && ! -s "$pid_err" && "$pids" =~ ^[0-9]+([[:space:]][0-9]+)*[[:space:]]*$ ]] || return 1
   sleep 1 3>&-
  done
  [[ "$absent" == 1 ]] || return 1
 done
 if ! state=$(qa_bounded 10 "$ADB" -s emulator-5554 get-state 2>>"$LOG");then return 1;fi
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
 qa_bounded 480 "$ADB" -s emulator-5554 shell am instrument -w -r -e class "$klass" -e expectedSha "$APP_SHA" -e expectedSignerSha "$APP_SIGNER" "${fixture_args[@]}" qa.officeshell.labqa.junit/androidx.test.runner.AndroidJUnitRunner >"$raw" 2>&1 || command_rc=$?
 local command_label=OK
 if [[ "$command_rc" == 124 ]];then command_label=TIMEOUT;elif [[ "$command_rc" != 0 ]];then command_label=ADB_COMMAND_EXIT;fi
 if [[ "$kind" == docx ]];then DOCX_COMMAND="$command_label";else SAF_COMMAND="$command_label";fi
 if [[ "$kind" == docx ]];then
  # Optional existing native fixed breadcrumbs, never a pass gate or public raw log.
  if qa_bounded 15 "$ADB" -s emulator-5554 logcat -d -v threadtime -s 'OfflineOfficeWeb:I' '*:S' >"$WORK/docx-native.txt" 2>&1;then
   native_args=("$WORK/docx-native.txt")
  fi
 fi
 python3 tools/qa/verify-instrumentation.py diagnose "$raw" "$total" "$klass" "$command_rc" "$summary" "${native_args[@]}" 3>&- >>"$LOG" 2>&1 || parser_rc=$?
 # AX capture checks the verified DOCX summary for an eligible terminal edit case.
 # Diagnostic output can neither alter parser_rc nor upgrade the actual test gate.
 if [[ "$kind" == docx ]];then
  python3 tools/qa/capture-ax-diagnostic.py capture "$summary" "$ADB" "$WORK/docx-ax-summary.json" 3>&- >>"$LOG" 2>&1 || true
  python3 tools/qa/capture-marker-diagnostic.py capture "$summary" "$ADB" "$WORK/docx-marker-summary.json" 3>&- >>"$LOG" 2>&1 || true
 fi
 if ! passed=$(python3 tools/qa/verify-instrumentation.py count "$summary" "$klass" 3>&- 2>/dev/null);then passed=0;parser_rc=1;fi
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
qa_phase visible_docx
DOCX_RC=0
if run_runtime docx qa.officeshell.labqa.DocxSmokeTest 3;then
 [[ "$PASSED_DOCX" == 3 ]]
 PHASE=independent_export
 qa_phase independent_export
 qa_substage export pull
 qa_bounded 120 "$ADB" -s emulator-5554 pull /sdcard/Android/data/org.example.officeshell.office.qa/files/qa-junit-results/edited-output.docx "$WORK/edited-output.docx" >>"$LOG" 2>&1
 [[ "$(sha256sum "$FIXTURE" 3>&- |cut -d' ' -f1 3>&-)" == "$ORIGINAL_SHA" ]]
 qa_substage export verify
 qa_bounded 120 "$PY" tools/qa/verify-docx-export.py "$FIXTURE" "$WORK/edited-output.docx" >>"$LOG" 2>&1
 PASSED_INDEPENDENT=1
else
 DOCX_RC=$?
 # Only a precise terminal UI failure with verified prior identity/launch/source proof
 # may expose the independent SAF gate. All transport, parser, grant and integrity failures stop.
 [[ "$DOCX_RC" == 1 && "$DOCX_COMMAND" == OK && "$DOCX_PARSER" == REFUSED ]] || exit "$DOCX_RC"
 python3 tools/qa/allow-saf-after-docx.py "$WORK/docx-test.txt" "$WORK/docx-summary.json" 3>&- >>"$LOG" 2>&1 || exit "$DOCX_RC"
 [[ "$(sha256sum "$FIXTURE" 3>&- |cut -d' ' -f1 3>&-)" == "$ORIGINAL_SHA" ]] || exit "$DOCX_RC"
fi
PHASE=saf_initialization
qa_phase saf_initialization
prepare_saf_group
PHASE=saf_faults
qa_phase saf_faults
run_runtime saf qa.officeshell.labqa.SafFaultTest 6
[[ "$PASSED_SAF" == 6 ]]
PHASE=semantic_initialization
qa_phase semantic_initialization
[[ "$(sha256sum "$FIXTURE" 3>&- |cut -d' ' -f1 3>&-)" == "$ORIGINAL_SHA" ]]
prepare_semantic_group
PHASE=semantic_runtime
qa_phase semantic_runtime
run_semantic_runtime
[[ "$PASSED_SEMANTIC" == 1 ]]
PHASE=semantic_independent_export
qa_phase semantic_independent_export
qa_substage export pull
[[ ! -e "$WORK/semantic-edited-output.docx" && ! -L "$WORK/semantic-edited-output.docx" ]]
qa_bounded 120 "$ADB" -s emulator-5554 pull /sdcard/Android/data/org.example.officeshell.office.qa/files/qa-junit-results/semantic-edited-output.docx "$WORK/semantic-edited-output.docx" >>"$LOG" 2>&1
[[ -f "$WORK/semantic-edited-output.docx" && ! -L "$WORK/semantic-edited-output.docx" && "$(stat -c %h -- "$WORK/semantic-edited-output.docx" 3>&-)" == 1 && "$(stat -c %s -- "$WORK/semantic-edited-output.docx" 3>&-)" -gt 0 && "$(stat -c %s -- "$WORK/semantic-edited-output.docx" 3>&-)" -le 2097152 ]]
[[ "$(sha256sum "$FIXTURE" 3>&- |cut -d' ' -f1 3>&-)" == "$ORIGINAL_SHA" ]]
qa_substage export verify
qa_bounded 120 "$PY" tools/qa/verify-docx-export.py "$FIXTURE" "$WORK/semantic-edited-output.docx" >>"$LOG" 2>&1
PASSED_SEMANTIC_INDEPENDENT=1
if [[ "$DOCX_RC" != 0 ]];then
 PHASE=docx_failure_saf_completed
 qa_phase docx_failure_saf_completed
 exit "$DOCX_RC"
fi
PHASE=complete
qa_phase complete
[[ "$PASSED_JVM" == 125 && "$PASSED_DOCX" == 3 && "$PASSED_INDEPENDENT" == 1 && "$PASSED_SAF" == 6 && "$PASSED_SEMANTIC" == 1 && "$PASSED_SEMANTIC_INDEPENDENT" == 1 ]]
qa_budget_check
STATUS=PASS
