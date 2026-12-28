package qa.officeshell.labqa;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Process;
import android.os.SystemClock;
import android.provider.DocumentsContract;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** Supplemental source-only synthetic QA. Not included in the existing strict cohort inventory. */
@RunWith(AndroidJUnit4.class)
public final class DiagnosticsExportLifecycleUiTest {
    private static final String APP = "org.example.officeshell.office";
    private static final String HARNESS = "qa.officeshell.labqa.junit";
    private static final String PDF_NAME = "edit-supported.pdf";
    private static final String REPORT_HEADER = "Offline Office local diagnostic report";
    private static final String SAFE_PIPE_FAILURE = "Could not open file: The file could not be completely read. Download or copy it to local storage, then try again.";
    private static final String EXPORT_OK = "Diagnostic report saved and verified.";
    private static final String EXPORT_RETRY = "Report export was not verified. Try a different local destination.";
    private static final String EXPORT_INTERRUPTED = "Export was interrupted and could not be verified. Export again to a new local file.";
    private static final String EXPORT_ACTION = "Export report";
    private static final String REPORT_COPY_NAME = "qa-diagnostic-export-";
    private static final long WAIT_MS = 45_000L;
    private static final Set<String> STOCK_FILES = new HashSet<>(Arrays.asList(
            "com.android.documentsui", "com.google.android.documentsui"));

    private Context qaContext;
    private Context targetContext;
    private UiDevice device;
    private int harnessPid;
    private int harnessUid;
    private int candidateUid;

    @Before public void setUp() throws Exception {
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        qaContext = instrumentation.getContext();
        targetContext = instrumentation.getTargetContext();
        device = UiDevice.getInstance(instrumentation);
        verifyCandidateFromHarnessPackageManager();
        assertEquals("Synthetic pipe provider is local-only", DocumentsContract.Root.FLAG_LOCAL_ONLY
                        | DocumentsContract.Root.FLAG_SUPPORTS_IS_CHILD,
                pipeControl("root", null).getInt("flags"));
        assertEquals(UnknownSizePipeDocumentsProvider.TITLE,
                pipeControl("root", null).getString("title"));
        FormatQaProvider.prepareAll(qaContext);
        pipeControl("reset", UnknownSizePipeDocumentsProvider.ERROR);
    }

    /** Home typed failure/privacy/export, then confirm that event in the fullscreen PDF diagnostic log. */
    @Test public void homeTypedFailurePersistsIntoFullscreenPdfLogAndExportsExactText() throws Exception {
        String cancelledName = uniqueOutputName();
        String homeOutput = uniqueOutputName();
        String pdfOutput = uniqueOutputName();
        try {
            launchHome();
            tap(By.pkg(APP).res("home_debug_log"));
            String beforeFailure = reportText();
            tap(By.pkg(APP).text("Close"));
            openHomeDocumentFromFiles(UnknownSizePipeDocumentsProvider.TITLE,
                    UnknownSizePipeDocumentsProvider.ERROR);
            assertHomePipeFailure();
            tap(By.pkg(APP).res("home_debug_log"));
            String homeReport = reportText();
            assertPrivateDiagnosticReport(homeReport, "READ_FAILED");
            String homeFailureEvent = typedFailureEventLine(homeReport);
            assertFalse("A newly recorded typed failure is required, not a stale event",
                    beforeFailure.contains(homeFailureEvent));
            assertNoQaExportNames(homeReport, cancelledName, homeOutput, pdfOutput);

            // Cancel after choosing a synthetic output name. Cancellation must leave the report open,
            // create no file, and show neither success nor an export error.
            openExportPicker();
            chooseFilesRoot("Downloads");
            setSaveName(cancelledName);
            cancelCreateDocumentQuietly();
            assertEquals(homeReport, reportText());
            assertNoExportResult();
            assertFalse("Cancelled CreateDocument must not create a synthetic output",
                    downloadsFileExists(cancelledName));

            exportAndVerify(homeReport, homeOutput);
            tap(By.pkg(APP).text("Close"));

            // Start a real synthetic PDF from Home through stock Files. PDF sessions enter focus mode.
            openHomeDocumentFromFiles(FormatQaProvider.TITLE, PDF_NAME);
            visible(By.pkg(APP).res("office_editor"));
            visible(By.pkg(APP).res("exit_fullscreen"));
            visible(By.pkg(APP).res("document_name").text(PDF_NAME));

            // The fullscreen log must expose the same persisted typed failure recorded from Home.
            visible(By.pkg(APP).res("editor_debug_log"));
            visible(By.pkg(APP).res("document_name").text(PDF_NAME));
            tap(By.pkg(APP).res("editor_debug_log"));
            String pdfReport = reportText();
            assertPrivateDiagnosticReport(pdfReport, "READ_FAILED");
            assertTrue("Fullscreen PDF log must retain the exact typed Home failure event",
                    pdfReport.contains(homeFailureEvent));
            assertNoQaExportNames(pdfReport, cancelledName, homeOutput, pdfOutput);
            exportAndVerify(pdfReport, pdfOutput);
        } finally {
            deleteSyntheticDownload(cancelledName);
            deleteSyntheticDownload(homeOutput);
            deleteSyntheticDownload(pdfOutput);
        }
    }

    /** Reclaim only the background app process while stock Files owns the CreateDocument screen. */
    @Test public void filesPickerProcessReclamationChangesPidAndShowsExactSuccessOrRetry() throws Exception {
        String outputName = uniqueOutputName();
        try {
            launchHome();
            tap(By.pkg(APP).res("open_settings"));
            tap(By.pkg(APP).res("settings_debug_log"));
            String expectedReport = reportText();
            byte[] expectedBytes = expectedReport.getBytes(StandardCharsets.UTF_8);
            String expectedSha = DocxSmokeTest.sha(expectedBytes);

            openExportPicker();
            String pickerPackage = awaitStockFiles();
            chooseFilesRoot("Downloads");
            setSaveName(outputName);
            if (!pickerPackage.equals(device.getCurrentPackageName())) {
                device.pressBack();
                device.waitForIdle(250);
            }
            // Reclaim the owner only while the stock DocumentsUI CreateDocument page is foreground.
            assertEquals(pickerPackage, device.getCurrentPackageName());

            int oldPid = packagePid(APP);
            assertTrue("Candidate process must exist before reclamation", oldPid > 0);
            assertHarnessAliveAndDistinct(oldPid);
            String killResult = device.executeShellCommand("am kill " + APP);
            assertNotNull(killResult);
            waitForNoCandidatePid();
            assertHarnessAliveAndDistinct(oldPid);
            assertEquals("Files must stay in front while the app process is reclaimed",
                    pickerPackage, device.getCurrentPackageName());

            clickSaveInStockFiles(pickerPackage);
            awaitPackage(APP, WAIT_MS);
            int newPid = packagePid(APP);
            assertTrue("The relaunched candidate must have a different PID", newPid > 0 && newPid != oldPid);
            assertHarnessAliveAndDistinct(newPid);
            awaitExportOutcome(outputName, expectedBytes, expectedSha);
        } finally {
            deleteSyntheticDownload(outputName);
        }
    }

    private void verifyCandidateFromHarnessPackageManager() throws Exception {
        assertEquals(HARNESS, qaContext.getPackageName());
        assertEquals(HARNESS, targetContext.getPackageName());
        harnessPid = Process.myPid();
        harnessUid = Process.myUid();
        assertTrue("Self-targeted harness process must be alive", harnessPid > 0);
        PackageInfo harness = qaContext.getPackageManager().getPackageInfo(HARNESS, 0);
        assertEquals(harnessUid, harness.applicationInfo.uid);
        PackageInfo candidate = qaContext.getPackageManager().getPackageInfo(APP,
                PackageManager.GET_PERMISSIONS | PackageManager.GET_SIGNING_CERTIFICATES);
        candidateUid = candidate.applicationInfo.uid;
        assertFalse("Candidate and self-targeted harness must have distinct UIDs",
                candidateUid == harnessUid);
        assertEquals(100L, candidate.getLongVersionCode());
        String expectedApk = InstrumentationRegistry.getArguments().getString("expectedSha");
        assertTrue("A full reviewed candidate SHA-256 is required",
                expectedApk != null && expectedApk.matches("[0-9a-f]{64}"));
        try (InputStream input = new FileInputStream(candidate.applicationInfo.sourceDir)) {
            assertEquals(expectedApk,
                    DocxSmokeTest.sha(DocxIndependent.read(input, 64 * 1024 * 1024)));
        }
        String expectedSigner = InstrumentationRegistry.getArguments().getString("expectedSignerSha");
        assertTrue("A full reviewed signer SHA-256 is required",
                expectedSigner != null && expectedSigner.matches("[0-9a-f]{64}"));
        assertNotNull(candidate.signingInfo);
        assertEquals(1, candidate.signingInfo.getApkContentsSigners().length);
        assertEquals(expectedSigner,
                DocxSmokeTest.sha(candidate.signingInfo.getApkContentsSigners()[0].toByteArray()));
        String[] permissions = candidate.requestedPermissions == null
                ? new String[0] : candidate.requestedPermissions;
        assertFalse(Arrays.asList(permissions).contains("android.permission.INTERNET"));
        assertFalse(Arrays.asList(permissions).contains("android.permission.ACCESS_NETWORK_STATE"));
    }

    private void launchHome() {
        Intent launch = qaContext.getPackageManager().getLaunchIntentForPackage(APP);
        assertNotNull("Owner candidate launcher activity", launch);
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        qaContext.startActivity(launch);
        awaitPackage(APP, WAIT_MS);
        visible(By.pkg(APP).res("office_home"));
        visible(By.pkg(APP).res("open_document"));
    }

    private void openHomeDocumentFromFiles(String rootTitle, String documentName) {
        tap(By.pkg(APP).res("open_document"));
        String picker = awaitStockFiles();
        chooseFilesRoot(rootTitle);
        UiObject2 list = visible(stockRes(picker, "dir_list"));
        UiObject2 item = oneWithin(list, By.pkg(picker).text(documentName));
        clickVisibleRow(list, item, picker);
        awaitPackage(APP, WAIT_MS);
        device.waitForIdle(500);
    }

    private void assertHomePipeFailure() {
        visible(By.pkg(APP).text(SAFE_PIPE_FAILURE));
        assertPipeFailureReceipt();
        assertNoSyntheticTextOnCandidate();
    }

    private void assertPipeFailureReceipt() {
        Bundle receipt = pipeControl("delivery", UnknownSizePipeDocumentsProvider.ERROR);
        assertEquals(1, receipt.getInt("openCount"));
        assertTrue(receipt.getBoolean("writerFinished"));
        assertTrue(receipt.getBoolean("writeFailed"));
        assertTrue(receipt.getBoolean("signalledPipeError"));
        assertFalse(receipt.getBoolean("complete"));
        assertTrue(receipt.getLong("writtenBytes") > 0);
    }

    private void assertNoSyntheticTextOnCandidate() {
        for (String marker : privacyMarkers()) {
            assertTrue("Synthetic input detail must not appear in app UI: " + marker,
                    device.findObjects(By.pkg(APP).textContains(marker)).isEmpty());
        }
    }

    private void assertPrivateDiagnosticReport(String report, String failureCode) {
        assertTrue(report.contains(REPORT_HEADER));
        assertTrue(report.contains(" DOCX OPEN_FAILURE " + failureCode + "\n"));
        assertTrue(report.contains("Events (UTC, newest last):"));
        for (String marker : privacyMarkers()) {
            assertFalse("Synthetic name, URI, content, or raw exception must not enter report: " + marker,
                    report.contains(marker));
        }
        assertNoSyntheticTextOnCandidate();
    }

    private String typedFailureEventLine(String report) {
        String[] lines = report.split("\\R");
        for (int i = lines.length - 1; i >= 0; i--) {
            if (lines[i].contains(" DOCX OPEN_FAILURE READ_FAILED")) return lines[i];
        }
        throw new AssertionError("Diagnostic report lacks the typed DOCX read-failure event");
    }

    private String[] privacyMarkers() {
        String uri = UnknownSizePipeDocumentsProvider.uri(UnknownSizePipeDocumentsProvider.ERROR).toString();
        return new String[]{
                UnknownSizePipeDocumentsProvider.ERROR,
                uri,
                UnknownSizePipeDocumentsProvider.AUTH,
                "EDIT-ME-001",
                DocxSmokeTest.TOKEN,
                "Synthetic deliberately signalled local provider failure",
                "java.io.IOException",
                "java.io.FileNotFoundException"
        };
    }

    private void assertNoQaExportNames(String report, String... names) {
        for (String name : names) {
            assertFalse("Synthetic export name must not appear in the diagnostic report: " + name,
                    report.contains(name));
        }
    }

    private String reportText() {
        UiObject2 node = visible(By.pkg(APP).textContains(REPORT_HEADER));
        String text = node.getText();
        assertNotNull("The report must be exposed as visible app text for byte comparison", text);
        assertTrue(text.startsWith(REPORT_HEADER));
        return text;
    }

    private void exportAndVerify(String report, String outputName) throws Exception {
        byte[] expected = report.getBytes(StandardCharsets.UTF_8);
        String expectedSha = DocxSmokeTest.sha(expected);
        assertFalse("Use a unique synthetic Downloads name", downloadsFileExists(outputName));
        openExportPicker();
        String picker = awaitStockFiles();
        chooseFilesRoot("Downloads");
        setSaveName(outputName);
        clickSaveInStockFiles(picker);
        awaitPackage(APP, WAIT_MS);
        visible(By.pkg(APP).text(EXPORT_OK));
        assertTrue("Exported report must have exact UTF-8 byte length and SHA-256",
                downloadsBytesMatch(outputName, expected.length, expectedSha));
    }

    private void openExportPicker() {
        tap(By.pkg(APP).text(EXPORT_ACTION));
        awaitStockFiles();
    }

    private void setSaveName(String name) {
        assertTrue(name.matches("qa-diagnostic-export-[a-f0-9]{12}\\.txt"));
        List<UiObject2> fields = device.findObjects(By.pkg(device.getCurrentPackageName())
                .clazz("android.widget.EditText"));
        assertEquals("Stock CreateDocument must expose exactly one filename field", 1, fields.size());
        fields.get(0).setText(name);
        assertEquals(name, fields.get(0).getText());
    }

    private void cancelCreateDocumentQuietly() {
        String picker = awaitStockFiles();
        long end = SystemClock.elapsedRealtime() + 10_000L;
        while (STOCK_FILES.contains(device.getCurrentPackageName())
                && SystemClock.elapsedRealtime() < end) {
            device.pressBack();
            SystemClock.sleep(250);
            if (!picker.equals(device.getCurrentPackageName())) break;
        }
        awaitPackage(APP, WAIT_MS);
        visible(By.pkg(APP).textContains(REPORT_HEADER));
    }

    private void assertNoExportResult() {
        assertTrue(device.findObjects(By.pkg(APP).text(EXPORT_OK)).isEmpty());
        assertTrue(device.findObjects(By.pkg(APP).text(EXPORT_RETRY)).isEmpty());
        assertTrue(device.findObjects(By.pkg(APP).text(EXPORT_INTERRUPTED)).isEmpty());
        assertTrue("Cancellation must make the next export available",
                enabledVisible(By.pkg(APP).text(EXPORT_ACTION)));
    }

    private void chooseFilesRoot(String rootTitle) {
        String picker = awaitStockFiles();
        UiObject2 toolbar = optional(stockRes(picker, "toolbar"));
        if (toolbar != null && !toolbar.findObjects(By.pkg(picker).text(rootTitle)).isEmpty()) return;
        UiObject2 roots = optional(stockRes(picker, "roots_list"));
        if (roots == null) {
            assertNotNull("Stock Files toolbar", toolbar);
            UiObject2 drawer = optional(toolbar.findObjects(By.pkg(picker).desc("Open navigation drawer")));
            if (drawer == null) drawer = optional(toolbar.findObjects(By.pkg(picker).desc("Show roots")));
            assertNotNull("Stock Files root navigation", drawer);
            drawer.click();
            roots = visible(stockRes(picker, "roots_list"));
        }
        UiObject2 root = oneWithin(roots, By.pkg(picker).res("android:id/title").text(rootTitle));
        clickVisibleRow(roots, root, picker);
        long end = SystemClock.elapsedRealtime() + WAIT_MS;
        while (SystemClock.elapsedRealtime() < end) {
            UiObject2 currentToolbar = optional(stockRes(picker, "toolbar"));
            if (currentToolbar != null
                    && currentToolbar.findObjects(By.pkg(picker).text(rootTitle)).size() == 1) return;
            SystemClock.sleep(150);
        }
        throw new AssertionError("Selected synthetic/Downloads Files root was not shown");
    }

    private void clickSaveInStockFiles(String picker) {
        UiObject2 save = optional(By.pkg(picker).text("Save"));
        if (save == null) save = visible(By.pkg(picker).text("SAVE"));
        assertTrue("CreateDocument Save action must be enabled", save.isEnabled());
        save.click();
    }

    private String awaitStockFiles() {
        long end = SystemClock.elapsedRealtime() + WAIT_MS;
        while (SystemClock.elapsedRealtime() < end) {
            String current = device.getCurrentPackageName();
            if (STOCK_FILES.contains(current)) return current;
            SystemClock.sleep(150);
        }
        throw new AssertionError("The stock Android Files picker did not become foreground");
    }

    private static BySelector stockRes(String picker, String resource) {
        assertTrue(STOCK_FILES.contains(picker));
        assertTrue(resource.matches("[a-z_]+"));
        return By.pkg(picker).res(Pattern.compile(
                "(?:com\\.android\\.documentsui|com\\.google\\.android\\.documentsui):id/" + resource));
    }

    private void clickVisibleRow(UiObject2 list, UiObject2 title, String ownerPackage) {
        Rect listBounds = list.getVisibleBounds();
        Rect titleBounds = title.getVisibleBounds();
        assertTrue("Picker item must be visibly inside its actual list",
                listBounds.width() > 0 && listBounds.height() > 0
                        && titleBounds.width() > 0 && titleBounds.height() > 0
                        && listBounds.contains(titleBounds));
        UiObject2 row = title;
        for (int depth = 0; depth < 4 && row != null && !row.equals(list); depth++) {
            Rect bounds = row.getVisibleBounds();
            if (bounds.width() > 0 && bounds.height() > 0 && listBounds.contains(bounds)
                    && bounds.contains(titleBounds) && row.isEnabled() && row.isClickable()) {
                assertEquals(ownerPackage, row.getApplicationPackage());
                row.click();
                return;
            }
            row = row.getParent();
        }
        throw new AssertionError("No exact clickable row for the selected stock Files item");
    }

    private UiObject2 visible(BySelector selector) {
        UiObject2 node = awaitOne(selector, WAIT_MS);
        Rect bounds = node.getVisibleBounds();
        assertTrue("Expected UI element must be visibly on screen", bounds.width() > 0 && bounds.height() > 0);
        return node;
    }

    private boolean visibleOnScreen(BySelector selector) {
        UiObject2 node = optional(selector);
        if (node == null) return false;
        Rect bounds = node.getVisibleBounds();
        return bounds.width() > 0 && bounds.height() > 0;
    }

    private boolean enabledVisible(BySelector selector) {
        UiObject2 node = optional(selector);
        if (node == null) return false;
        Rect bounds = node.getVisibleBounds();
        return node.isEnabled() && bounds.width() > 0 && bounds.height() > 0;
    }

    private void tap(BySelector selector) {
        UiObject2 node = visible(selector);
        assertTrue("Exact action must be enabled", node.isEnabled());
        node.click();
    }

    private UiObject2 awaitOne(BySelector selector, long timeoutMs) {
        long end = SystemClock.elapsedRealtime() + timeoutMs;
        while (SystemClock.elapsedRealtime() < end) {
            List<UiObject2> matches = device.findObjects(selector);
            if (matches.size() > 1) throw new AssertionError("Ambiguous UI element: " + selector);
            if (matches.size() == 1) return matches.get(0);
            SystemClock.sleep(150);
        }
        throw new AssertionError("Required UI element was not visible: " + selector);
    }

    private UiObject2 optional(BySelector selector) {
        List<UiObject2> matches = device.findObjects(selector);
        if (matches.size() > 1) throw new AssertionError("Ambiguous UI element: " + selector);
        return matches.isEmpty() ? null : matches.get(0);
    }

    private UiObject2 optional(List<UiObject2> matches) {
        if (matches.size() > 1) throw new AssertionError("Ambiguous scoped UI element");
        return matches.isEmpty() ? null : matches.get(0);
    }

    private UiObject2 oneWithin(UiObject2 parent, BySelector selector) {
        List<UiObject2> matches = parent.findObjects(selector);
        assertEquals("One exact item must appear inside the visible Files list", 1, matches.size());
        return matches.get(0);
    }

    private void awaitPackage(String expected, long timeoutMs) {
        long end = SystemClock.elapsedRealtime() + timeoutMs;
        while (SystemClock.elapsedRealtime() < end) {
            if (expected.equals(device.getCurrentPackageName())) return;
            SystemClock.sleep(150);
        }
        assertEquals(expected, device.getCurrentPackageName());
    }

    private Bundle pipeControl(String method, String argument) {
        Bundle result = qaContext.getContentResolver().call(
                UnknownSizePipeStatusProvider.URI, method, argument, null);
        assertNotNull("Synthetic pipe receipt/control " + method, result);
        return result;
    }

    private void assertHarnessAliveAndDistinct(int candidatePid) throws Exception {
        assertEquals("Harness instrumentation PID must remain alive", harnessPid, Process.myPid());
        assertEquals("Harness instrumentation UID must remain unchanged", harnessUid, Process.myUid());
        assertFalse("Harness and candidate must be different processes", harnessPid == candidatePid);
        assertFalse("Harness and candidate must have different UIDs", harnessUid == candidateUid);
        assertEquals("Self-targeted harness PID must remain registered", harnessPid, packagePid(HARNESS));
    }

    private int packagePid(String packageName) throws Exception {
        String raw = device.executeShellCommand("pidof " + packageName).trim();
        assertTrue("Expected exactly one process PID for " + packageName,
                raw.matches("[1-9][0-9]*"));
        return Integer.parseInt(raw);
    }

    private void waitForNoCandidatePid() throws Exception {
        long end = SystemClock.elapsedRealtime() + WAIT_MS;
        while (SystemClock.elapsedRealtime() < end) {
            if (device.executeShellCommand("pidof " + APP).trim().isEmpty()) return;
            assertTrue("Files must remain foreground during process reclamation",
                    STOCK_FILES.contains(device.getCurrentPackageName()));
            SystemClock.sleep(150);
        }
        throw new AssertionError("am kill did not reclaim the background candidate process");
    }

    private void awaitExportOutcome(String outputName, byte[] expectedBytes, String expectedSha)
            throws Exception {
        long end = SystemClock.elapsedRealtime() + 15_000L;
        while (SystemClock.elapsedRealtime() < end) {
            boolean successVisible = visibleOnScreen(By.pkg(APP).text(EXPORT_OK));
            if (successVisible) {
                assertTrue("Visible success requires exact independently verified export bytes",
                        downloadsBytesMatch(outputName, expectedBytes.length, expectedSha));
                return;
            }
            if ((visibleOnScreen(By.pkg(APP).text(EXPORT_RETRY))
                    || visibleOnScreen(By.pkg(APP).text(EXPORT_INTERRUPTED)))
                    && enabledVisible(By.pkg(APP).text(EXPORT_ACTION))) return;
            SystemClock.sleep(200);
        }
        throw new AssertionError("After returning from Files, export must reach exact verified success or visible interrupted/not-verified retry");
    }

    private String uniqueOutputName() {
        return REPORT_COPY_NAME + UUID.randomUUID().toString().replace("-", "").substring(0, 12) + ".txt";
    }

    private boolean downloadsFileExists(String name) {
        assertTrue(name.matches("qa-diagnostic-export-[a-f0-9]{12}\\.txt"));
        String result = shell("if [ -f /sdcard/Download/" + name + " ]; then echo present; else echo absent; fi");
        return "present".equals(result);
    }

    private boolean downloadsBytesMatch(String name, int length, String expectedSha) throws Exception {
        if (!downloadsFileExists(name)) return false;
        String actualLength = shell("stat -c %s /sdcard/Download/" + name);
        if (!Integer.toString(length).equals(actualLength)) return false;
        String digest = shell("sha256sum /sdcard/Download/" + name);
        String[] fields = digest.split("\\s+");
        return fields.length >= 1 && expectedSha.equals(fields[0]);
    }

    private void deleteSyntheticDownload(String name) {
        if (name != null && name.matches("qa-diagnostic-export-[a-f0-9]{12}\\.txt")) {
            try { device.executeShellCommand("rm -f /sdcard/Download/" + name); }
            catch (Exception ignored) { /* Exact random test-owned file only; no other path is touched. */ }
        }
    }

    private String shell(String command) {
        try { return device.executeShellCommand(command).trim(); }
        catch (IOException failure) { throw new AssertionError("Synthetic Downloads check failed"); }
    }
}
