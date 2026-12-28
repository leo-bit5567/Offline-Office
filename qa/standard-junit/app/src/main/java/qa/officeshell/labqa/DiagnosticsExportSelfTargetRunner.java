package qa.officeshell.labqa;

import androidx.test.runner.AndroidJUnitRunner;

/** Separate runner for supplemental tests that must keep the QA harness alive while the candidate is killed. */
public final class DiagnosticsExportSelfTargetRunner extends AndroidJUnitRunner {
}
