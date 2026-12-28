package org.example.officeshell;

import java.nio.charset.StandardCharsets;
import org.junit.Test;
import static org.junit.Assert.*;

public class DiagnosticsExportStateTest {
    @Test public void stageIsExactAndBlocksDuplicateLaunch() {
        String report = "Offline Office diagnostics\nDOCX OPEN_FAILURE READ_FAILED\n";
        DiagnosticsExportState staged = DiagnosticsExportState.idle().stage(report);
        assertNotNull(staged);
        assertTrue(staged.isBusy());
        assertEquals(DiagnosticsExportState.Phase.PICKER, staged.phase());
        assertNull(staged.stage("other report"));
        assertEquals(report, staged.reportForSave());
    }

    @Test public void emptyAndOversizeReportsAreRefused() {
        assertNull(DiagnosticsExportState.idle().stage(null));
        assertNull(DiagnosticsExportState.idle().stage(""));
        assertNull(DiagnosticsExportState.idle().stage("x".repeat(32769)));
        assertNull(DiagnosticsExportState.idle().stage("ع".repeat(16385)));
        assertNotNull(DiagnosticsExportState.idle().stage("ع".repeat(16384)));
    }

    @Test public void pickerRestorationPreservesExactUtf8Report() {
        String report = "Diagnostics\nالعربية";
        DiagnosticsExportState staged = DiagnosticsExportState.idle().stage(report);
        DiagnosticsExportState restored = DiagnosticsExportState.restore(
                staged.phase().name(), staged.reportForSave());
        DiagnosticsExportState.Selection result = restored.select(true);
        assertEquals(DiagnosticsExportState.Action.WRITE, result.action);
        assertArrayEquals(report.getBytes(StandardCharsets.UTF_8), result.report.getBytes(StandardCharsets.UTF_8));
        assertEquals(DiagnosticsExportState.Phase.WRITING, result.next.phase());
        assertNull(result.next.reportForSave());
        assertNull(result.next.stage("new stage"));
    }

    @Test public void missingOrOversizeRestoreNeverWrites() {
        for (String report : new String[]{null, "", "x".repeat(32769), "ع".repeat(16385)}) {
            DiagnosticsExportState restored = DiagnosticsExportState.restore("PICKER", report);
            assertTrue(restored.isBusy());
            assertNull(restored.reportForSave());
            DiagnosticsExportState.Selection result = restored.select(true);
            assertEquals(DiagnosticsExportState.Action.INTERRUPTED, result.action);
            assertFalse(result.next.isBusy());
            assertNull(result.report);
        }
    }

    @Test public void cancellationIsQuietEvenIfReportWasLost() {
        for (DiagnosticsExportState state : new DiagnosticsExportState[]{
                DiagnosticsExportState.idle(), DiagnosticsExportState.idle().stage("staged"),
                DiagnosticsExportState.restore("PICKER", null)}) {
            DiagnosticsExportState.Selection result = state.select(false);
            assertEquals(DiagnosticsExportState.Action.CANCEL, result.action);
            assertFalse(result.next.isBusy());
            assertNull(result.report);
        }
    }

    @Test public void unexpectedResultDoesNotWriteAndWritingIgnoresDuplicateCallbacks() {
        assertEquals(DiagnosticsExportState.Action.INTERRUPTED,
                DiagnosticsExportState.idle().select(true).action);
        DiagnosticsExportState writing = DiagnosticsExportState.idle().stage("report").select(true).next;
        assertEquals(DiagnosticsExportState.Action.IGNORE, writing.select(true).action);
        assertEquals(DiagnosticsExportState.Action.IGNORE, writing.select(false).action);
        assertTrue(writing.isBusy());
        assertNull(writing.reportForSave());
    }

    @Test public void staleOrInvalidPickerTokenCannotSelectCurrentStage() {
        String current = "0123456789abcdef0123456789abcdef";
        String old = "fedcba9876543210fedcba9876543210";
        assertTrue(DiagnosticsExportState.isCurrentToken(current, current));
        assertFalse(DiagnosticsExportState.isCurrentToken(current, old));
        assertFalse(DiagnosticsExportState.isCurrentToken(null, old));
        assertFalse(DiagnosticsExportState.isCurrentToken("not-a-token", "not-a-token"));
        assertFalse(DiagnosticsExportState.validToken("x".repeat(32)));
    }

    @Test public void restoredWritingDoesNotReplayReport() {
        DiagnosticsExportState writing = DiagnosticsExportState.restore("WRITING", "old report");
        assertEquals(DiagnosticsExportState.Phase.WRITING, writing.phase());
        assertNull(writing.reportForSave());
        assertEquals(DiagnosticsExportState.Action.IGNORE, writing.select(true).action);
        assertFalse(DiagnosticsExportState.restore("unknown", "discard").isBusy());
    }
}
