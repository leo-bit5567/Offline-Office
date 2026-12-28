package org.example.officeshell;

import java.nio.charset.StandardCharsets;

/** Immutable, bounded state for one local diagnostics export. No destination, file name or document bytes. */
final class DiagnosticsExportState {
    static final int MAX_REPORT_BYTES = 32 * 1024;
    enum Phase { IDLE, PICKER, WRITING }
    enum Action { CANCEL, INTERRUPTED, WRITE, IGNORE }

    static final class Selection {
        final Action action;
        final DiagnosticsExportState next;
        final String report;

        private Selection(Action action, DiagnosticsExportState next, String report) {
            this.action = action;
            this.next = next;
            this.report = report;
        }
    }

    private final Phase phase;
    private final String staged;

    private DiagnosticsExportState(Phase phase, String staged) {
        this.phase = phase;
        this.staged = staged;
    }

    static DiagnosticsExportState idle() { return new DiagnosticsExportState(Phase.IDLE, null); }
    Phase phase() { return phase; }
    boolean isBusy() { return phase != Phase.IDLE; }
    String reportForSave() { return phase == Phase.PICKER ? staged : null; }

    static boolean validToken(String token) {
        return token != null && token.length() == 32 && token.matches("[0-9a-f]{32}");
    }

    static boolean isCurrentToken(String current, String returned) {
        return validToken(current) && current.equals(returned);
    }

    static boolean validReport(String report) {
        // Bound characters first, then actual UTF-8 bytes. The report is the fixed-vocabulary log,
        // not a document; never grow the Activity's shared saved-state transaction without a cap.
        return report != null && !report.isEmpty() && report.length() <= MAX_REPORT_BYTES
                && report.getBytes(StandardCharsets.UTF_8).length <= MAX_REPORT_BYTES;
    }

    DiagnosticsExportState stage(String report) {
        if (isBusy() || !validReport(report)) return null;
        return new DiagnosticsExportState(Phase.PICKER, report);
    }

    static DiagnosticsExportState restore(String phaseName, String report) {
        if (Phase.PICKER.name().equals(phaseName)) {
            // Preserve an outstanding picker even if report state is absent or invalid. A null
            // result still means cancellation; a selected destination without data needs retry.
            return new DiagnosticsExportState(Phase.PICKER, validReport(report) ? report : null);
        }
        if (Phase.WRITING.name().equals(phaseName)) {
            return new DiagnosticsExportState(Phase.WRITING, null);
        }
        return idle();
    }

    Selection select(boolean destinationReturned) {
        if (phase == Phase.WRITING) return new Selection(Action.IGNORE, this, null);
        if (!destinationReturned) return new Selection(Action.CANCEL, idle(), null);
        if (phase != Phase.PICKER || staged == null) {
            return new Selection(Action.INTERRUPTED, idle(), null);
        }
        return new Selection(Action.WRITE, new DiagnosticsExportState(Phase.WRITING, null), staged);
    }
}
