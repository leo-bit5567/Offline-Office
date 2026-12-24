package qa.officeshell.labqa;

import java.io.*;
import java.util.*;
import java.util.zip.*;
import javax.xml.transform.*;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.*;

/** Test-only edited fixture for independent real SAF-copy retry, not an editor output. */
public final class SyntheticDocxStage {
    private static final String W="http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    private static final String MARKER="EDIT-ME-001", TARGET=MARKER+": replace this sentence.";
    private static final String PART="word/document.xml";
    private SyntheticDocxStage(){}
    private static String paragraphText(Element p){
        NodeList t=p.getElementsByTagNameNS(W,"t");StringBuilder b=new StringBuilder();
        for(int i=0;i<t.getLength();i++)b.append(t.item(i).getTextContent());return b.toString();
    }
    public static byte[] create(byte[] original,String token)throws Exception{
        if(token==null||!token.matches("[A-Z0-9]{1,32}"))throw new IOException("Invalid synthetic token");
        Map<String,byte[]> parts=DocxIndependent.unzip(original);
        Document doc=DocxIndependent.parseDocument(parts.get(PART));
        NodeList bodies=doc.getElementsByTagNameNS(W,"body");
        if(bodies.getLength()!=1)throw new IOException("Synthetic body unavailable");
        Element target=null;int hits=0;
        for(Node n=bodies.item(0).getFirstChild();n!=null;n=n.getNextSibling()){
            if(!(n instanceof Element)||!W.equals(n.getNamespaceURI())||!"p".equals(n.getLocalName()))continue;
            String text=paragraphText((Element)n);
            if(text.contains(token))throw new IOException("Synthetic token already present");
            for(int at=text.indexOf(MARKER);at>=0;at=text.indexOf(MARKER,at+MARKER.length()))hits++;
            if(TARGET.equals(text))target=(Element)n;
        }
        if(hits!=1||target==null)throw new IOException("Synthetic edit marker not unique");
        // Insert precisely after the marker, even if it straddles multiple colored runs.
        NodeList nodes=target.getElementsByTagNameNS(W,"t");int remaining=MARKER.length();boolean done=false;
        for(int i=0;i<nodes.getLength();i++){
            Node t=nodes.item(i);String s=t.getTextContent();
            if(remaining>0&&remaining<=s.length()){
                t.setTextContent(s.substring(0,remaining)+token+s.substring(remaining));done=true;break;
            }
            remaining-=s.length();
        }
        if(!done||!paragraphText(target).equals(MARKER+token+TARGET.substring(MARKER.length())))throw new IOException("Synthetic insertion mismatch");
        ByteArrayOutputStream xml=new ByteArrayOutputStream();Transformer x=TransformerFactory.newInstance().newTransformer();
        x.setOutputProperty(OutputKeys.ENCODING,"UTF-8");x.transform(new DOMSource(doc),new StreamResult(xml));
        ByteArrayOutputStream packed=new ByteArrayOutputStream();
        try(ZipOutputStream out=new ZipOutputStream(packed)){
            for(Map.Entry<String,byte[]> item:parts.entrySet()){
                ZipEntry entry=new ZipEntry(item.getKey());entry.setTime(946684800000L);out.putNextEntry(entry);
                out.write(PART.equals(item.getKey())?xml.toByteArray():item.getValue());out.closeEntry();
            }
        }
        byte[] result=packed.toByteArray();DocxIndependent.verify(original,result,token);return result;
    }
}
