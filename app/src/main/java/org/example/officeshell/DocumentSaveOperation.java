package org.example.officeshell;

/** A Save Copy marker only. Never hold a URI, session, filename, or document bytes here. */
final class DocumentSaveOperation {
    enum Phase { IDLE, PICKER, WRITING }
    enum Action { IGNORE, CANCEL, INTERRUPTED, WRITE }
    private final Phase phase;
    private final String token;

    private DocumentSaveOperation(Phase phase, String token) {
        this.phase = phase;
        this.token = token;
    }

    static DocumentSaveOperation idle() { return new DocumentSaveOperation(Phase.IDLE, null); }
    Phase phase() { return phase; }
    String token() { return token; }
    boolean isBusy() { return phase != Phase.IDLE; }

    DocumentSaveOperation begin(String operationToken) {
        if (isBusy() || !DiagnosticsExportState.validToken(operationToken)) return null;
        return new DocumentSaveOperation(Phase.PICKER, operationToken);
    }

    static DocumentSaveOperation restore(String phase, String token) {
        if (!DiagnosticsExportState.validToken(token)) return idle();
        if (Phase.PICKER.name().equals(phase)) return new DocumentSaveOperation(Phase.PICKER, token);
        if (Phase.WRITING.name().equals(phase)) return new DocumentSaveOperation(Phase.WRITING, token);
        return idle();
    }

    boolean matchesPicker(String key) {
        return phase == Phase.PICKER && DiagnosticsExportState.isCurrentToken(token, key);
    }

    Action select(String key, boolean destinationReturned, boolean liveStageCallback) {
        if (!matchesPicker(key)) return Action.IGNORE;
        if (!destinationReturned) return Action.CANCEL;
        return liveStageCallback ? Action.WRITE : Action.INTERRUPTED;
    }

    DocumentSaveOperation writing(String key) {
        return matchesPicker(key) ? new DocumentSaveOperation(Phase.WRITING, token) : this;
    }

    DocumentSaveOperation finish(String key) {
        return DiagnosticsExportState.isCurrentToken(token, key) ? idle() : this;
    }
}
