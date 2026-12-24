import java.nio.file.*;
import java.util.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;
import com.android.repository.api.License;
import com.android.repository.impl.generated.v1.LicenseType;
import com.android.repository.impl.meta.TrimStringAdapter;

/** Read-only official SDK license-value/parser cross-check. Never calls setAccepted. */
public final class CheckCanonicalLicense {
 public static void main(String[] args)throws Exception{
    DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);
    f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
    for(String arg:args){
      Path path=Path.of(arg);Document d=f.newDocumentBuilder().parse(path.toFile());
      NodeList entries=d.getElementsByTagNameNS("*","license");
      int count=0;
      for(int i=0;i<entries.getLength();i++){
        Element e=(Element)entries.item(i);
        if(!"android-sdk-license".equals(e.getAttribute("id")))continue;
        count++;
        LicenseType l=new LicenseType();l.setId(e.getAttribute("id"));
        // LicenseType.value has @XmlJavaTypeAdapter(TrimStringAdapter).
        l.setValue(new TrimStringAdapter().unmarshal(e.getTextContent()));
        if(!"24333f8a63b6825ea9c5514f83c2829b004d1fee".equals(l.getLicenseHash()))
          throw new AssertionError("Unexpected terms identity");
        System.out.println(path.getFileName()+" "+l.getValue().length()+" "+l.getLicenseHash());
      }
      if(count!=1)throw new AssertionError("Expected one reviewed SDK terms element");
    }
 }
}
