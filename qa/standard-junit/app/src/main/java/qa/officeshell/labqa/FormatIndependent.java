package qa.officeshell.labqa;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;
import org.xml.sax.InputSource;

/** Independent ZIP/XML and Android framework PDF rendering checks; no production editor calls. */
public final class FormatIndependent {
    static final String OLD_EPUB="EPUB-EDIT-ME-001",NEW_EPUB="QA EPUB edit العربية";
    static final String ARABIC="اللغة العربية — اختبار",KEEP_CHAPTER="PRESERVE-CHAPTER-TWO";
    static final String OLD_PDF="First original",NEW_PDF="Edited Latin";
    static final String OPF="OEBPS/content.opf",CHAPTER="OEBPS/one.xhtml";
    private static final String O="http://www.idpf.org/2007/opf",X="http://www.w3.org/1999/xhtml";
    private static void need(boolean b,String why)throws IOException{if(!b)throw new IOException(why);}
    static byte[] read(InputStream in,int max)throws IOException{
        ByteArrayOutputStream o=new ByteArrayOutputStream();byte[] buffer=new byte[8192];
        for(int n;(n=in.read(buffer))!=-1;){need(n>0&&o.size()<=max-n,"Input exceeds QA bound");o.write(buffer,0,n);}return o.toByteArray();
    }
    private static Map<String,byte[]> packageParts(byte[] bytes)throws IOException{
        need(bytes.length<=4*1024*1024,"EPUB compressed cap");Map<String,byte[]> m=new LinkedHashMap<>();int total=0;
        try(ZipInputStream in=new ZipInputStream(new ByteArrayInputStream(bytes))){
            for(ZipEntry e;(e=in.getNextEntry())!=null;){
                String n=e.getName();need(!e.isDirectory()&&!n.startsWith("/")&&!n.contains("..")&&!m.containsKey(n)&&m.size()<128,"Unsafe ZIP");
                if(m.isEmpty())need(n.equals("mimetype")&&e.getMethod()==ZipEntry.STORED,"First mimetype not stored");
                byte[] raw=read(in,8*1024*1024-total);total+=raw.length;m.put(n,raw);
            }
        }
        need(Arrays.equals(m.get("mimetype"),"application/epub+zip".getBytes(java.nio.charset.StandardCharsets.UTF_8)),"Wrong mimetype");
        return m;
    }
    private static Document xml(byte[] bytes)throws Exception{
        need(bytes!=null,"Missing XML");String s=new String(bytes,java.nio.charset.StandardCharsets.UTF_8);
        need(!s.contains("<!DOCTYPE")&&!s.contains("<!ENTITY")&&!s.contains("\u0000"),"Unsafe XML");
        DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);
        // Reject DOCTYPE/ENTITY lexically before parse, no external resolver fallback.
        javax.xml.parsers.DocumentBuilder b=f.newDocumentBuilder();
        b.setEntityResolver((pub,sys)->{throw new org.xml.sax.SAXException("No external XML resolution");});
        return b.parse(new ByteArrayInputStream(bytes));
    }
    private static String text(Document d,String ns,String tag){
        NodeList nodes=d.getElementsByTagNameNS(ns,tag);StringBuilder s=new StringBuilder();for(int i=0;i<nodes.getLength();i++)s.append(nodes.item(i).getTextContent()).append("\n");return s.toString();
    }
    private static String fingerprint(Node node,boolean ignoreModified){
        if(node.getNodeType()==Node.TEXT_NODE||node.getNodeType()==Node.CDATA_SECTION_NODE)return node.getNodeValue();
        if(node.getNodeType()!=Node.ELEMENT_NODE)return "";
        Element e=(Element)node;TreeMap<String,String> attrs=new TreeMap<>();
        NamedNodeMap a=e.getAttributes();for(int i=0;i<a.getLength();i++){Node v=a.item(i);if(!"http://www.w3.org/2000/xmlns/".equals(v.getNamespaceURI()))attrs.put(v.getNamespaceURI()+"#"+v.getLocalName(),v.getNodeValue());}
        StringBuilder s=new StringBuilder("<").append(e.getNamespaceURI()).append("#").append(e.getLocalName()).append(attrs).append(">");
        if(ignoreModified&&"meta".equals(e.getLocalName())&&"dcterms:modified".equals(e.getAttribute("property")))s.append("TIMESTAMP");
        else for(Node c=node.getFirstChild();c!=null;c=c.getNextSibling())s.append(fingerprint(c,ignoreModified));
        return s.append("</>").toString();
    }
    public static void verifyEpub(byte[] original,byte[] edited)throws Exception{
        Map<String,byte[]> a=packageParts(original),b=packageParts(edited);need(a.keySet().equals(b.keySet()),"EPUB entry inventory changed");
        for(String n:a.keySet())if(!n.equals(OPF)&&!n.equals(CHAPTER))need(Arrays.equals(a.get(n),b.get(n)),"Unrelated EPUB resource changed");
        Document op0=xml(a.get(OPF)),op1=xml(b.get(OPF));
        need(op1.getDocumentElement().getAttribute("version").startsWith("3"),"Not EPUB3");
        need(fingerprint(op0.getDocumentElement(),true).equals(fingerprint(op1.getDocumentElement(),true)),"OPF changed beyond timestamp");
        Document old=xml(a.get(CHAPTER)),now=xml(b.get(CHAPTER));
        String oldFp=fingerprint(old.getDocumentElement(),false),newFp=fingerprint(now.getDocumentElement(),false);
        need(oldFp.contains(OLD_EPUB)&&oldFp.indexOf(OLD_EPUB)==oldFp.lastIndexOf(OLD_EPUB),"Ambiguous fixture marker");
        need(newFp.equals(oldFp.replace(OLD_EPUB,NEW_EPUB)),"Unrelated chapter structure/content changed");
        need(text(now,X,"p").contains(ARABIC),"Arabic paragraph lost");
        boolean rtl=false;NodeList ps=now.getElementsByTagNameNS(X,"p");for(int i=0;i<ps.getLength();i++){Element e=(Element)ps.item(i);if(e.getTextContent().contains(ARABIC)&&"rtl".equals(e.getAttribute("dir")))rtl=true;}
        need(rtl,"RTL direction metadata lost");need(text(xml(b.get("OEBPS/two.xhtml")),X,"p").contains(KEEP_CHAPTER),"Untouched chapter marker lost");
    }
    private static Bitmap page(PdfRenderer renderer,int i)throws IOException{
        try(PdfRenderer.Page pg=renderer.openPage(i)){
            need(pg.getWidth()>0&&pg.getHeight()>0&&pg.getWidth()<=1600&&pg.getHeight()<=1600,"Unexpected PDF page size");
            Bitmap bitmap=Bitmap.createBitmap(pg.getWidth(),pg.getHeight(),Bitmap.Config.ARGB_8888);bitmap.eraseColor(Color.WHITE);
            pg.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);return bitmap;
        }
    }
    static void verifyPdfRaster(File scratch,byte[] original,byte[] edited)throws Exception{
        need(original.length<=16*1024*1024&&edited.length<=16*1024*1024&&!Arrays.equals(original,edited),"Expected distinct output");
        File a=File.createTempFile("format-before-",".pdf",scratch),b=File.createTempFile("format-after-",".pdf",scratch);
        try{
            try(FileOutputStream s=new FileOutputStream(a)){s.write(original);}try(FileOutputStream s=new FileOutputStream(b)){s.write(edited);}
            try(ParcelFileDescriptor fa=ParcelFileDescriptor.open(a,ParcelFileDescriptor.MODE_READ_ONLY);ParcelFileDescriptor fb=ParcelFileDescriptor.open(b,ParcelFileDescriptor.MODE_READ_ONLY);PdfRenderer ra=new PdfRenderer(fa);PdfRenderer rb=new PdfRenderer(fb)){
                need(ra.getPageCount()==3&&rb.getPageCount()==3,"PDF page count changed");
                for(int i=0;i<3;i++){Bitmap x=page(ra,i),y=page(rb,i);
                    try{
                        need(x.getWidth()==y.getWidth()&&x.getHeight()==y.getHeight(),"PDF dimensions changed");
                        int nonwhite=0,changed=0;
                        for(int row=0;row<x.getHeight();row++)for(int col=0;col<x.getWidth();col++){
                            int p=x.getPixel(col,row),q=y.getPixel(col,row);
                            if(q!=Color.WHITE)nonwhite++;
                            if(p!=q){changed++;if(i==0)need(col>=40&&col<=250&&row>=45&&row<=100,"Unrelated first-page PDF region changed");}
                        }
                        need(nonwhite>50,"Reopened PDF render is blank");
                        if(i==0)need(changed>20,"Edited PDF region did not visually change");
                        else need(changed==0,"Untouched PDF page changed");
                    }finally{x.recycle();y.recycle();}
                }
            }
        }finally{a.delete();b.delete();}
    }
}
