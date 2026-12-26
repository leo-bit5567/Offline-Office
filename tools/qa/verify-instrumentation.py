#!/usr/bin/env python3
"""Exact standard JUnit result plus bounded enum-only per-case runtime diagnostics."""
import json,re,sys
from pathlib import Path

DOCX="qa.officeshell.labqa.DocxSmokeTest";SAF="qa.officeshell.labqa.SafFaultTest";NOTEBOOK="qa.officeshell.labqa.NotebookUiTest";FORMAT="qa.officeshell.labqa.EpubPdfUiTest";XLSX="qa.officeshell.labqa.XlsxUiTest"
BASE="CASE_START SETUP_CONTEXT SETUP_EVIDENCE IDENTITY_PACKAGE IDENTITY_PERMISSIONS IDENTITY_APK IDENTITY_SIGNER IDENTITY_WEBVIEW".split()
SBASE=BASE+"SAF_CONTEXT SAF_CONTROL_INIT SAF_PREPARE SAF_GATE SAF_SOURCE SAF_MODE".split()
SEND="ORIGINAL_UNCHANGED BODY_COMPLETE CLEANUP COMPLETE".split()
SEQUENCES={
 DOCX:{
  "a_standardRunnerDiscoveryAndExactIdentity":BASE+["COMPLETE"],
  "b_exactGenericResolver":BASE+"RESOLVE_EXACT RESOLVE_GENERIC RESOLVE_UNRELATED RESOLVE_SEND COMPLETE".split(),
  "c_actualGrantedDocxVisibleEditSaveReopen":BASE+"LAUNCH_ORIGINAL EDITOR_READY DOCUMENT_VISIBLE EDIT_INPUT EDIT_VISIBLE IME_CHECK SOURCE_READ CONTROL_PREPARE SAVE_ENABLED PICKER_ROOT PICKER_SAVE SAVE_VERIFIED OUTPUT_DISCOVERY OUTPUT_READ OUTPUT_VERIFY ORIGINAL_UNCHANGED EVIDENCE_WRITE REOPEN_LAUNCH REOPEN_READY REOPEN_VISIBLE CLEANUP COMPLETE".split()},
 SAF:{
  "exactFixtureGrantNegativeThenPositive":SBASE+"SAF_GRANT_ABSENT SAF_NEGATIVE_READ SAF_GRANT_PRESENT SAF_POSITIVE_READ".split()+SEND,
  "grantedWriteRefusalDoesNotVerifyOrModifyOriginal":SBASE+"SAF_CREATE_OUTPUT SAF_SET_FAULT SAF_COPY SAF_GRANT_STILL_PRESENT SAF_OUTPUT_CHECK".split()+SEND,
  "readbackMismatchAndNondeletableOutputNeverVerify":SBASE+"SAF_CREATE_OUTPUT SAF_SET_FAULT SAF_COPY SAF_OUTPUT_CHECK".split()+SEND,
  "revokedDestinationRefusedBeforeWrite":SBASE+"SAF_CREATE_OUTPUT SAF_REVOKE SAF_COPY SAF_OUTPUT_CHECK".split()+SEND,
  "sameStagedBytesRetryInNewGrantedOutput":SBASE+"SAF_CREATE_OUTPUT SAF_SET_FAULT SAF_COPY SAF_OUTPUT_CHECK SAF_RETRY_MODE SAF_RETRY_CREATE SAF_RETRY_COPY SAF_RETRY_VERIFY".split()+SEND,
  "originalAndFileUriRefusedBeforeAnyWrite":SBASE+"SAF_GRANT_PRESENT SAF_REFUSE_ORIGINAL SAF_REFUSE_FILE".split()+SEND}}
SEQUENCES[NOTEBOOK]={
 "actualHandwritingUndoRedoErasePagesReopenAndExport":BASE+"NATIVE_CONTROL NATIVE_HOME NB_CREATE NB_STROKE NB_UNDO_REDO_ERASE NB_PAGES_NOTE NB_REOPEN NB_EXPORT NB_EXPORT_CONTROL NB_EXPORT_OPEN NB_EXPORT_PICKER_ROOT NB_EXPORT_FILENAME NB_EXPORT_PICKER_SAVE NB_EXPORT_STATUS NB_EXPORT_OUTPUT NB_EXPORT_GRANTS NB_EXPORT_READ NB_EXPORT_VERIFY NB_SOURCE_UNCHANGED CLEANUP COMPLETE".split(),
 "actualImportedEditableCopyKeepsOriginalAndExportsNew":BASE+"NATIVE_CONTROL NATIVE_HOME NB_CREATE NB_STROKE NB_PAGES_NOTE NB_EXPORT NB_EXPORT_CONTROL NB_EXPORT_OPEN NB_EXPORT_PICKER_ROOT NB_EXPORT_FILENAME NB_EXPORT_PICKER_SAVE NB_EXPORT_STATUS NB_EXPORT_OUTPUT NB_EXPORT_GRANTS NB_EXPORT_READ NB_EXPORT_VERIFY NB_IMPORT NB_EDIT_COPY NB_EXPORT_COPY NB_EXPORT_CONTROL NB_EXPORT_OPEN NB_EXPORT_PICKER_ROOT NB_EXPORT_FILENAME NB_EXPORT_PICKER_SAVE NB_EXPORT_STATUS NB_EXPORT_OUTPUT NB_EXPORT_GRANTS NB_EXPORT_READ NB_EXPORT_VERIFY NB_SOURCE_UNCHANGED CLEANUP COMPLETE".split()}
SEQUENCES[FORMAT]={
 "actualEpub3RtlReadEditSaveCopyReopen":BASE+"FORMAT_LAUNCH FORMAT_VISIBLE EPUB_VISIBLE_TITLE EPUB_VISIBLE_OLD EPUB_VISIBLE_RTL EPUB_CHAPTER_ONE_MENU EPUB_CHAPTER_TWO_SELECT EPUB_CHAPTER_TWO_VISIBLE EPUB_CHAPTER_TWO_MENU EPUB_CHAPTER_ONE_SELECT EPUB_CHAPTER_ONE_VISIBLE FORMAT_EDIT EPUB_EDIT_MODE EPUB_EDIT_OLD EPUB_EDIT_REPLACEMENT EPUB_EDIT_APPLY EPUB_EDIT_VERIFIED FORMAT_SAVE EPUB_SAVE_READY EPUB_SAVE_PICKER_FOREGROUND EPUB_SAVE_PICKER_ROOT EPUB_SAVE_FILENAME EPUB_SAVE_FILENAME_VALUE EPUB_SAVE_PICKER_CONFIRM EPUB_SAVE_STATUS EPUB_SAVE_OUTPUT EPUB_SAVE_GRANTS EPUB_SAVE_READ FORMAT_SOURCE_UNCHANGED FORMAT_VERIFY FORMAT_REOPEN EPUB_REOPEN_VISIBLE FORMAT_EVIDENCE COMPLETE".split(),
 "actualEpub2AndDrmRefused":BASE+"EPUB_REFUSAL_PREPARE_SURFACE FORMAT_LAUNCH FORMAT_REFUSAL_ONE EPUB_REFUSAL_ONE_VISIBLE EPUB_REFUSAL_ONE_NOSAVE FORMAT_REFUSAL_TWO EPUB_REFUSAL_TWO_VISIBLE EPUB_REFUSAL_TWO_NOSAVE FORMAT_SOURCE_UNCHANGED COMPLETE".split(),
 "actualSupportedPdfPreviewEditVerifySaveCopyReopen":BASE+"FORMAT_LAUNCH FORMAT_VISIBLE FORMAT_EDIT PDF_EDIT_SELECT PDF_EDIT_ORIGINAL PDF_EDIT_FIELD PDF_EDIT_VALUE PDF_EDIT_QUEUE PDF_EDIT_PENDING PDF_EDIT_QUEUED_VALUE FORMAT_NATIVE_VERIFY PDF_NATIVE_VERIFY_ACTION PDF_NATIVE_VERIFY_STATUS PDF_NATIVE_VERIFY_PREVIEW FORMAT_SAVE PDF_SAVE_READY PDF_SAVE_PICKER_FOREGROUND PDF_SAVE_PICKER_ROOT PDF_SAVE_FILENAME PDF_SAVE_FILENAME_VALUE PDF_SAVE_PICKER_CONFIRM PDF_SAVE_STATUS PDF_SAVE_OUTPUT PDF_SAVE_GRANTS PDF_SAVE_READ FORMAT_SOURCE_UNCHANGED FORMAT_VERIFY FORMAT_REOPEN PDF_REOPEN_NAME PDF_REOPEN_TITLE PDF_REOPEN_PAGE_ONE PDF_REOPEN_PREVIEW_ONE PDF_REOPEN_REFUSAL PDF_REOPEN_NOSAVE PDF_REOPEN_NEXT PDF_REOPEN_PAGE_TWO PDF_REOPEN_PREVIEW_TWO FORMAT_EVIDENCE COMPLETE".split(),
 "actualUnsupportedRotatedPdfReadOnlyPreview":BASE+"FORMAT_LAUNCH FORMAT_VISIBLE FORMAT_REFUSAL_ONE PDF_ROTATED_REFUSAL PDF_ROTATED_NOSAVE FORMAT_SOURCE_UNCHANGED COMPLETE".split(),
 "actualFakePdfRefused":BASE+"FORMAT_LAUNCH FORMAT_REFUSAL_ONE FORMAT_SOURCE_UNCHANGED COMPLETE".split()}
SEQUENCES[XLSX]={"actualXlsxNumericArabicRecalculateSaveCopyReopen":BASE+"XLSX_RESOLVE_EXACT XLSX_RESOLVE_GENERIC XLSX_RESOLVE_UNRELATED XLSX_RESOLVE_SEND XLSX_LAUNCH XLSX_READY XLSX_DATA_TAB XLSX_ORIGINAL_QUANTITY XLSX_ORIGINAL_AMOUNT XLSX_ORIGINAL_TOTAL XLSX_EDIT_QUANTITY XLSX_NUMERIC_RECOVERY_BASELINE XLSX_COMMIT_QUANTITY XLSX_NUMERIC_RECOVERY_TRANSITION XLSX_COMMIT_QUANTITY_VALUE XLSX_NUMERIC_RECOVERY XLSX_RECALC_AMOUNT XLSX_RECALC_TOTAL XLSX_EDIT_ARABIC XLSX_ARABIC_RECOVERY_BASELINE XLSX_COMMIT_ARABIC XLSX_ARABIC_RECOVERY_TRANSITION XLSX_COMMIT_ARABIC_VALUE XLSX_ARABIC_RECOVERY XLSX_SAVE_READY XLSX_PICKER_FOREGROUND XLSX_PICKER_ROOT XLSX_PICKER_FILENAME XLSX_PICKER_FILENAME_VALUE XLSX_PICKER_CONFIRM XLSX_SAVE_STATUS XLSX_OUTPUT_COUNT XLSX_OUTPUT_GRANTS XLSX_OUTPUT_READ XLSX_VERIFY XLSX_SOURCE_UNCHANGED XLSX_REOPEN XLSX_REOPEN_READY XLSX_REOPEN_QUANTITY XLSX_REOPEN_AMOUNT XLSX_REOPEN_TOTAL XLSX_REOPEN_ARABIC XLSX_REOPEN_SECOND XLSX_EVIDENCE COMPLETE".split()}
EXPECTED={k:set(v) for k,v in SEQUENCES.items()}
LABELS={DOCX:{"a_standardRunnerDiscoveryAndExactIdentity":"Identity","b_exactGenericResolver":"Resolver","c_actualGrantedDocxVisibleEditSaveReopen":"Edit/save/reopen"},
        SAF:{"exactFixtureGrantNegativeThenPositive":"Source grant","grantedWriteRefusalDoesNotVerifyOrModifyOriginal":"Write refusal","readbackMismatchAndNondeletableOutputNeverVerify":"Readback mismatch","revokedDestinationRefusedBeforeWrite":"Revoked destination","sameStagedBytesRetryInNewGrantedOutput":"Same-stage retry","originalAndFileUriRefusedBeforeAnyWrite":"Original/file URI refusal"}}
LABELS[NOTEBOOK]={"actualHandwritingUndoRedoErasePagesReopenAndExport":"Ink/pages/reopen/export","actualImportedEditableCopyKeepsOriginalAndExportsNew":"Import/edit/new copy"}
LABELS[FORMAT]={"actualEpub3RtlReadEditSaveCopyReopen":"EPUB3 edit/save/reopen","actualEpub2AndDrmRefused":"EPUB2/DRM refusal","actualSupportedPdfPreviewEditVerifySaveCopyReopen":"PDF scoped edit/save/reopen","actualUnsupportedRotatedPdfReadOnlyPreview":"Rotated PDF read-only","actualFakePdfRefused":"Fake PDF refusal"}
LABELS[XLSX]={"actualXlsxNumericArabicRecalculateSaveCopyReopen":"XLSX numeric/Arabic edit, recalc, save/reopen"}
REASONS=set("NONE ASSERTION_REJECTED SECURITY_DENIED IO_FAILURE REFLECTION_FAILURE INTERRUPTED UNEXPECTED_FAILURE UI_NODE_STALE ASSUMPTION_SKIPPED CONTEXT_MISSING EVIDENCE_UNAVAILABLE PACKAGE_MISMATCH NETWORK_PERMISSION_PRESENT APK_HASH_MISMATCH SIGNER_MISMATCH WEBVIEW_UNAVAILABLE RESOLVER_MISSING UNRELATED_RESOLVED LAUNCH_FAILED LAUNCH_SHELL_API_UNSUPPORTED LAUNCH_SHELL_IO LAUNCH_SHELL_PERMISSION LAUNCH_SHELL_COMPONENT LAUNCH_SHELL_REJECTED LAUNCH_SHELL_RESULT LAUNCH_SHELL_TIMEOUT LAUNCH_SHELL_OUTPUT_LIMIT HELPER_RECEIPT_DENIED HELPER_RECEIPT_UNAVAILABLE HELPER_RECEIPT_FAILED HELPER_ACK_TIMEOUT HELPER_INVALID_REQUEST HELPER_SOURCE_PREPARE_FAILED HELPER_CONTROL_GRANT_DENIED HELPER_CONTROL_GRANT_FAILED HELPER_TARGET_START_DENIED HELPER_TARGET_START_FAILED LAUNCH_SOURCE_GRANT_MISSING LAUNCH_SOURCE_READ_FAILED LAUNCH_SOURCE_READ_TIMEOUT LAUNCH_SOURCE_BYTES_MISMATCH EDITOR_FAILED EDITOR_READY_TIMEOUT DOCUMENT_NAME_MISSING NODE_TIMEOUT NODE_GEOMETRY CONTROL_MISSING CONTROL_DISABLED CONTROL_LABEL WEB_SURFACE_MISSING INPUT_FAILED PICKER_ROOT_MISSING SAVE_STATUS_ABSENT OUTPUT_COUNT OUTPUT_NAME_INVALID CONTENT_REJECTED ORIGINAL_CHANGED SOURCE_GRANT_MISMATCH DESTINATION_GRANT_MISMATCH GATE_RESULT_MISMATCH SAF_CONTROL_RECEIPT_FAILED SAF_CONTROL_ACK_TIMEOUT SAF_CONTROL_GRANT_MISSING SAF_PREPARE_FAILED SAF_SOURCE_MISMATCH SAF_STALE_GRANT".split())
NB_HOME_REASONS=set("NB_HOME_LAUNCH_FOREGROUND_CHANGED NB_HOME_LAUNCH_RESUMED_AMBIGUOUS NB_HOME_LAUNCH_RESUMED_FOCUS_FOREIGN NB_HOME_LAUNCH_RESUMED_NO_FOCUS NB_HOME_LAUNCH_HARNESS_FOREGROUND NB_HOME_LAUNCH_OTHER_FOREGROUND NB_HOME_LAUNCH_LIFECYCLE_UNAVAILABLE NB_HOME_TAP_IDENTITY NB_HOME_TAP_STALE NB_HOME_PRE_FOREIGN NB_HOME_PRE_STALE NB_HOME_PRE_FRESH_CHANGED NB_HOME_PRE_HOME_STILL NB_HOME_PRE_LIBRARY_CONFLICT NB_HOME_PRE_EDITOR_STILL NB_HOME_PRE_ROOT_ABSENT NB_HOME_PRE_ROOT_AMBIGUOUS NB_HOME_PRE_ROOT_BAD_LABEL NB_HOME_PRE_ROOT_BAD_GEOMETRY NB_HOME_PRE_ROOT_DISABLED NB_HOME_PRE_ROOT_NOT_CLICKABLE NB_HOME_PRE_ROOT_BAD_CHILD NB_HOME_PRE_NAV_ABSENT NB_HOME_PRE_NAV_AMBIGUOUS NB_HOME_PRE_NAV_BAD_LABEL NB_HOME_PRE_NAV_BAD_GEOMETRY NB_HOME_PRE_NAV_DISABLED NB_HOME_PRE_NAV_NOT_CLICKABLE NB_HOME_PRE_NAV_BAD_CHILD NB_HOME_PRE_CREATE_ABSENT NB_HOME_PRE_CREATE_AMBIGUOUS NB_HOME_PRE_CREATE_BAD_LABEL NB_HOME_PRE_CREATE_BAD_GEOMETRY NB_HOME_PRE_CREATE_DISABLED NB_HOME_PRE_CREATE_NOT_CLICKABLE NB_HOME_PRE_CREATE_BAD_CHILD NB_HOME_PRE_IMPORT_ABSENT NB_HOME_PRE_IMPORT_AMBIGUOUS NB_HOME_PRE_IMPORT_BAD_LABEL NB_HOME_PRE_IMPORT_BAD_GEOMETRY NB_HOME_PRE_IMPORT_DISABLED NB_HOME_PRE_IMPORT_NOT_CLICKABLE NB_HOME_PRE_IMPORT_BAD_CHILD NB_HOME_PRE_EDITOR_LIBRARY_ABSENT NB_HOME_PRE_EDITOR_LIBRARY_AMBIGUOUS NB_HOME_PRE_EDITOR_LIBRARY_BAD_LABEL NB_HOME_PRE_EDITOR_LIBRARY_BAD_GEOMETRY NB_HOME_PRE_EDITOR_LIBRARY_DISABLED NB_HOME_PRE_EDITOR_LIBRARY_NOT_CLICKABLE NB_HOME_PRE_EDITOR_LIBRARY_BAD_CHILD NB_HOME_PRE_EDITOR_SAVE_ABSENT NB_HOME_PRE_EDITOR_SAVE_AMBIGUOUS NB_HOME_PRE_EDITOR_SAVE_BAD_LABEL NB_HOME_PRE_EDITOR_SAVE_BAD_GEOMETRY NB_HOME_PRE_EDITOR_SAVE_DISABLED NB_HOME_PRE_EDITOR_SAVE_NOT_CLICKABLE NB_HOME_PRE_EDITOR_SAVE_BAD_CHILD NB_HOME_PRE_EDITOR_CLEAN_ABSENT NB_HOME_PRE_EDITOR_CLEAN_AMBIGUOUS NB_HOME_PRE_EDITOR_CLEAN_BAD_LABEL NB_HOME_PRE_EDITOR_CLEAN_BAD_GEOMETRY NB_HOME_PRE_EDITOR_CLEAN_DISABLED NB_HOME_PRE_EDITOR_CLEAN_NOT_CLICKABLE NB_HOME_PRE_EDITOR_CLEAN_BAD_CHILD NB_HOME_POST_FOREIGN NB_HOME_POST_STALE NB_HOME_POST_FRESH_CHANGED NB_HOME_POST_HOME_STILL NB_HOME_POST_LIBRARY_CONFLICT NB_HOME_POST_EDITOR_STILL NB_HOME_POST_ROOT_ABSENT NB_HOME_POST_ROOT_AMBIGUOUS NB_HOME_POST_ROOT_BAD_LABEL NB_HOME_POST_ROOT_BAD_GEOMETRY NB_HOME_POST_ROOT_DISABLED NB_HOME_POST_ROOT_NOT_CLICKABLE NB_HOME_POST_ROOT_BAD_CHILD NB_HOME_POST_NAV_ABSENT NB_HOME_POST_NAV_AMBIGUOUS NB_HOME_POST_NAV_BAD_LABEL NB_HOME_POST_NAV_BAD_GEOMETRY NB_HOME_POST_NAV_DISABLED NB_HOME_POST_NAV_NOT_CLICKABLE NB_HOME_POST_NAV_BAD_CHILD NB_HOME_POST_CREATE_ABSENT NB_HOME_POST_CREATE_AMBIGUOUS NB_HOME_POST_CREATE_BAD_LABEL NB_HOME_POST_CREATE_BAD_GEOMETRY NB_HOME_POST_CREATE_DISABLED NB_HOME_POST_CREATE_NOT_CLICKABLE NB_HOME_POST_CREATE_BAD_CHILD NB_HOME_POST_IMPORT_ABSENT NB_HOME_POST_IMPORT_AMBIGUOUS NB_HOME_POST_IMPORT_BAD_LABEL NB_HOME_POST_IMPORT_BAD_GEOMETRY NB_HOME_POST_IMPORT_DISABLED NB_HOME_POST_IMPORT_NOT_CLICKABLE NB_HOME_POST_IMPORT_BAD_CHILD NB_HOME_POST_EDITOR_LIBRARY_ABSENT NB_HOME_POST_EDITOR_LIBRARY_AMBIGUOUS NB_HOME_POST_EDITOR_LIBRARY_BAD_LABEL NB_HOME_POST_EDITOR_LIBRARY_BAD_GEOMETRY NB_HOME_POST_EDITOR_LIBRARY_DISABLED NB_HOME_POST_EDITOR_LIBRARY_NOT_CLICKABLE NB_HOME_POST_EDITOR_LIBRARY_BAD_CHILD NB_HOME_POST_EDITOR_SAVE_ABSENT NB_HOME_POST_EDITOR_SAVE_AMBIGUOUS NB_HOME_POST_EDITOR_SAVE_BAD_LABEL NB_HOME_POST_EDITOR_SAVE_BAD_GEOMETRY NB_HOME_POST_EDITOR_SAVE_DISABLED NB_HOME_POST_EDITOR_SAVE_NOT_CLICKABLE NB_HOME_POST_EDITOR_SAVE_BAD_CHILD NB_HOME_POST_EDITOR_CLEAN_ABSENT NB_HOME_POST_EDITOR_CLEAN_AMBIGUOUS NB_HOME_POST_EDITOR_CLEAN_BAD_LABEL NB_HOME_POST_EDITOR_CLEAN_BAD_GEOMETRY NB_HOME_POST_EDITOR_CLEAN_DISABLED NB_HOME_POST_EDITOR_CLEAN_NOT_CLICKABLE NB_HOME_POST_EDITOR_CLEAN_BAD_CHILD".split())
REASONS|=NB_HOME_REASONS
NB_PICKER_REASONS=set("NB_PICKER_LIST_OFFSCREEN NB_PICKER_ROOT_NO_ACTION NB_PICKER_DRAWER_NO_ACTION NB_PICKER_FOREGROUND_APP NB_PICKER_FOREGROUND_OTHER NB_PICKER_FOREGROUND_CHANGED NB_PICKER_LIST_AMBIGUOUS NB_PICKER_LIST_DISABLED NB_PICKER_LIST_ABSENT_AFTER_DRAWER NB_PICKER_ROOT_ABSENT NB_PICKER_ROOT_AMBIGUOUS NB_PICKER_ROOT_GEOMETRY NB_PICKER_ROOT_DISABLED NB_PICKER_DRAWER_ABSENT NB_PICKER_DRAWER_AMBIGUOUS NB_PICKER_DRAWER_GEOMETRY NB_PICKER_DRAWER_DISABLED NB_PICKER_STALE NB_PICKER_FRESH_CHANGED NB_PICKER_ACTION_STALE".split())
NB_PICKER_STAGES={"NB_EXPORT_PICKER_ROOT","NB_IMPORT"}
REASONS|=NB_PICKER_REASONS
EPUB_REFUSAL_REASONS=set("EPUB_REFUSAL_EXPECTED_PROJECTION EPUB_REFUSAL_EMPTY_ERROR EPUB_REFUSAL_RECOVERY_ERROR EPUB_REFUSAL_RECOVERY_TAB_PENDING EPUB_REFUSAL_RECOVERY_TAB_CHECKPOINT EPUB_REFUSAL_RECOVERY_TABS_UNAVAILABLE EPUB_REFUSAL_RECOVERY_TAB_LIMIT EPUB_REFUSAL_RECOVERY_SESSION_LIMIT EPUB_REFUSAL_RECOVERY_INDEX_IN_USE EPUB_REFUSAL_RECOVERY_SESSION_OPEN EPUB_REFUSAL_SOURCE_ERROR EPUB_REFUSAL_ZIP_ERROR EPUB_REFUSAL_FOREGROUND EPUB_REFUSAL_RETAINED_ROOT EPUB_REFUSAL_HOME_ROOT EPUB_REFUSAL_WRONG_SURFACE EPUB_REFUSAL_RETAINED_TITLE EPUB_REFUSAL_RETAINED_BUSY_OR_STATE EPUB_REFUSAL_RETAINED_SAVE EPUB_REFUSAL_RETAINED_MESSAGE EPUB_REFUSAL_HOME_CONTENT EPUB_REFUSAL_HOME_NOT_READY EPUB_REFUSAL_EARLIER_BANNER EPUB_REFUSAL_BANNER_AMBIGUOUS EPUB_REFUSAL_OTHER_BANNER EPUB_REFUSAL_BANNER_MISSING EPUB_REFUSAL_BANNER_CHANGED EPUB_REFUSAL_ENABLED_SAVE".split())
EPUB_REFUSAL_STAGES={"EPUB_REFUSAL_ONE_VISIBLE","EPUB_REFUSAL_ONE_NOSAVE","EPUB_REFUSAL_TWO_VISIBLE","EPUB_REFUSAL_TWO_NOSAVE"}
REASONS|=EPUB_REFUSAL_REASONS
EPUB_FIELD_REASONS=set("EPUB_FIELD_FOREGROUND EPUB_FIELD_ROOT_MISSING EPUB_FIELD_ROOT_AMBIGUOUS EPUB_FIELD_PANE_AMBIGUOUS EPUB_FIELD_PANE_DISABLED EPUB_FIELD_MODE_AMBIGUOUS EPUB_FIELD_MODE_GEOMETRY EPUB_FIELD_PAIR_EXTRA EPUB_FIELD_SCROLL_PREACTION_UNSTABLE EPUB_FIELD_POST_EDITOR_IDENTITY EPUB_FIELD_EDITOR_IDENTITY EPUB_FIELD_PANE_MISSING EPUB_FIELD_MODE_MISSING EPUB_FIELD_PAIR_COUNT EPUB_FIELD_PAIR_GEOMETRY EPUB_FIELD_PAIR_DISABLED EPUB_FIELD_PAIR_LABELS EPUB_FIELD_PAIR_VALUE EPUB_FIELD_PAIR_NOT_WITNESSED EPUB_FIELD_PAIR_UNSTABLE EPUB_FIELD_POST_VALUE_MISSING EPUB_FIELD_POST_VALUE_AMBIGUOUS EPUB_FIELD_POST_VALUE_DISABLED EPUB_FIELD_POST_VALUE_UNSTABLE EPUB_FIELD_PREINPUT_STALE EPUB_FIELD_SCROLL_ATTEMPT_STALE EPUB_FIELD_INPUT_ATTEMPT_STALE EPUB_FIELD_VALUE_STALE".split())
EPUB_FIELD_STAGES={"EPUB_EDIT_OLD","EPUB_EDIT_REPLACEMENT"}
REASONS|=EPUB_FIELD_REASONS
PDF_SAVE_STAGES=set("PDF_SAVE_READY PDF_SAVE_PICKER_FOREGROUND PDF_SAVE_PICKER_ROOT PDF_SAVE_FILENAME PDF_SAVE_FILENAME_VALUE PDF_SAVE_PICKER_CONFIRM PDF_SAVE_STATUS PDF_SAVE_OUTPUT PDF_SAVE_GRANTS PDF_SAVE_READ".split())
PDF_SAVE_REASON_STAGES={
    "PDF_SAVE_FOREGROUND":set("PDF_SAVE_READY PDF_SAVE_PICKER_ROOT PDF_SAVE_FILENAME PDF_SAVE_FILENAME_VALUE PDF_SAVE_PICKER_CONFIRM PDF_SAVE_STATUS".split()),
    "PDF_SAVE_CONTROL_GEOMETRY":set("PDF_SAVE_READY PDF_SAVE_PICKER_ROOT PDF_SAVE_FILENAME PDF_SAVE_FILENAME_VALUE PDF_SAVE_PICKER_CONFIRM PDF_SAVE_STATUS".split()),
    "PDF_SAVE_CONTROL_IDENTITY":set("PDF_SAVE_READY PDF_SAVE_PICKER_ROOT PDF_SAVE_FILENAME PDF_SAVE_FILENAME_VALUE PDF_SAVE_PICKER_CONFIRM PDF_SAVE_STATUS".split()),
    "PDF_SAVE_CONTROL_DISABLED":set("PDF_SAVE_READY PDF_SAVE_PICKER_ROOT PDF_SAVE_FILENAME PDF_SAVE_FILENAME_VALUE PDF_SAVE_PICKER_CONFIRM PDF_SAVE_STATUS".split()),
    "PDF_SAVE_PREINPUT_STALE":set("PDF_SAVE_READY PDF_SAVE_PICKER_ROOT PDF_SAVE_FILENAME PDF_SAVE_FILENAME_VALUE PDF_SAVE_PICKER_CONFIRM PDF_SAVE_STATUS".split()),
    "PDF_SAVE_FRESH_CHANGED":set("PDF_SAVE_READY PDF_SAVE_PICKER_ROOT PDF_SAVE_FILENAME PDF_SAVE_FILENAME_VALUE PDF_SAVE_PICKER_CONFIRM PDF_SAVE_STATUS".split()),
    "PDF_SAVE_EDITOR_ROOT":set("PDF_SAVE_READY PDF_SAVE_STATUS".split()),
    "PDF_SAVE_EDITOR_IDENTITY":set("PDF_SAVE_READY PDF_SAVE_STATUS".split()),
    "PDF_SAVE_EDITOR_BUSY":set("PDF_SAVE_READY PDF_SAVE_STATUS".split()),
    "PDF_SAVE_EDITOR_STATE":set("PDF_SAVE_READY PDF_SAVE_STATUS".split()),
    "PDF_SAVE_EDITOR_MESSAGE":set("PDF_SAVE_READY PDF_SAVE_STATUS".split()),
    "PDF_SAVE_PICKER_FOREGROUND_CHANGED":set("PDF_SAVE_PICKER_ROOT".split()),
    "PDF_SAVE_PICKER_LIST_AMBIGUOUS":set("PDF_SAVE_PICKER_ROOT".split()),
    "PDF_SAVE_PICKER_LIST_DISABLED":set("PDF_SAVE_PICKER_ROOT".split()),
    "PDF_SAVE_PICKER_LIST_OFFSCREEN":set("PDF_SAVE_PICKER_ROOT".split()),
    "PDF_SAVE_PICKER_LIST_ABSENT_AFTER_DRAWER":set("PDF_SAVE_PICKER_ROOT".split()),
    "PDF_SAVE_PICKER_ROOT_ABSENT":set("PDF_SAVE_PICKER_ROOT".split()),
    "PDF_SAVE_PICKER_ROOT_AMBIGUOUS":set("PDF_SAVE_PICKER_ROOT".split()),
    "PDF_SAVE_PICKER_ROOT_GEOMETRY":set("PDF_SAVE_PICKER_ROOT".split()),
    "PDF_SAVE_PICKER_ROOT_DISABLED":set("PDF_SAVE_PICKER_ROOT".split()),
    "PDF_SAVE_PICKER_ROOT_NO_ACTION":set("PDF_SAVE_PICKER_ROOT".split()),
    "PDF_SAVE_PICKER_DRAWER_ABSENT":set("PDF_SAVE_PICKER_ROOT".split()),
    "PDF_SAVE_PICKER_DRAWER_AMBIGUOUS":set("PDF_SAVE_PICKER_ROOT".split()),
    "PDF_SAVE_PICKER_DRAWER_GEOMETRY":set("PDF_SAVE_PICKER_ROOT".split()),
    "PDF_SAVE_PICKER_DRAWER_DISABLED":set("PDF_SAVE_PICKER_ROOT".split()),
    "PDF_SAVE_PICKER_DRAWER_NO_ACTION":set("PDF_SAVE_PICKER_ROOT".split()),
    "PDF_SAVE_DRAWER_TAP_STALE":set("PDF_SAVE_PICKER_ROOT".split()),
    "PDF_SAVE_ROOT_TAP_STALE":set("PDF_SAVE_PICKER_ROOT".split()),
    "PDF_SAVE_PICKER_APP":set("PDF_SAVE_PICKER_FOREGROUND".split()),
    "PDF_SAVE_PICKER_FOREIGN":set("PDF_SAVE_PICKER_FOREGROUND".split()),
    "PDF_SAVE_CONTROL_ABSENT":set("PDF_SAVE_FILENAME PDF_SAVE_FILENAME_VALUE PDF_SAVE_PICKER_CONFIRM".split()),
    "PDF_SAVE_CONTROL_AMBIGUOUS":set("PDF_SAVE_FILENAME PDF_SAVE_FILENAME_VALUE PDF_SAVE_PICKER_CONFIRM".split()),
    "PDF_SAVE_FILENAME_VALUE":set("PDF_SAVE_FILENAME PDF_SAVE_FILENAME_VALUE PDF_SAVE_PICKER_CONFIRM".split()),
    "PDF_SAVE_ACTION_STALE":set("PDF_SAVE_READY PDF_SAVE_FILENAME PDF_SAVE_PICKER_CONFIRM".split()),
}
REASONS|=set(PDF_SAVE_REASON_STAGES)
EPUB_APPLY_REASONS=set("EPUB_APPLY_FOREGROUND EPUB_APPLY_EDITOR_IDENTITY EPUB_APPLY_EDITOR_STATE EPUB_APPLY_PANE EPUB_APPLY_MODE EPUB_APPLY_VALUES EPUB_APPLY_LABEL_AMBIGUOUS EPUB_APPLY_LABEL_MISSING EPUB_APPLY_CONTROL_DISABLED EPUB_APPLY_CONTROL_GEOMETRY EPUB_APPLY_FRESH_CHANGED EPUB_APPLY_SCROLL_PREACTION EPUB_APPLY_PREINPUT_STALE EPUB_APPLY_ACTION_STALE EPUB_APPLY_SCROLL_STALE".split())
REASONS|=EPUB_APPLY_REASONS
EPUB_REOPEN_REASONS=set("EPUB_REOPEN_LABEL_MISSING EPUB_REOPEN_LABEL_AMBIGUOUS EPUB_REOPEN_SCROLL_PREACTION EPUB_REOPEN_OBSERVATION_STALE EPUB_REOPEN_SCROLL_STALE".split())
REASONS|=EPUB_REOPEN_REASONS
EPUB_SAVE_STAGES={stage.replace("PDF_SAVE_","EPUB_SAVE_",1) for stage in PDF_SAVE_STAGES}
EPUB_SAVE_REASON_STAGES={reason.replace("PDF_SAVE_","EPUB_SAVE_",1):{stage.replace("PDF_SAVE_","EPUB_SAVE_",1) for stage in stages} for reason,stages in PDF_SAVE_REASON_STAGES.items()}
# Applied-status observation is read-only; no attempted-action/picker
# reason can be accepted before its own exact stage.
for reason in ("FOREGROUND","CONTROL_GEOMETRY","CONTROL_IDENTITY","CONTROL_DISABLED","PREINPUT_STALE","FRESH_CHANGED","EDITOR_ROOT","EDITOR_IDENTITY","EDITOR_BUSY","EDITOR_STATE","EDITOR_MESSAGE"):
    EPUB_SAVE_REASON_STAGES["EPUB_SAVE_"+reason].add("EPUB_EDIT_VERIFIED")
EPUB_SAVE_PICKER_APP_REASONS=set("EPUB_SAVE_PICKER_APP_HOME_SURFACE EPUB_SAVE_PICKER_APP_RECOVERY_FLUSH_FAILED EPUB_SAVE_PICKER_APP_EXPORT_REJECTED EPUB_SAVE_PICKER_APP_DOCUMENT_CHANGED EPUB_SAVE_PICKER_APP_NO_EXPORT EPUB_SAVE_PICKER_APP_PROVIDER_FAILED EPUB_SAVE_PICKER_APP_SAF_NOT_VERIFIED EPUB_SAVE_PICKER_APP_SAF_REFUSED EPUB_SAVE_PICKER_APP_SAVED_WITHOUT_PICKER EPUB_SAVE_PICKER_APP_SAVED_EARLIER EPUB_SAVE_PICKER_APP_OTHER_MESSAGE EPUB_SAVE_PICKER_APP_STATE_UNKNOWN EPUB_SAVE_PICKER_APP_INCONSISTENT EPUB_SAVE_PICKER_APP_WORKING_CHECKPOINT EPUB_SAVE_PICKER_APP_WORKING_PROGRESS EPUB_SAVE_PICKER_APP_WORKING_NO_PROGRESS EPUB_SAVE_PICKER_APP_DIRTY_SAVE_DISABLED EPUB_SAVE_PICKER_APP_DIRTY_RECOVERY_VERIFIED EPUB_SAVE_PICKER_APP_DIRTY_RECOVERY_FAILED EPUB_SAVE_PICKER_APP_DIRTY_RECOVERY_PENDING EPUB_SAVE_PICKER_APP_DIRTY_RECOVERY_CHECKPOINT EPUB_SAVE_PICKER_APP_DIRTY_APPLIED EPUB_SAVE_PICKER_APP_APPLIED_CLEAN EPUB_SAVE_PICKER_APP_FOREGROUND_CHANGED EPUB_SAVE_PICKER_APP_ROOT_AMBIGUOUS EPUB_SAVE_PICKER_APP_ROOT_MISSING EPUB_SAVE_PICKER_APP_DOCUMENT_IDENTITY EPUB_SAVE_PICKER_APP_STATE_UNAVAILABLE EPUB_SAVE_PICKER_APP_MESSAGE_UNAVAILABLE EPUB_SAVE_PICKER_APP_SAVE_CONTROL EPUB_SAVE_PICKER_APP_PROGRESS_UNAVAILABLE EPUB_SAVE_PICKER_APP_RECOVERY_AMBIGUOUS EPUB_SAVE_PICKER_APP_OBSERVATION_STALE EPUB_SAVE_PICKER_APP_OBSERVATION_CHANGED".split())
EPUB_SAVE_REASON_STAGES.update({reason:{"EPUB_SAVE_PICKER_FOREGROUND"} for reason in EPUB_SAVE_PICKER_APP_REASONS})
REASONS|=set(EPUB_SAVE_REASON_STAGES)
XLSX_AX_STAGES=set("XLSX_DATA_TAB XLSX_ORIGINAL_QUANTITY XLSX_ORIGINAL_AMOUNT XLSX_ORIGINAL_TOTAL XLSX_EDIT_QUANTITY XLSX_COMMIT_QUANTITY XLSX_COMMIT_QUANTITY_VALUE XLSX_RECALC_AMOUNT XLSX_RECALC_TOTAL XLSX_EDIT_ARABIC XLSX_COMMIT_ARABIC XLSX_COMMIT_ARABIC_VALUE XLSX_REOPEN_READY XLSX_REOPEN_QUANTITY XLSX_REOPEN_AMOUNT XLSX_REOPEN_TOTAL XLSX_REOPEN_ARABIC XLSX_REOPEN_SECOND".split())
XLSX_AX_ACTION_STAGES=XLSX_AX_STAGES-{"XLSX_DATA_TAB","XLSX_REOPEN_READY","XLSX_COMMIT_QUANTITY_VALUE","XLSX_COMMIT_ARABIC_VALUE"}
XLSX_ACTION_STAGES=XLSX_AX_ACTION_STAGES|{"XLSX_SAVE_READY","XLSX_PICKER_ROOT","XLSX_PICKER_FILENAME","XLSX_PICKER_CONFIRM"}
XLSX_REASON_STAGES={reason:XLSX_AX_STAGES.copy() for reason in "XLSX_AX_FOREGROUND XLSX_AX_LIMIT XLSX_AX_WEB_MISSING XLSX_AX_WEB_AMBIGUOUS XLSX_AX_CONTROL_MISSING XLSX_AX_CONTROL_AMBIGUOUS XLSX_AX_CONTROL_DISABLED XLSX_AX_VALUE XLSX_AX_FOCUS XLSX_AX_TAB_STATE XLSX_AX_EDITOR_IDENTITY XLSX_AX_STALE XLSX_AX_CHANGED XLSX_AX_ACTION_UNAVAILABLE".split()}
XLSX_REASON_STAGES["XLSX_AX_ACTION_UNAVAILABLE"]=XLSX_AX_ACTION_STAGES.copy()
XLSX_REASON_STAGES["XLSX_AX_TAB_STATE"]={"XLSX_DATA_TAB","XLSX_REOPEN_READY","XLSX_REOPEN_SECOND"}
XLSX_REASON_STAGES.update({
    "XLSX_ACTION_FAILED":XLSX_ACTION_STAGES.copy(),"XLSX_ACTION_STALE":XLSX_ACTION_STAGES.copy(),
    "XLSX_EDITOR_NOT_READY":{"XLSX_READY","XLSX_ORIGINAL_TOTAL","XLSX_REOPEN_READY"},
    "XLSX_RECOVERY_BASELINE_UNAVAILABLE":{"XLSX_NUMERIC_RECOVERY_BASELINE","XLSX_ARABIC_RECOVERY_BASELINE"},
    "XLSX_COMMIT_PREFLIGHT_EXPIRED":{"XLSX_COMMIT_QUANTITY","XLSX_COMMIT_ARABIC"},
    "XLSX_RECOVERY_TRANSITION_UNOBSERVED":{"XLSX_NUMERIC_RECOVERY_TRANSITION","XLSX_ARABIC_RECOVERY_TRANSITION"},
    "XLSX_RECOVERY_NOT_VERIFIED":{"XLSX_NUMERIC_RECOVERY","XLSX_ARABIC_RECOVERY"},
    "XLSX_SAVE_NOT_READY":{"XLSX_SAVE_READY"},
    "XLSX_PICKER_FOREGROUND_UNAVAILABLE":{"XLSX_PICKER_FOREGROUND"},
    "XLSX_PICKER_ROOT_UNAVAILABLE":{"XLSX_PICKER_ROOT"},
    "XLSX_PICKER_FILENAME_UNAVAILABLE":{"XLSX_PICKER_FILENAME","XLSX_PICKER_FILENAME_VALUE"},
    "XLSX_PICKER_CONFIRM_UNAVAILABLE":{"XLSX_PICKER_CONFIRM"},
})
REASONS|=set(XLSX_REASON_STAGES)
CASE_STATES={"NOT_STARTED","PASSED","FAILED","SKIPPED","INCOMPLETE","UNVERIFIED"}
SUMMARY_REASONS=REASONS|{"NOT_STARTED","UNTRACED_FAILURE","INCOMPLETE","PROTOCOL_INVALID"}
COMMANDS={"OK","TIMEOUT","ADB_COMMAND_EXIT"};RESULTS={"PASS","TEST_FAILURE","RUNNER_ERROR","PARSER_REFUSAL","TIMEOUT","ADB_COMMAND_EXIT"}
PROTOCOLS={"COMPLETE","VALID_PREFIX","INVALID","UNAVAILABLE"}
NATIVE_STATES={"LOADING_MODULE","OPENING_DOCUMENT","WAITING_FOR_SURFACE","READY","FAILED","NO_EVENTS","UNAVAILABLE","NOT_APPLICABLE"}
NATIVE_FAILURES={"NONE","NO_EVENTS","UNAVAILABLE","NOT_APPLICABLE","OPEN_FAILED","OPEN_EVAL","TIMEOUT","MODULE_ERROR","RENDERER_GONE","STAGED_READ","ASSET_MISSING","WEBVIEW_SETUP","STAGED_MISSING","MAIN_LOAD","LOCAL_LOAD","LOCAL_HTTP"}
TRACE_KEYS={"office_protocol","office_group","office_case","office_event","office_stage","office_reason"}
MAX_RAW=2*1024*1024;MAX_SUMMARY=8192

def need(ok,msg="Instrumentation protocol refused"):
    if not ok:raise AssertionError(msg)

def group(klass):return "DOCX" if klass==DOCX else "SAF" if klass==SAF else "NOTEBOOK" if klass==NOTEBOOK else "FORMAT" if klass==FORMAT else "XLSX"
def empty(klass,rc):
    return {"schema":1,"group":group(klass),"command":"OK" if rc==0 else "TIMEOUT" if rc==124 else "ADB_COMMAND_EXIT","result":"PARSER_REFUSAL","protocol":"UNAVAILABLE","passed":0,
            "cases":{n:{"state":"NOT_STARTED","stage":"NOT_STARTED","reason":"NOT_STARTED"} for n in SEQUENCES[klass]},
            "native_state":"NOT_APPLICABLE" if klass!=DOCX else "UNAVAILABLE","native_failure":"NOT_APPLICABLE" if klass!=DOCX else "UNAVAILABLE"}

def native_summary(raw):
    if raw is None:return "UNAVAILABLE","UNAVAILABLE"
    state="NO_EVENTS";failure="NO_EVENTS"
    for line in raw.splitlines():
        # Only existing fixed app tag+message forms; no log content is forwarded.
        match=re.fullmatch(r".*?OfflineOfficeWeb:\s*DOCX state=([A-Z_]+)\s*",line)
        if match and match[1] in NATIVE_STATES-{"NO_EVENTS","UNAVAILABLE","NOT_APPLICABLE"}:
            state=match[1]
            if state=="LOADING_MODULE":failure="NONE"
        match=re.fullmatch(r".*?OfflineOfficeWeb:\s*DOCX failure=([A-Z_]+(?:_-?\d{1,5})?)\s*",line)
        if match:
            value=match[1]
            if value in NATIVE_FAILURES-{"NONE","NO_EVENTS","UNAVAILABLE","NOT_APPLICABLE"}:failure=value
            else:
                numbered=re.fullmatch(r"(MAIN_LOAD|LOCAL_LOAD|LOCAL_HTTP)_-?\d{1,5}",value)
                if numbered:failure=numbered[1]
    return state,failure

def diagnose(raw,count,klass,rc=0,native=None):
    need(klass in EXPECTED and count==len(EXPECTED[klass]) and type(rc) is int and 0<=rc<=255)
    report=empty(klass,rc)
    if klass==DOCX:report["native_state"],report["native_failure"]=native_summary(native)
    # Nothing from raw text may be returned except mapped enum values.
    if raw is None or len(raw)>MAX_RAW:
        report["result"]=report["command"] if rc else "PARSER_REFUSAL"
        return report
    cases=report["cases"];active=None;bundle={};started=set();completed=set();trace_terminal=None;index=-1;ok=[];terminal=[];last_completion=-1
    runner_error=bool(re.search(r"INSTRUMENTATION_FAILED|INSTRUMENTATION_ABORTED|Process crashed|shortMsg=",raw,re.I))
    test_error=bool(re.search(r"FAILURES!!!",raw,re.I))
    try:
        for ln,line in enumerate(raw.splitlines()):
            line=line.strip()
            m=re.fullmatch(r"OK \((\d+) tests?\)",line)
            if m:ok.append((ln,int(m[1])));continue
            m=re.fullmatch(r"INSTRUMENTATION_CODE: (-?\d+)",line)
            if m:terminal.append((ln,int(m[1])));continue
            m=re.fullmatch(r"INSTRUMENTATION_STATUS: ([^=]+)=(.*)",line)
            if m:
                key,value=m.groups()
                if key.startswith("office_"):need(key in TRACE_KEYS)
                if key in TRACE_KEYS or key in ("class","test"):
                    need(key not in bundle);bundle[key]=value
                continue
            m=re.fullmatch(r"INSTRUMENTATION_STATUS_CODE: (-?\d+)",line)
            if not m:continue
            code=int(m[1]);need(code in (1,0,2,-1,-2,-3,-4))
            trace_present=any(k in bundle for k in TRACE_KEYS)
            if trace_present:
                need(code==2 and set(bundle)==TRACE_KEYS and active is not None and trace_terminal is None)
                need(bundle["office_protocol"]=="OFFICE_QA1" and bundle["office_group"]==group(klass) and bundle["office_case"]==active)
                event,stage,reason=(bundle[k] for k in ("office_event","office_stage","office_reason"))
                seq=SEQUENCES[klass][active];need(reason in REASONS and (reason!="UI_NODE_STALE" or klass in {NOTEBOOK,FORMAT}))
                if reason in XLSX_REASON_STAGES:need(klass==XLSX and active=="actualXlsxNumericArabicRecalculateSaveCopyReopen" and stage in XLSX_REASON_STAGES[reason] and event=="FAIL")
                if reason in NB_HOME_REASONS:need(klass==NOTEBOOK and stage=="NATIVE_HOME" and event=="FAIL")
                if reason in NB_PICKER_REASONS:need(klass==NOTEBOOK and stage in NB_PICKER_STAGES and event=="FAIL")
                if reason in PDF_SAVE_REASON_STAGES:need(klass==FORMAT and active=="actualSupportedPdfPreviewEditVerifySaveCopyReopen" and stage in PDF_SAVE_REASON_STAGES[reason] and event=="FAIL")
                if reason in EPUB_REOPEN_REASONS:need(klass==FORMAT and active=="actualEpub3RtlReadEditSaveCopyReopen" and stage=="EPUB_REOPEN_VISIBLE" and event=="FAIL")
                if reason in EPUB_APPLY_REASONS:need(klass==FORMAT and active=="actualEpub3RtlReadEditSaveCopyReopen" and stage=="EPUB_EDIT_APPLY" and event=="FAIL")
                if reason in EPUB_SAVE_REASON_STAGES:need(klass==FORMAT and active=="actualEpub3RtlReadEditSaveCopyReopen" and stage in EPUB_SAVE_REASON_STAGES[reason] and event=="FAIL")
                if reason in EPUB_FIELD_REASONS:need(klass==FORMAT and active=="actualEpub3RtlReadEditSaveCopyReopen" and stage in EPUB_FIELD_STAGES and event=="FAIL")
                if reason in EPUB_REFUSAL_REASONS:need(klass==FORMAT and active=="actualEpub2AndDrmRefused" and stage in EPUB_REFUSAL_STAGES and event=="FAIL")
                if event=="BEGIN":
                    need(index==-1 and stage==seq[0] and reason=="NONE");index=0
                    cases[active].update(stage=stage,reason="NONE")
                elif event=="STAGE":
                    need(index>=0 and index+1<len(seq) and stage==seq[index+1] and reason=="NONE");index+=1
                    cases[active]["stage"]=stage
                elif event=="PASS":
                    need(index==len(seq)-1 and stage==seq[index] and reason=="NONE");trace_terminal="PASS"
                elif event=="FAIL":
                    need(index>=0 and stage==seq[index] and reason!="NONE");trace_terminal="FAIL";cases[active]["reason"]=reason
                else:need(False)
            elif code==2:
                # Standard runner progress may omit identity; it does not count as a trace or test.
                if bundle:need(active is not None and bundle.get("class",klass)==klass and bundle.get("test",active)==active)
            else:
                test=bundle.get("test");need(bundle.get("class")==klass and test in EXPECTED[klass])
                if code==1:
                    need(active is None and test not in started and test not in completed)
                    active=test;started.add(test);index=-1;trace_terminal=None
                    cases[test].update(state="INCOMPLETE",stage="CASE_START",reason="INCOMPLETE")
                else:
                    if code==-3 and active is None:
                        # JUnit ignored tests may have no start; never count them as passed.
                        need(test not in started and test not in completed)
                        cases[test].update(state="SKIPPED",stage="CASE_START",reason="UNTRACED_FAILURE")
                    else:
                        need(active==test and test not in completed)
                        if code==0:
                            need(trace_terminal=="PASS" and index==len(SEQUENCES[klass][test])-1)
                            cases[test].update(state="PASSED",stage="COMPLETE",reason="NONE")
                        else:
                            need(trace_terminal!="PASS")
                            cases[test]["state"]="SKIPPED" if code in (-3,-4) else "FAILED"
                            if trace_terminal!="FAIL":cases[test]["reason"]="UNTRACED_FAILURE"
                        active=None;trace_terminal=None;index=-1
                    completed.add(test);last_completion=ln
                    if code!=0:test_error=True
            bundle={}
        # Prefix of a killed/failed runner may end between status lines. Never accept as PASS.
        if bundle or active is not None:
            if active is not None and cases[active]["reason"]=="NONE":cases[active]["reason"]="INCOMPLETE"
        all_pass=all(v["state"]=="PASSED" for v in cases.values())
        terminal_ok=len(ok)==1 and ok[0][1]==count and len(terminal)==1 and terminal[0][1]==-1 and last_completion<ok[0][0]<terminal[0][0]
        # Contradictory/duplicate success terminals or wrong order are malformed, not partial passes.
        if len(ok)>1 or len(terminal)>1 or (ok and terminal and not last_completion<ok[0][0]<terminal[0][0]):need(False)
        report["passed"]=sum(v["state"]=="PASSED" for v in cases.values())
        report["protocol"]="COMPLETE" if not bundle and active is None and len(completed)==count and len(terminal)==1 else "VALID_PREFIX"
        if rc:report["result"]=report["command"]
        elif all_pass and terminal_ok and report["protocol"]=="COMPLETE" and not runner_error and not test_error and set(started)==EXPECTED[klass]:report["result"]="PASS"
        elif runner_error:report["result"]="RUNNER_ERROR"
        elif test_error or any(v["state"] in ("FAILED","SKIPPED") for v in cases.values()):report["result"]="TEST_FAILURE"
        else:report["result"]="PARSER_REFUSAL"
    except (AssertionError,ValueError,KeyError,IndexError):
        # On contradictory protocol, do not claim even an apparent partial pass.
        for v in cases.values():v.update(state="UNVERIFIED",stage="NOT_STARTED",reason="PROTOCOL_INVALID")
        report["passed"]=0;report["protocol"]="INVALID";report["result"]=report["command"] if rc else "PARSER_REFUSAL"
    return report

def verify(raw,count,klass):
    report=diagnose(raw,count,klass)
    need(report["result"]=="PASS")
    return report

def read_bounded(path,limit):
    try:
        p=Path(path)
        if p.is_symlink() or not p.is_file() or p.stat().st_size>limit:return None
        data=p.read_bytes()
        if len(data)>limit:return None
        return data.decode("utf-8","strict")
    except (OSError,UnicodeError):return None

def validate_summary(summary,klass):
    need(klass in EXPECTED and isinstance(summary,dict) and set(summary)=={"schema","group","command","result","protocol","passed","cases","native_state","native_failure"})
    need(type(summary["schema"]) is int and summary["schema"]==1 and summary["group"]==group(klass))
    need(summary["command"] in COMMANDS and summary["result"] in RESULTS and summary["protocol"] in PROTOCOLS)
    need(summary["native_state"] in NATIVE_STATES and summary["native_failure"] in NATIVE_FAILURES)
    cases=summary["cases"];need(isinstance(cases,dict) and set(cases)==EXPECTED[klass])
    for case,data in cases.items():
        need(isinstance(data,dict) and set(data)=={"state","stage","reason"})
        need(data["state"] in CASE_STATES and data["stage"] in set(SEQUENCES[klass][case])|{"NOT_STARTED"} and data["reason"] in SUMMARY_REASONS)
        if data["reason"]=="UI_NODE_STALE":need(klass in {NOTEBOOK,FORMAT} and data["state"] in {"FAILED","INCOMPLETE"})
        if data["reason"] in XLSX_REASON_STAGES:need(klass==XLSX and case=="actualXlsxNumericArabicRecalculateSaveCopyReopen" and data["stage"] in XLSX_REASON_STAGES[data["reason"]] and data["state"] in {"FAILED","INCOMPLETE"})
        if data["reason"] in NB_HOME_REASONS:need(klass==NOTEBOOK and data["stage"]=="NATIVE_HOME" and data["state"] in {"FAILED","INCOMPLETE"})
        if data["reason"] in NB_PICKER_REASONS:need(klass==NOTEBOOK and data["stage"] in NB_PICKER_STAGES and data["state"] in {"FAILED","INCOMPLETE"})
        if data["reason"] in PDF_SAVE_REASON_STAGES:need(klass==FORMAT and case=="actualSupportedPdfPreviewEditVerifySaveCopyReopen" and data["stage"] in PDF_SAVE_REASON_STAGES[data["reason"]] and data["state"] in {"FAILED","INCOMPLETE"})
        if data["reason"] in EPUB_REOPEN_REASONS:need(klass==FORMAT and case=="actualEpub3RtlReadEditSaveCopyReopen" and data["stage"]=="EPUB_REOPEN_VISIBLE" and data["state"] in {"FAILED","INCOMPLETE"})
        if data["reason"] in EPUB_APPLY_REASONS:need(klass==FORMAT and case=="actualEpub3RtlReadEditSaveCopyReopen" and data["stage"]=="EPUB_EDIT_APPLY" and data["state"] in {"FAILED","INCOMPLETE"})
        if data["reason"] in EPUB_SAVE_REASON_STAGES:need(klass==FORMAT and case=="actualEpub3RtlReadEditSaveCopyReopen" and data["stage"] in EPUB_SAVE_REASON_STAGES[data["reason"]] and data["state"] in {"FAILED","INCOMPLETE"})
        if data["reason"] in EPUB_FIELD_REASONS:need(klass==FORMAT and case=="actualEpub3RtlReadEditSaveCopyReopen" and data["stage"] in EPUB_FIELD_STAGES and data["state"] in {"FAILED","INCOMPLETE"})
        if data["reason"] in EPUB_REFUSAL_REASONS:need(klass==FORMAT and case=="actualEpub2AndDrmRefused" and data["stage"] in EPUB_REFUSAL_STAGES and data["state"] in {"FAILED","INCOMPLETE"})
        if data["state"]=="PASSED":need(data["stage"]=="COMPLETE" and data["reason"]=="NONE")
    need(type(summary["passed"]) is int and summary["passed"]==sum(v["state"]=="PASSED" for v in cases.values()))
    if summary["result"]=="PASS":need(summary["command"]=="OK" and summary["protocol"]=="COMPLETE" and summary["passed"]==len(EXPECTED[klass]))
    return summary

def summary_read(path,klass):
    raw=read_bounded(path,MAX_SUMMARY);need(raw is not None)
    return validate_summary(json.loads(raw),klass)

def public_report(summary,klass):
    s=validate_summary(summary,klass);g=group(klass)
    lines=[f"- {g} runner: {s['command']}; result {s['result']}; protocol {s['protocol']}"]
    for name in SEQUENCES[klass]:
        d=s["cases"][name];lines.append(f"- {g} {LABELS[klass][name]}: {d['state']} / {d['stage']} / {d['reason']}")
    if klass==DOCX:lines.append(f"- DOCX native breadcrumb (diagnostic only): {s['native_state']} / {s['native_failure']}")
    return "\n".join(lines)

def main(argv):
    if argv[1]=="diagnose":
        need(len(argv) in (7,8));raw=read_bounded(argv[2],MAX_RAW);count=int(argv[3]);klass=argv[4];rc=int(argv[5]);native=read_bounded(argv[7],MAX_RAW) if len(argv)==8 else None
        s=diagnose(raw,count,klass,rc,native);validate_summary(s,klass)
        Path(argv[6]).write_text(json.dumps(s,separators=(",",":"))+"\n",encoding="utf-8")
        return 0 if s["result"]=="PASS" else 1
    if argv[1] in ("count","report"):
        need(len(argv)==4);s=summary_read(argv[2],argv[3]);print(s["passed"] if argv[1]=="count" else public_report(s,argv[3]));return 0
    need(len(argv)==4);raw=read_bounded(argv[1],MAX_RAW);need(raw is not None);verify(raw,int(argv[2]),argv[3]);return 0

if __name__=="__main__":
    try:sys.exit(main(sys.argv))
    except Exception:sys.exit("Instrumentation result not fully verified")
