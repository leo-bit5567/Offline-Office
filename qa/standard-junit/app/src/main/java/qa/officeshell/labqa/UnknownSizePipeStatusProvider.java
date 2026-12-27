package qa.officeshell.labqa;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;

/** Test-only read/reset control; only the exact owner-build candidate UID or QA UID is accepted. */
public final class UnknownSizePipeStatusProvider extends ContentProvider {
    static final Uri URI = Uri.parse("content://qa.officeshell.labqa.junit.unknownpipestatus");

    @Override public boolean onCreate() { return true; }

    private void authorize() {
        int caller = Binder.getCallingUid();
        if (caller == Process.myUid()) return;
        Context context = getContext();
        try {
            int candidateUid = context.getPackageManager().getPackageUid(
                    UnknownSizePipeDocumentsProvider.CANDIDATE, 0);
            if (caller == candidateUid) return;
        } catch (PackageManager.NameNotFoundException missingCandidate) {
            // A missing candidate is never an authorized caller.
        }
        throw new SecurityException("Pipe test control caller is not authorized");
    }

    @Override public Bundle call(String method, String argument, Bundle extras) {
        authorize();
        Bundle result = new Bundle();
        if ("root".equals(method)) {
            result.putInt("flags", UnknownSizePipeDocumentsProvider.rootFlags());
            result.putString("title", UnknownSizePipeDocumentsProvider.TITLE);
            return result;
        }
        if ("metadata".equals(method)) {
            try {
                return UnknownSizePipeDocumentsProvider.inspectDocument(argument);
            } catch (Exception unknownDocument) {
                throw new IllegalArgumentException("Unknown synthetic document");
            }
        }
        if ("reset".equals(method)) {
            UnknownSizePipeDocumentsProvider.resetReceipt(argument);
            return result;
        }
        if ("delivery".equals(method)) {
            return UnknownSizePipeDocumentsProvider.receiptSnapshot(argument);
        }
        throw new IllegalArgumentException("Unknown pipe test control method");
    }

    @Override public String getType(Uri uri) { authorize(); return null; }
    @Override public Cursor query(Uri uri, String[] projection, String selection,
                                  String[] selectionArgs, String sortOrder) {
        authorize();
        throw new UnsupportedOperationException("Use call for fixed synthetic test controls");
    }
    @Override public Uri insert(Uri uri, ContentValues values) {
        authorize();
        throw new UnsupportedOperationException();
    }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) {
        authorize();
        throw new UnsupportedOperationException();
    }
    @Override public int update(Uri uri, ContentValues values, String selection,
                                String[] selectionArgs) {
        authorize();
        throw new UnsupportedOperationException();
    }
}
