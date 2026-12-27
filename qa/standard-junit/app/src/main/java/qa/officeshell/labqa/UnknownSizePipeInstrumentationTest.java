package qa.officeshell.labqa;

import android.app.Instrumentation;
import android.content.Context;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Process;
import android.os.SystemClock;
import android.provider.DocumentsContract;
import android.provider.MediaStore;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** Exercises the actual OpenDocument result path using the stock system Files picker. */
@RunWith(AndroidJUnit4.class)
public final class UnknownSizePipeInstrumentationTest {
    private static final String APP = "org.example.officeshell.office";
    private static final String READY = "DOCX ready. Save a separate copy when finished.";
    private static final String RECOVERY_READY = "Private recovery ready";
    private static final String MALFORMED_REFUSAL =
            "Could not open file: The DOCX archive is incomplete or damaged. "
                    + "Download or copy the complete document again, or open a known-good copy. "
                    + "Original unchanged.";
    private static final long UI_WAIT_MS = 45_000L;
    private static final Set<String> STOCK_FILES_PACKAGES = Set.of(
            "com.android.documentsui", "com.google.android.documentsui");

    private Context qaContext;
    private Context targetContext;
    private UiDevice device;

    @Before public void setUp() throws Exception {
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        qaContext = instrumentation.getContext();
        targetContext = instrumentation.getTargetContext();
        device = UiDevice.getInstance(instrumentation);

        assertEquals(APP, targetContext.getPackageName());
        verifyCandidateIdentity();
        verifyProviderContract(UnknownSizePipeDocumentsProvider.VALID);
        verifyProviderContract(UnknownSizePipeDocumentsProvider.MALFORMED);
        verifyProviderContract(UnknownSizePipeDocumentsProvider.ERROR);
        clearPersistedFixtureGrants();
        resetReceipt(UnknownSizePipeDocumentsProvider.VALID);
        resetReceipt(UnknownSizePipeDocumentsProvider.MALFORMED);
        resetReceipt(UnknownSizePipeDocumentsProvider.ERROR);
    }

    @Test public void validDocxSelectedInStockFilesOpensExactVisibleContent() throws Exception {
        // This is the bundled comparison baseline, not a read of the provider URI.
        byte[] expected = fixtureAssetBytes();
        assertTrue(expected.length > 0);
        assertEquals(QaColorMarkerLocator.ORIGINAL_SHA256, DocxSmokeTest.sha(expected));

        openThroughStockFiles(UnknownSizePipeDocumentsProvider.VALID);
        assertSelectedReadGrant(UnknownSizePipeDocumentsProvider.VALID);
        assertDeliveryMatches(UnknownSizePipeDocumentsProvider.VALID, expected);
        assertNoCandidateOpen(UnknownSizePipeDocumentsProvider.MALFORMED);

        assertEquals(APP, device.getCurrentPackageName());
        visible(By.pkg(APP).res("document_name").text(UnknownSizePipeDocumentsProvider.VALID));
        visible(By.pkg(APP).text(READY));
        visible(By.pkg(APP).text(RECOVERY_READY));
        QaColorMarkerLocator.Result content = QaColorMarkerLocator.locateStable(
                InstrumentationRegistry.getInstrumentation().getUiAutomation(),
                targetContext.getResources().getDisplayMetrics().density,
                QaColorMarkerLocator.Phase.ORIGINAL, null, null, APP);
        assertEquals("The fixture-specific rendered DOCX content must be visible",
                QaColorMarkerLocator.Code.FOUND, content.code);
    }

    @Test public void ordinaryDownloadsAndPipeUseIdenticalFixtureBytes() throws Exception {
        byte[] expected = fixtureAssetBytes();
        String expectedSha = DocxSmokeTest.sha(expected);
        assertEquals(QaColorMarkerLocator.ORIGINAL_SHA256, expectedSha);
        String name = "qa-local-" + UUID.randomUUID().toString().substring(0, 8) + ".docx";
        ContentValues info = new ContentValues();
        info.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        info.put(MediaStore.MediaColumns.MIME_TYPE, UnknownSizePipeDocumentsProvider.MIME);
        info.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/");
        info.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri ordinary = targetContext.getContentResolver().insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, info);
        assertNotNull("Synthetic local Downloads entry created", ordinary);
        try {
            try (OutputStream output = targetContext.getContentResolver().openOutputStream(ordinary, "w")) {
                assertNotNull(output);
                output.write(expected);
            }
            ContentValues ready = new ContentValues();
            ready.put(MediaStore.MediaColumns.IS_PENDING, 0);
            assertEquals(1, targetContext.getContentResolver().update(ordinary, ready, null, null));
            assertEquals(expectedSha, digestLocalUri(ordinary));
            openThroughStockFiles("Downloads", name);
            assertEquals(APP, device.getCurrentPackageName());
            visible(By.pkg(APP).res("document_name").text(name));
            visible(By.pkg(APP).text(READY));
            visible(By.pkg(APP).text(RECOVERY_READY));
            QaColorMarkerLocator.Result content = QaColorMarkerLocator.locateStable(
                    InstrumentationRegistry.getInstrumentation().getUiAutomation(),
                    targetContext.getResources().getDisplayMetrics().density,
                    QaColorMarkerLocator.Phase.ORIGINAL, null, null, APP);
            assertEquals("Normal local copy must show the same fixture-specific marker",
                    QaColorMarkerLocator.Code.FOUND, content.code);
            assertNoCandidateOpen(UnknownSizePipeDocumentsProvider.VALID);
            assertNoCandidateOpen(UnknownSizePipeDocumentsProvider.MALFORMED);
            assertEquals("Opening through stock Files must not change original local bytes",
                    expectedSha, digestLocalUri(ordinary));
        } finally {
            // This exact URI was created by this test in the isolated synthetic guest only.
            assertEquals(1, targetContext.getContentResolver().delete(ordinary, null, null));
        }
    }

    private String digestLocalUri(Uri uri) throws Exception {
        try (InputStream input = targetContext.getContentResolver().openInputStream(uri)) {
            assertNotNull(input);
            return DocxSmokeTest.sha(DocxIndependent.read(input, 4 * 1024 * 1024));
        }
    }

    @Test public void malformedZipFullyDeliveredThroughFilesIsRefusedWithExactLabel()
            throws Exception {
        byte[] original = fixtureAssetBytes();
        byte[] expected = UnknownSizePipeDocumentsProvider.damagedFixture(original);
        assertTrue(expected.length > 0);

        openThroughStockFiles(UnknownSizePipeDocumentsProvider.MALFORMED);
        assertSelectedReadGrant(UnknownSizePipeDocumentsProvider.MALFORMED);
        assertDeliveryMatches(UnknownSizePipeDocumentsProvider.MALFORMED, expected);
        assertNoCandidateOpen(UnknownSizePipeDocumentsProvider.VALID);

        assertEquals(APP, device.getCurrentPackageName());
        visible(By.pkg(APP).text(MALFORMED_REFUSAL));
        assertTrue("A malformed package must not expose an editor surface",
                device.findObjects(By.pkg(APP).res("office_editor")).isEmpty());
        assertTrue("A rejected source must not announce a ready recovery session",
                device.findObjects(By.pkg(APP).text(RECOVERY_READY)).isEmpty());
    }

    @Test public void signalledPartialPipeDeliveryIsNotTreatedAsMalformedArchive()
            throws Exception {
        byte[] expected = fixtureAssetBytes();
        openThroughStockFiles(UnknownSizePipeDocumentsProvider.ERROR);
        assertSelectedReadGrant(UnknownSizePipeDocumentsProvider.ERROR);
        long end = SystemClock.elapsedRealtime() + UI_WAIT_MS;
        Bundle receipt;
        do {
            receipt = control("delivery", UnknownSizePipeDocumentsProvider.ERROR);
            if (receipt.getBoolean("writerFinished")) break;
            SystemClock.sleep(150);
        } while (SystemClock.elapsedRealtime() < end);
        assertEquals(1, receipt.getInt("openCount"));
        assertTrue(receipt.getBoolean("writerFinished"));
        assertTrue(receipt.getBoolean("writeFailed"));
        assertTrue(receipt.getBoolean("signalledPipeError"));
        assertFalse(receipt.getBoolean("complete"));
        assertEquals(expected.length, receipt.getLong("expectedBytes"));
        assertEquals(expected.length / 2, receipt.getLong("writtenBytes"));
        assertEquals(DocxSmokeTest.sha(expected), receipt.getString("sourceSha256"));
        assertEquals(DocxSmokeTest.sha(Arrays.copyOf(expected, expected.length / 2)),
                receipt.getString("writtenSha256"));
        visible(By.pkg(APP).text("Could not open file: The file could not be completely read. Download or copy it to local storage, then try again."));
        assertTrue(device.findObjects(By.pkg(APP).text(MALFORMED_REFUSAL)).isEmpty());
        assertTrue(device.findObjects(By.pkg(APP).res("office_editor")).isEmpty());
        assertTrue(device.findObjects(By.pkg(APP).text(RECOVERY_READY)).isEmpty());
    }

    private void verifyCandidateIdentity() throws Exception {
        PackageInfo candidate = targetContext.getPackageManager().getPackageInfo(APP,
                PackageManager.GET_PERMISSIONS | PackageManager.GET_SIGNING_CERTIFICATES);
        assertEquals(APP, candidate.packageName);
        assertEquals(100L, candidate.getLongVersionCode());

        String expectedApk = InstrumentationRegistry.getArguments().getString("expectedSha");
        assertTrue("The exact candidate APK SHA-256 must be supplied",
                expectedApk != null && expectedApk.matches("[0-9a-f]{64}"));
        try (InputStream apk = new FileInputStream(candidate.applicationInfo.sourceDir)) {
            assertEquals("Installed candidate APK digest", expectedApk,
                    DocxSmokeTest.sha(DocxIndependent.read(apk, 64 * 1024 * 1024)));
        }

        String expectedSigner = InstrumentationRegistry.getArguments()
                .getString("expectedSignerSha");
        assertTrue("The exact candidate signer SHA-256 must be supplied",
                expectedSigner != null && expectedSigner.matches("[0-9a-f]{64}"));
        assertNotNull(candidate.signingInfo);
        assertEquals("Require exactly one APK content signer", 1,
                candidate.signingInfo.getApkContentsSigners().length);
        assertEquals("Installed candidate signer digest", expectedSigner,
                DocxSmokeTest.sha(candidate.signingInfo.getApkContentsSigners()[0].toByteArray()));

        String[] permissions = candidate.requestedPermissions == null
                ? new String[0] : candidate.requestedPermissions;
        assertFalse(Arrays.asList(permissions).contains("android.permission.INTERNET"));
        assertFalse(Arrays.asList(permissions).contains("android.permission.ACCESS_NETWORK_STATE"));
        assertEquals(Process.myUid(), targetContext.getPackageManager().getPackageUid(APP, 0));
    }

    private void verifyProviderContract(String documentId) {
        Bundle root = control("root", null);
        assertTrue("The DocumentsProvider root must be local-only",
                (root.getInt("flags") & DocumentsContract.Root.FLAG_LOCAL_ONLY) != 0);
        assertEquals(UnknownSizePipeDocumentsProvider.TITLE, root.getString("title"));

        Bundle metadata = control("metadata", documentId);
        assertEquals(documentId, metadata.getString("displayName"));
        assertEquals(UnknownSizePipeDocumentsProvider.MIME, metadata.getString("mime"));
        assertTrue("The DocumentsProvider must report unknown size", metadata.getBoolean("sizeNull"));
    }

    private void clearPersistedFixtureGrants() {
        for (String id : new String[]{UnknownSizePipeDocumentsProvider.VALID,
                UnknownSizePipeDocumentsProvider.MALFORMED, UnknownSizePipeDocumentsProvider.ERROR}) {
            Uri uri = UnknownSizePipeDocumentsProvider.uri(id);
            for (android.content.UriPermission permission
                    : targetContext.getContentResolver().getPersistedUriPermissions()) {
                if (uri.equals(permission.getUri())) {
                    int flags = 0;
                    if (permission.isReadPermission()) flags |= Intent.FLAG_GRANT_READ_URI_PERMISSION;
                    if (permission.isWritePermission()) flags |= Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
                    if (flags != 0) targetContext.getContentResolver()
                            .releasePersistableUriPermission(uri, flags);
                }
            }
            assertEquals("The test must begin without a pre-granted fixture URI",
                    PackageManager.PERMISSION_DENIED,
                    targetContext.checkUriPermission(uri, Process.myPid(), Process.myUid(),
                            Intent.FLAG_GRANT_READ_URI_PERMISSION));
        }
    }

    private void resetReceipt(String documentId) {
        assertNotNull(control("reset", documentId));
    }

    private void openThroughStockFiles(String documentId) {
        openThroughStockFiles(UnknownSizePipeDocumentsProvider.TITLE, documentId);
    }

    private void openThroughStockFiles(String rootLabel, String documentId) {
        Intent launch = targetContext.getPackageManager().getLaunchIntentForPackage(APP);
        assertNotNull("Candidate app launcher activity", launch);
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        targetContext.startActivity(launch);
        awaitPackage(APP, UI_WAIT_MS);

        UiObject2 openFile = visible(By.pkg(APP).res("open_document"));
        assertEquals("Require a single real app Open file action", 1,
                device.findObjects(By.pkg(APP).res("open_document")).size());
        openFile.click();

        String picker = awaitStockFilesForeground();
        UiObject2 roots = optionalOne(stockRes(picker, "roots_list"));
        if (roots == null) {
            UiObject2 toolbar = awaitOne(stockRes(picker, "toolbar"), UI_WAIT_MS);
            UiObject2 drawer = optionalOne(toolbar.findObjects(
                    By.pkg(picker).desc("Open navigation drawer")));
            if (drawer == null) drawer = optionalOne(toolbar.findObjects(
                    By.pkg(picker).desc("Show roots")));
            assertNotNull("Stock Files root navigation control", drawer);
            Rect drawerBounds = drawer.getVisibleBounds();
            assertTrue("Stock Files drawer must be visible", drawerBounds.width() > 0 && drawerBounds.height() > 0);
            drawer.click();
            roots = awaitOne(stockRes(picker, "roots_list"), UI_WAIT_MS);
        }

        UiObject2 rootTitle = oneWithin(roots,
                By.pkg(picker).res("android:id/title").text(rootLabel));
        clickVisibleRow(roots, rootTitle, picker);
        awaitToolbarTitle(picker, rootLabel);
        UiObject2 documents = awaitOne(stockRes(picker, "dir_list"), UI_WAIT_MS);
        UiObject2 fileTitle = oneWithin(documents, By.pkg(picker).text(documentId));
        clickVisibleRow(documents, fileTitle, picker);

        awaitPackage(APP, UI_WAIT_MS);
        device.waitForIdle(500);
    }

    private void clickVisibleRow(UiObject2 container, UiObject2 title, String ownerPackage) {
        Rect listBounds = container.getVisibleBounds();
        Rect titleBounds = title.getVisibleBounds();
        assertTrue("Picker item title must be visibly inside its real list",
                listBounds.width() > 0 && listBounds.height() > 0
                        && titleBounds.width() > 0 && titleBounds.height() > 0
                        && listBounds.contains(titleBounds));
        UiObject2 row = title;
        for (int depth = 0; depth < 4 && row != null && !row.equals(container); depth++) {
            Rect rowBounds = row.getVisibleBounds();
            assertTrue("Picker row must remain inside its list",
                    rowBounds.width() > 0 && rowBounds.height() > 0
                            && listBounds.contains(rowBounds) && rowBounds.contains(titleBounds));
            if (row.isEnabled() && row.isClickable()) {
                assertEquals(ownerPackage, row.getApplicationPackage());
                row.click();
                return;
            }
            row = row.getParent();
        }
        throw new AssertionError("No unambiguous clickable stock Files row for the exact item");
    }

    private static BySelector stockRes(String picker, String name) {
        if (!STOCK_FILES_PACKAGES.contains(picker) || !name.matches("[a-z_]+"))
            throw new AssertionError("Unreviewed stock Files resource");
        return By.pkg(picker).res(Pattern.compile(
                "(?:com\\.android\\.documentsui|com\\.google\\.android\\.documentsui):id/" + name));
    }

    private void awaitToolbarTitle(String picker, String title) {
        long end = SystemClock.elapsedRealtime() + UI_WAIT_MS;
        while (SystemClock.elapsedRealtime() < end) {
            if (!picker.equals(device.getCurrentPackageName())) {
                SystemClock.sleep(100);
                continue;
            }
            UiObject2 toolbar = optionalOne(stockRes(picker, "toolbar"));
            if (toolbar != null) {
                List<UiObject2> matches = toolbar.findObjects(By.pkg(picker).text(title));
                if (matches.size() == 1 && matches.get(0).getVisibleBounds().width() > 0) return;
            }
            SystemClock.sleep(150);
        }
        throw new AssertionError("Selected local-only root was not shown in the stock Files toolbar");
    }

    private String awaitStockFilesForeground() {
        long end = SystemClock.elapsedRealtime() + UI_WAIT_MS;
        while (SystemClock.elapsedRealtime() < end) {
            String current = device.getCurrentPackageName();
            if (STOCK_FILES_PACKAGES.contains(current)) return current;
            SystemClock.sleep(150);
        }
        throw new AssertionError("The app did not open stock Android Files/DocumentsUI");
    }

    private void awaitPackage(String expected, long timeoutMs) {
        long end = SystemClock.elapsedRealtime() + timeoutMs;
        while (SystemClock.elapsedRealtime() < end) {
            if (expected.equals(device.getCurrentPackageName())) return;
            SystemClock.sleep(150);
        }
        assertEquals(expected, device.getCurrentPackageName());
    }

    private UiObject2 visible(BySelector selector) {
        UiObject2 node = awaitOne(selector, UI_WAIT_MS);
        Rect bounds = node.getVisibleBounds();
        assertTrue("Expected UI element must have visible screen bounds",
                bounds.width() > 0 && bounds.height() > 0);
        return node;
    }

    private UiObject2 awaitOne(BySelector selector, long timeoutMs) {
        long end = SystemClock.elapsedRealtime() + timeoutMs;
        while (SystemClock.elapsedRealtime() < end) {
            List<UiObject2> matches = device.findObjects(selector);
            if (matches.size() > 1) throw new AssertionError("Ambiguous UI element: " + selector);
            if (matches.size() == 1) return matches.get(0);
            SystemClock.sleep(150);
        }
        throw new AssertionError("UI element was not present: " + selector);
    }

    private UiObject2 optionalOne(BySelector selector) {
        List<UiObject2> matches = device.findObjects(selector);
        if (matches.size() > 1) throw new AssertionError("Ambiguous UI element: " + selector);
        return matches.isEmpty() ? null : matches.get(0);
    }

    private UiObject2 optionalOne(List<UiObject2> matches) {
        if (matches.size() > 1) throw new AssertionError("Ambiguous scoped UI element");
        return matches.isEmpty() ? null : matches.get(0);
    }

    private UiObject2 oneWithin(UiObject2 parent, BySelector selector) {
        List<UiObject2> matches = parent.findObjects(selector);
        assertEquals("Exact picker item within the actual list", 1, matches.size());
        return matches.get(0);
    }

    private void assertSelectedReadGrant(String documentId) {
        Uri selected = UnknownSizePipeDocumentsProvider.uri(documentId);
        assertEquals("The app must receive a read grant from its OpenDocument result",
                PackageManager.PERMISSION_GRANTED,
                targetContext.checkUriPermission(selected, Process.myPid(), Process.myUid(),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION));
    }

    private void assertDeliveryMatches(String documentId, byte[] expected) throws Exception {
        long end = SystemClock.elapsedRealtime() + UI_WAIT_MS;
        Bundle receipt;
        do {
            receipt = control("delivery", documentId);
            if (receipt.getBoolean("writerFinished") || receipt.getBoolean("signalledPipeError")) break;
            SystemClock.sleep(150);
        } while (SystemClock.elapsedRealtime() < end);

        assertEquals("The selected app flow must open the pipe exactly once", 1,
                receipt.getInt("openCount"));
        assertTrue("The reliable-pipe writer must finish", receipt.getBoolean("writerFinished"));
        assertFalse("A writer error must not masquerade as malformed ZIP input",
                receipt.getBoolean("writeFailed"));
        assertFalse("No reliable-pipe failure may be signalled for this case",
                receipt.getBoolean("signalledPipeError"));
        assertTrue("All fixture bytes must be written before normal EOF",
                receipt.getBoolean("complete"));
        assertEquals(expected.length, receipt.getLong("expectedBytes"));
        assertEquals(expected.length, receipt.getLong("writtenBytes"));
        String expectedSha = DocxSmokeTest.sha(expected);
        assertEquals("Provider source must be the exact fixture/corrupted-fixture bytes",
                expectedSha, receipt.getString("sourceSha256"));
        assertEquals("Hash the actual successfully written chunks, not a separate URI pre-read",
                expectedSha, receipt.getString("writtenSha256"));
    }

    private void assertNoCandidateOpen(String documentId) {
        Bundle receipt = control("delivery", documentId);
        assertEquals("The unselected fixture must not be opened by the candidate",
                0, receipt.getInt("openCount"));
    }

    private byte[] fixtureAssetBytes() throws IOException {
        try (InputStream input = qaContext.getAssets().open("office-rich.docx")) {
            return DocxIndependent.read(input, 4 * 1024 * 1024);
        }
    }

    private Bundle control(String method, String argument) {
        Bundle result = qaContext.getContentResolver().call(
                UnknownSizePipeStatusProvider.URI, method, argument, null);
        assertNotNull("Synthetic pipe status control response: " + method, result);
        return result;
    }
}
