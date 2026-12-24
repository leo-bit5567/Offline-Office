package org.example.officeshell
import org.junit.Test
import java.io.File
class OdfFocusedTest {
 @Test fun genuineMixedOdfExports(){val root=File(requireNotNull(javaClass.getResource("/focused-office/fixtures/complex.docx")).toURI()).parentFile.parentFile;for(e in listOf("odt","ods"))OdfPackagePolicy.verify(File(root,"fixtures/fixture.$e"),File(root,"outputs/edited.$e"),e)}
}
