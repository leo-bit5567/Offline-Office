#!/usr/bin/env python3
"""Native-lane-only, exact 172 public JVM test identities; integrated lane remains 117."""
import hashlib,json,sys,xml.etree.ElementTree as ET
from pathlib import Path

BASELINE_SHA256='1eb346ec0a785a2412b332e11a0c74c47da60da9d784a11cec17965096ebe2bb'
NATIVE_SHA256='11f9c9d709cd039f0fd25e41552d69ae692368430655f9f6cce57eab8c50e8f0'
RECOVERY_ADDITIONS={
    ('org.example.officeshell.recovery.NativeRecoveryIndexTest','invalidEpubPreflightCannotConsumeQuotaOrDiscardExistingRecovery'),
    ('org.example.officeshell.recovery.TabSessionManagerTest','startupWaitsForOwnerWithoutForcingDirtySessionOrLosingVerifiedBytes'),
    ('org.example.officeshell.recovery.TabSessionManagerTest','startupCancellationAndCorruptLayoutAreNotAnOwnershipBypass'),
}
EPUB_SAVE_ADDITIONS={
    ('org.example.officeshell.EpubSessionTest', 'emptyUnfinishedPrivateSaveCanRetryAfterSourceRestored'),
    ('org.example.officeshell.EpubSessionTest', 'exclusivePublicationRejectsExistingSymlinkAndConcurrentDestination'),
    ('org.example.officeshell.EpubSessionTest', 'retainedCopyRejectsReplacementSymlinkAndChangedBytesWithoutDeletingThem'),
    ('org.example.officeshell.EpubSessionTest', 'verifiedPrivateCopyRegeneratesAfterCacheEviction'),
    ('org.example.officeshell.recovery.V6RecoveryTest', 'actualEpubApplyFlushVerifiedCopyAndReopenThroughCoordinator'),
}
XLSX_PHASE_ADDITIONS={
    ('org.example.officeshell.WebEditorProtocolTest', 'startupTimeoutDescriptionDoesNotAdvanceOrReopenProtocol'),
    ('org.example.officeshell.WebEditorProtocolTest', 'startupTimeoutLabelsPreserveOtherFormats'),
    ('org.example.officeshell.WebEditorProtocolTest', 'xlsxStartupTimeoutLabelsIdentifyNativePhases'),
}
XLSX_SURFACE_ADDITIONS={
    ('org.example.officeshell.WebEditorProtocolTest', 'xlsxSurfaceObserverDistinguishesNoReplyAndInvalidReplyWithoutRawLabel'),
    ('org.example.officeshell.WebEditorProtocolTest', 'xlsxSurfaceObserverExactFailureRepliesNeverAdvance'),
    ('org.example.officeshell.WebEditorProtocolTest', 'xlsxSurfaceObserverRejectsStaleAndClosedTransactions'),
}
XLSX_ZERO_HEIGHT_ADDITIONS={
    ('org.example.officeshell.WebEditorProtocolTest', 'xlsxZeroHeightLayoutClassifiesOnlyObservedAreasAndPreservesFailure'),
    ('org.example.officeshell.WebEditorProtocolTest', 'xlsxZeroHeightLayoutNativeDimensionsNeverLeaveFiniteStableClassifier'),
    ('org.example.officeshell.WebEditorProtocolTest', 'xlsxZeroHeightLayoutStaleMalformedOrFallbackNeverFabricateNativeSize'),
}
SUPPLEMENTAL_ADDITIONS={
    ('org.example.officeshell.EpubImageUiModelTest', 'actualChapterPreviewBytesAndOrdinaryEligibilityPreserveText'),
    ('org.example.officeshell.EpubImageUiModelTest', 'actualUiCommitSignalsExistingRecoveryAndVerifiedNewCopy'),
    ('org.example.officeshell.EpubImageUiModelTest', 'callbackFailureRollsBackModelAndRetainedExport'),
    ('org.example.officeshell.EpubImageUiModelTest', 'closedOrStalePreviewCannotMutateOrSignalDirty'),
    ('org.example.officeshell.EpubImageUiModelTest', 'expiredDuringVerifiedModelEditRollsBackAndDoesNotSignalDirty'),
    ('org.example.officeshell.EpubImageUiPolicyTest', 'boundedPngStreamClosesAndRefusesStallsOrOversize'),
    ('org.example.officeshell.EpubImageUiPolicyTest', 'cancelledOrOrphanedPickerCannotStartOrCommit'),
    ('org.example.officeshell.EpubImageUiPolicyTest', 'exactLocalDocumentPngAndReadGrantRequired'),
    ('org.example.officeshell.EpubImageUiPolicyTest', 'exactOwnerRecoveryTabRevisionAndSinglePickerResult'),
    ('org.example.officeshell.EpubImageUiPolicyTest', 'strictBitmapDimensionsAndAggregateAllocation'),
    ('org.example.officeshell.notebook.NotebookGeometryTest', 'comparisonBudgetRefusesWithoutPartialModelMutation'),
    ('org.example.officeshell.notebook.NotebookGeometryTest', 'continuousSparseGestureHitsStrokeSegmentsAndKeepsPaintOrder'),
    ('org.example.officeshell.notebook.NotebookGeometryTest', 'damagedNewEraserGenerationRecoversPriorVerifiedVectors'),
    ('org.example.officeshell.notebook.NotebookGeometryTest', 'eraserColdReloadUndoRedoAndDistinctExportImportRetainOriginal'),
    ('org.example.officeshell.notebook.NotebookGeometryTest', 'gutterIsRejectedAndOnlyTerminalSegmentClipsAtPaperBoundary'),
    ('org.example.officeshell.notebook.NotebookGeometryTest', 'independentlyEncodedLegacyOnb1RemainsExact'),
    ('org.example.officeshell.notebook.NotebookGeometryTest', 'noHitAndRefusalsNeverCreateUndoOrMutate'),
    ('org.example.officeshell.notebook.NotebookGeometryTest', 'stableCanonicalAspectAcrossResizeRotationAndThumbnail'),
    ('org.example.officeshell.notebook.NotebookGeometryTest', 'stalePageIdentityCannotEraseReplacementAtSameIndex'),
    ('org.example.officeshell.notebook.NotebookGeometryTest', 'tapAndDegenerateSegmentsAndLogicalAspectMetric'),
    ('org.example.officeshell.notebook.NotebookGeometryTest', 'terminalClippedEraserPathCannotEraseAlongGutter'),
}
XLSX_STRUCTURAL_ADDITIONS={
    ('org.example.officeshell.XlsxHostStartupTest', 'actualFullPredrawRequiredForConfigurationAndLoad'),
    ('org.example.officeshell.XlsxHostStartupTest', 'cancellationAndInvalidClockDoNotStart'),
    ('org.example.officeshell.XlsxHostStartupTest', 'measurementMayRecoverNaturallyAfterConfiguration'),
    ('org.example.officeshell.XlsxHostStartupTest', 'timeoutIncludesBothWaitsAndCannotReset'),
}
NATIVE_REGRESSION_ADDITIONS={
    ('org.example.officeshell.EpubImageFitPolicyTest', 'calibratedWiderThanIntrinsicImageFitsEntireAspectRatio'),
    ('org.example.officeshell.EpubImageFitPolicyTest', 'existingHeightCapFitsWideTallAndSquareImagesWithoutExceedingWidth'),
    ('org.example.officeshell.EpubImageFitPolicyTest', 'invalidSourceDimensionsOrNegativeConstraintsRefused'),
    ('org.example.officeshell.EpubImageFitPolicyTest', 'variedDensitiesAndAspectsRoundOneEdgeWithoutCropOrLetterboxArea'),
    ('org.example.officeshell.EpubTextToolbarPolicyTest', 'constrainedOrLargeTextPaneUsesFullWidthStackedControls'),
    ('org.example.officeshell.EpubTextToolbarPolicyTest', 'invalidLayoutInputRefused'),
    ('org.example.officeshell.EpubTextToolbarPolicyTest', 'normalPaneKeepsReplaceTextCommandsTogether'),
}
NOTEBOOK_ADAPTIVE_ADDITIONS={
    ('org.example.officeshell.notebook.NotebookAdaptiveLayoutTest', 'actualComposePaperFitsLandscapeAndInsetConstraintsWithAspectRounding'),
    ('org.example.officeshell.notebook.NotebookAdaptiveLayoutTest', 'actualComposePortraitAspectAlgorithmStillUsesNaturalFiniteSlot'),
    ('org.example.officeshell.notebook.NotebookAdaptiveLayoutTest', 'committedOnbVectorsRemainNormalizedAcrossMeasuredPaperResize'),
    ('org.example.officeshell.notebook.NotebookAdaptiveLayoutTest', 'sideRailKeepsIndependentWorkspaceWithinRealContentBounds'),
    ('org.example.officeshell.notebook.NotebookAdaptiveLayoutTest', 'sideRailRequiresBoundedWideShortMeasuredWindow'),
    ('org.example.officeshell.notebook.NotebookAdaptiveLayoutTest', 'tinyImeConstraintsRetainRailButDoNotOwnAnInkCanvas'),
}
ADDITIONS=RECOVERY_ADDITIONS|EPUB_SAVE_ADDITIONS|XLSX_PHASE_ADDITIONS|XLSX_SURFACE_ADDITIONS|XLSX_ZERO_HEIGHT_ADDITIONS|SUPPLEMENTAL_ADDITIONS|XLSX_STRUCTURAL_ADDITIONS|NATIVE_REGRESSION_ADDITIONS|NOTEBOOK_ADAPTIVE_ADDITIONS
def need(ok):
    if not ok:raise ValueError('Native JVM test gate failed')
def pinned_inventory(path,digest):
    need(path.is_file() and not path.is_symlink())
    raw=path.read_bytes();need(0<len(raw)<1024*1024 and hashlib.sha256(raw).hexdigest()==digest)
    def strict(pairs):
        out={}
        for k,v in pairs:need(k not in out);out[k]=v
        return out
    d=json.loads(raw,object_pairs_hook=strict);need(type(d) is dict and set(d)=={'expected','omitted_browser_fixture_tests'})
    def identities(rows):
        need(type(rows) is list and all(type(t) is list and len(t)==2 and all(type(s) is str and s for s in t) for t in rows))
        result={tuple(t) for t in rows};need(len(result)==len(rows));return result
    expected=identities(d['expected']);omitted=identities(d['omitted_browser_fixture_tests'])
    need(len(omitted)==2 and not expected&omitted);return expected,omitted

def inventory(baseline,native):
    old,old_omitted=pinned_inventory(baseline,BASELINE_SHA256)
    expected,omitted=pinned_inventory(native,NATIVE_SHA256)
    need(len(old)==117 and len(RECOVERY_ADDITIONS)==3 and len(EPUB_SAVE_ADDITIONS)==5 and len(XLSX_PHASE_ADDITIONS)==3 and len(XLSX_SURFACE_ADDITIONS)==3 and len(XLSX_ZERO_HEIGHT_ADDITIONS)==3 and len(SUPPLEMENTAL_ADDITIONS)==21 and len(XLSX_STRUCTURAL_ADDITIONS)==4 and len(NATIVE_REGRESSION_ADDITIONS)==7 and len(NOTEBOOK_ADAPTIVE_ADDITIONS)==6 and len(ADDITIONS)==55 and not old&ADDITIONS and not old_omitted&ADDITIONS)
    previous=old|RECOVERY_ADDITIONS
    need(len(previous)==120)
    prior=previous|EPUB_SAVE_ADDITIONS
    need(len(prior)==125)
    phase=prior|XLSX_PHASE_ADDITIONS
    need(len(phase)==128)
    surface=phase|XLSX_SURFACE_ADDITIONS
    need(len(surface)==131)
    chain=surface|XLSX_ZERO_HEIGHT_ADDITIONS
    need(len(chain)==134 and len(surface|SUPPLEMENTAL_ADDITIONS)==152 and len(chain|SUPPLEMENTAL_ADDITIONS)==155 and len(chain|SUPPLEMENTAL_ADDITIONS|XLSX_STRUCTURAL_ADDITIONS)==159 and len(chain|SUPPLEMENTAL_ADDITIONS|XLSX_STRUCTURAL_ADDITIONS|NATIVE_REGRESSION_ADDITIONS)==166 and len(expected)==172 and expected==chain|SUPPLEMENTAL_ADDITIONS|XLSX_STRUCTURAL_ADDITIONS|NATIVE_REGRESSION_ADDITIONS|NOTEBOOK_ADAPTIVE_ADDITIONS and omitted==old_omitted)
    return expected

def verify(directory,baseline,native):
    expected=inventory(baseline,native);found=set()
    files=list(directory.glob('TEST-*.xml'));need(bool(files))
    for path in files:
        need(path.is_file() and not path.is_symlink())
        suite=ET.parse(path).getroot();cases=suite.findall('testcase')
        need(suite.tag=='testsuite' and int(suite.get('tests','-1'))==len(cases) and all(suite.get(k)=='0' for k in ('failures','errors','skipped')))
        for case in cases:
            identity=(case.get('classname'),case.get('name'))
            need(identity not in found and all(case.find(tag) is None for tag in ('failure','error','skipped')))
            found.add(identity)
    need(found==expected);return len(found)

if __name__=='__main__':
    try:
        need(__debug__ and len(sys.argv)==4)
        total=verify(Path(sys.argv[1]),Path(sys.argv[2]),Path(sys.argv[3]))
        print(f'Verified {total} native public JVM tests; 2 browser-fixture-dependent tests outside public CI scope')
    except (ValueError,TypeError,KeyError,OSError,ET.ParseError,IndexError):sys.exit('Native public JVM test gate failed')
