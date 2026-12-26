package qa.officeshell.labqa;

import org.junit.runner.RunWith;
import org.junit.runners.Suite;

/** Proposed dedicated cohort only. Existing workbook class and test name remain exact.
 * Control fails closed if a same-process actual target WebView cannot be witnessed after it. */
@RunWith(Suite.class)
@Suite.SuiteClasses({XlsxUiTest.class,XlsxHostControlTest.class})
public final class XlsxStructuralSuite {}
