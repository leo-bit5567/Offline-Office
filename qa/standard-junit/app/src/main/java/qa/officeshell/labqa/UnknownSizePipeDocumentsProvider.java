package qa.officeshell.labqa;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsProvider;

import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME;
import static android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID;
import static android.provider.DocumentsContract.Document.COLUMN_FLAGS;
import static android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED;
import static android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE;
import static android.provider.DocumentsContract.Document.COLUMN_SIZE;
import static android.provider.DocumentsContract.Document.MIME_TYPE_DIR;

/** Local-only unknown-size DocumentsProvider; selected app reads are reliable pipe streams. */
public final class UnknownSizePipeDocumentsProvider extends DocumentsProvider {
    static final String AUTH = "qa.officeshell.labqa.junit.unknownpipe";
    static final String ROOT = "unknown-size-pipe-root";
    static final String TITLE = "QA local-only unknown-size pipe";
    static final String VALID = "office-rich.docx";
    static final String MALFORMED = "malformed-trailer.docx";
    static final String ERROR = "signalled-transfer-error.docx";
    static final String MIME = FixtureProvider.MIME;
    static final String CANDIDATE = "org.example.officeshell.office";
    private static final int CAP = 4 * 1024 * 1024;
    private static final int ROOT_FLAGS = DocumentsContract.Root.FLAG_LOCAL_ONLY
            | DocumentsContract.Root.FLAG_SUPPORTS_IS_CHILD;

    private static final String[] ROOT_COLUMNS = {
            DocumentsContract.Root.COLUMN_ROOT_ID, DocumentsContract.Root.COLUMN_FLAGS,
            DocumentsContract.Root.COLUMN_TITLE, DocumentsContract.Root.COLUMN_DOCUMENT_ID,
            DocumentsContract.Root.COLUMN_MIME_TYPES, DocumentsContract.Root.COLUMN_AVAILABLE_BYTES
    };
    private static final String[] DOCUMENT_COLUMNS = {
            COLUMN_DOCUMENT_ID, COLUMN_DISPLAY_NAME, COLUMN_MIME_TYPE,
            COLUMN_FLAGS, COLUMN_SIZE, COLUMN_LAST_MODIFIED
    };
    private static final Map<String, DeliveryReceipt> RECEIPTS = new HashMap<>();

    @Override public boolean onCreate() { return true; }

    static Uri uri(String documentId) {
        if (!isDocument(documentId)) throw new IllegalArgumentException("Unknown synthetic document");
        return DocumentsContract.buildDocumentUri(AUTH, documentId);
    }

    static byte[] fixtureBytes(Context context, String documentId) throws IOException {
        if (!isDocument(documentId)) throw new IOException("Unknown synthetic document");
        final byte[] complete;
        try (InputStream input = context.getAssets().open("office-rich.docx")) {
            complete = DocxIndependent.read(input, CAP);
        }
        if (complete.length == 0) throw new IOException("Empty synthetic DOCX fixture");
        return MALFORMED.equals(documentId) ? damagedFixture(complete) : complete;
    }

    static byte[] damagedFixture(byte[] complete) throws IOException {
        byte[] damaged = complete.clone();
        int endRecord = findEndRecord(damaged);
        // Preserve all fixture bytes except the EOCD signature, so this remains a full archive stream.
        damaged[endRecord] = (byte) (damaged[endRecord] ^ 0x01);
        return damaged;
    }

    private static int findEndRecord(byte[] bytes) throws IOException {
        int first = Math.max(0, bytes.length - 65557);
        for (int i = bytes.length - 22; i >= first; i--) {
            if ((bytes[i] & 0xff) == 0x50 && (bytes[i + 1] & 0xff) == 0x4b
                    && (bytes[i + 2] & 0xff) == 0x05 && (bytes[i + 3] & 0xff) == 0x06) {
                int commentLength = (bytes[i + 20] & 0xff) | ((bytes[i + 21] & 0xff) << 8);
                if (i + 22 + commentLength == bytes.length) return i;
            }
        }
        throw new IOException("Synthetic ZIP end record missing");
    }

    private static MatrixCursor cursor(String[] projection, String[] defaults) {
        return new MatrixCursor(projection == null ? defaults : projection);
    }

    private static void append(MatrixCursor cursor, Map<String, Object> values) {
        String[] columns = cursor.getColumnNames();
        Object[] row = new Object[columns.length];
        for (int i = 0; i < columns.length; i++) row[i] = values.get(columns[i]);
        cursor.addRow(row);
    }

    static int rootFlags() { return ROOT_FLAGS; }

    static Bundle inspectDocument(String documentId) throws FileNotFoundException {
        if (!isDocument(documentId)) throw new FileNotFoundException("Unknown synthetic document");
        Map<String, Object> row = document(documentId);
        Bundle result = new Bundle();
        result.putString("displayName", (String) row.get(COLUMN_DISPLAY_NAME));
        result.putString("mime", (String) row.get(COLUMN_MIME_TYPE));
        result.putBoolean("sizeNull", row.get(COLUMN_SIZE) == null);
        return result;
    }

    @Override public Cursor queryRoots(String[] projection) {
        MatrixCursor result = cursor(projection, ROOT_COLUMNS);
        Map<String, Object> values = new HashMap<>();
        values.put(DocumentsContract.Root.COLUMN_ROOT_ID, ROOT);
        values.put(DocumentsContract.Root.COLUMN_FLAGS, ROOT_FLAGS);
        values.put(DocumentsContract.Root.COLUMN_TITLE, TITLE);
        values.put(DocumentsContract.Root.COLUMN_DOCUMENT_ID, ROOT);
        values.put(DocumentsContract.Root.COLUMN_MIME_TYPES, MIME);
        values.put(DocumentsContract.Root.COLUMN_AVAILABLE_BYTES, 8L * 1024 * 1024);
        append(result, values);
        return result;
    }

    private static boolean isDocument(String documentId) {
        return VALID.equals(documentId) || MALFORMED.equals(documentId) || ERROR.equals(documentId);
    }

    private static Map<String, Object> document(String documentId) {
        Map<String, Object> values = new HashMap<>();
        boolean root = ROOT.equals(documentId);
        values.put(COLUMN_DOCUMENT_ID, documentId);
        values.put(COLUMN_DISPLAY_NAME, root ? TITLE : documentId);
        values.put(COLUMN_MIME_TYPE, root ? MIME_TYPE_DIR : MIME);
        values.put(COLUMN_FLAGS, 0);
        // Intentionally null even though the exact fixture bytes are finite and bounded.
        values.put(COLUMN_SIZE, null);
        values.put(COLUMN_LAST_MODIFIED, 0L);
        return values;
    }

    @Override public Cursor queryDocument(String documentId, String[] projection)
            throws FileNotFoundException {
        if (!ROOT.equals(documentId) && !isDocument(documentId)) {
            throw new FileNotFoundException("Unknown synthetic document");
        }
        MatrixCursor result = cursor(projection, DOCUMENT_COLUMNS);
        append(result, document(documentId));
        return result;
    }

    @Override public Cursor queryChildDocuments(String parentDocumentId, String[] projection,
                                                String sortOrder) throws FileNotFoundException {
        if (!ROOT.equals(parentDocumentId)) throw new FileNotFoundException("Unknown synthetic root");
        MatrixCursor result = cursor(projection, DOCUMENT_COLUMNS);
        append(result, document(VALID));
        append(result, document(MALFORMED));
        append(result, document(ERROR));
        return result;
    }

    @Override public boolean isChildDocument(String parentDocumentId, String documentId) {
        return ROOT.equals(parentDocumentId) && isDocument(documentId);
    }

    @Override public String getDocumentType(String documentId) throws FileNotFoundException {
        if (ROOT.equals(documentId)) return MIME_TYPE_DIR;
        if (isDocument(documentId)) return MIME;
        throw new FileNotFoundException("Unknown synthetic document");
    }

    @Override public ParcelFileDescriptor openDocument(String documentId, String mode,
                                                        CancellationSignal signal)
            throws FileNotFoundException {
        if (!isDocument(documentId) || !"r".equals(mode)
                || (signal != null && signal.isCanceled())) {
            throw new FileNotFoundException("Read-only synthetic documents only");
        }

        final byte[] bytes;
        try {
            bytes = fixtureBytes(getContext(), documentId);
        } catch (IOException | RuntimeException refused) {
            throw new FileNotFoundException("Synthetic fixture unavailable");
        }

        DeliveryReceipt receipt = isCandidateCaller() ? beginReceipt(documentId, bytes) : null;
        final ParcelFileDescriptor[] pipe;
        try {
            pipe = ParcelFileDescriptor.createReliablePipe();
        } catch (IOException unavailable) {
            throw new FileNotFoundException("Synthetic reliable pipe unavailable");
        }
        final ParcelFileDescriptor readEnd = pipe[0];
        final ParcelFileDescriptor writeEnd = pipe[1];
        Thread producer = new Thread(() -> writeInShortChunks(writeEnd, bytes, receipt, ERROR.equals(documentId)),
                "qa-unknown-size-pipe-" + UUID.randomUUID());
        producer.setDaemon(true);
        producer.start();
        return readEnd;
    }

    private boolean isCandidateCaller() {
        try {
            return Binder.getCallingUid() == getContext().getPackageManager().getPackageUid(CANDIDATE, 0);
        } catch (Exception packageUnavailable) {
            return false;
        }
    }

    private static void writeInShortChunks(ParcelFileDescriptor writeEnd, byte[] bytes,
                                           DeliveryReceipt receipt, boolean signalFailure) {
        boolean failed = false;
        boolean signalled = false;
        try {
            OutputStream output = new FileOutputStream(writeEnd.getFileDescriptor());
            int stop = signalFailure ? bytes.length / 2 : bytes.length;
            for (int offset = 0; offset < stop; ) {
                int count = Math.min(257, stop - offset);
                output.write(bytes, offset, count);
                if (receipt != null) receipt.wrote(bytes, offset, count);
                offset += count;
            }
            output.flush();
            if (signalFailure) {
                failed = true;
                writeEnd.closeWithError("Synthetic deliberately signalled local provider failure");
                signalled = true;
            } else writeEnd.close();
        } catch (IOException writeFailure) {
            failed = true;
            try {
                writeEnd.closeWithError("Synthetic unknown-size pipe delivery failed");
                signalled = true;
            } catch (IOException pipeAlreadyClosed) {
                // The ledger still records the failed write even if the consumer already closed.
            }
        } finally {
            if (receipt != null) receipt.finished(!failed, signalled);
        }
    }

    private static synchronized DeliveryReceipt beginReceipt(String documentId, byte[] bytes) {
        DeliveryReceipt receipt = RECEIPTS.get(documentId);
        if (receipt == null) {
            receipt = new DeliveryReceipt();
            RECEIPTS.put(documentId, receipt);
        }
        receipt.opened(bytes);
        return receipt;
    }

    static synchronized void resetReceipt(String documentId) {
        if (!isDocument(documentId)) throw new IllegalArgumentException("Unknown synthetic document");
        RECEIPTS.put(documentId, new DeliveryReceipt());
    }

    static synchronized Bundle receiptSnapshot(String documentId) {
        if (!isDocument(documentId)) throw new IllegalArgumentException("Unknown synthetic document");
        DeliveryReceipt receipt = RECEIPTS.get(documentId);
        return receipt == null ? new DeliveryReceipt().snapshot() : receipt.snapshot();
    }

    private static final class DeliveryReceipt {
        private int openCount;
        private long expectedBytes;
        private long writtenBytes;
        private boolean writerFinished;
        private boolean complete;
        private boolean writeFailed;
        private boolean signalledPipeError;
        private String sourceSha256;
        private String writtenSha256;
        private MessageDigest digest;

        synchronized void opened(byte[] bytes) {
            openCount++;
            expectedBytes = bytes.length;
            writtenBytes = 0;
            writerFinished = false;
            complete = false;
            writeFailed = false;
            signalledPipeError = false;
            sourceSha256 = sha256(bytes);
            writtenSha256 = null;
            try {
                digest = MessageDigest.getInstance("SHA-256");
            } catch (Exception unavailable) {
                digest = null;
                writeFailed = true;
            }
        }

        synchronized void wrote(byte[] bytes, int offset, int count) {
            writtenBytes += count;
            if (digest != null) digest.update(bytes, offset, count);
        }

        synchronized void finished(boolean normalClose, boolean signalledError) {
            writerFinished = true;
            signalledPipeError = signalledError;
            writeFailed |= !normalClose || digest == null;
            if (digest != null) writtenSha256 = hex(digest.digest());
            complete = !writeFailed && !signalledPipeError && writtenBytes == expectedBytes
                    && sourceSha256 != null && sourceSha256.equals(writtenSha256);
        }

        synchronized Bundle snapshot() {
            Bundle result = new Bundle();
            result.putInt("openCount", openCount);
            result.putLong("expectedBytes", expectedBytes);
            result.putLong("writtenBytes", writtenBytes);
            result.putBoolean("writerFinished", writerFinished);
            result.putBoolean("complete", complete);
            result.putBoolean("writeFailed", writeFailed);
            result.putBoolean("signalledPipeError", signalledPipeError);
            result.putString("sourceSha256", sourceSha256);
            result.putString("writtenSha256", writtenSha256);
            return result;
        }
    }

    private static String sha256(byte[] bytes) {
        try {
            return hex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception unavailable) {
            return null;
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) result.append(String.format(java.util.Locale.ROOT,
                "%02x", value & 0xff));
        return result.toString();
    }
}
