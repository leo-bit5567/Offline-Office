package org.example.officeshell;
import org.junit.Test;
import static org.junit.Assert.*;

public class DocumentSaveOperationTest {
    private static final String A="0123456789abcdef0123456789abcdef";
    private static final String B="fedcba9876543210fedcba9876543210";

    @Test public void perOperationTokenBlocksDuplicateAndSameFormatStaleCallback() {
        DocumentSaveOperation a=DocumentSaveOperation.idle().begin(A);
        assertNotNull(a); assertTrue(a.isBusy());
        assertNull(a.begin(B));
        assertEquals(DocumentSaveOperation.Action.IGNORE,a.select(B,true,true));
        assertSame(a,a.finish(B));
        DocumentSaveOperation b=a.finish(A).begin(B);
        assertEquals(DocumentSaveOperation.Action.IGNORE,b.select(A,true,true));
        assertEquals(DocumentSaveOperation.Action.WRITE,b.select(B,true,true));
    }

    @Test public void cancellationWithOrWithoutLiveCallbackIsQuiet() {
        DocumentSaveOperation a=DocumentSaveOperation.idle().begin(A);
        assertEquals(DocumentSaveOperation.Action.CANCEL,a.select(A,false,true));
        assertEquals(DocumentSaveOperation.Action.CANCEL,a.select(A,false,false));
        assertFalse(a.finish(A).isBusy());
    }

    @Test public void restoredPickerNonNullWithoutLiveStateCannotWrite() {
        DocumentSaveOperation a=DocumentSaveOperation.restore("PICKER",A);
        assertTrue(a.matchesPicker(A));
        assertEquals(DocumentSaveOperation.Action.INTERRUPTED,a.select(A,true,false));
        assertEquals(DocumentSaveOperation.Action.CANCEL,a.select(A,false,false));
        assertFalse(a.finish(A).isBusy());
    }

    @Test public void writingRejectsAnyLaterPickerCallbackAndStaleCompletion() {
        DocumentSaveOperation a=DocumentSaveOperation.idle().begin(A).writing(A);
        assertEquals(DocumentSaveOperation.Phase.WRITING,a.phase());
        assertEquals(DocumentSaveOperation.Action.IGNORE,a.select(A,true,true));
        assertEquals(DocumentSaveOperation.Action.IGNORE,a.select(B,false,false));
        assertSame(a,a.finish(B));
        assertFalse(a.finish(A).isBusy());
    }

    @Test public void restoredWritingMarkerNeverMatchesPicker() {
        DocumentSaveOperation a=DocumentSaveOperation.restore("WRITING",A);
        assertTrue(a.isBusy());
        assertEquals(DocumentSaveOperation.Phase.WRITING,a.phase());
        assertEquals(A,a.token());
        assertEquals(DocumentSaveOperation.Action.IGNORE,a.select(A,true,true));
    }

    @Test public void invalidAndUnknownMarkersRefuseRestoration() {
        assertFalse(DocumentSaveOperation.restore("PICKER","").isBusy());
        assertFalse(DocumentSaveOperation.restore("WRITING",null).isBusy());
        assertFalse(DocumentSaveOperation.restore("unknown",A).isBusy());
        assertNull(DocumentSaveOperation.idle().begin("not-a-token"));
    }
}
