package qa.officeshell.labqa;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;

/** Independent exact synthetic workbook gate. No editor, recovery, or production code calls. */
public final class XlsxIndependent {
    static final String SOURCE_SHA="1ffea810d46f27456c4dc90e4f84c23046bf5d353d8ada69c164c295fd0b419a";
    static final String OLD_TEXT="EDIT-XLSX-001",NEW_TEXT="QA XLSX العربية 123";
    static final String SHEET="xl/worksheets/sheet1.xml";
    static final int CAP=2*1024*1024;
    private static final String NS="http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    private static final Set<String> PARTS=Set.of("[Content_Types].xml","_rels/.rels","docProps/app.xml","docProps/core.xml",
            "xl/_rels/workbook.xml.rels","xl/charts/chart1.xml","xl/drawings/_rels/drawing1.xml.rels","xl/drawings/drawing1.xml",
            "xl/styles.xml","xl/theme/theme1.xml","xl/workbook.xml","xl/worksheets/_rels/sheet1.xml.rels",SHEET,"xl/worksheets/sheet2.xml");
    private static void need(boolean value,String reason)throws IOException{if(!value)throw new IOException(reason);}
    static String sha(byte[] bytes)throws Exception{StringBuilder s=new StringBuilder();for(byte b:MessageDigest.getInstance("SHA-256").digest(bytes))s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
    static byte[] read(InputStream in,int max)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[8192];
        for(int n;(n=in.read(buf))!=-1;){need(n>0&&out.size()<=max-n,"Bounded read refused");out.write(buf,0,n);}
        return out.toByteArray();
    }
    private static Map<String,byte[]> parts(byte[] bytes,File privateScratch)throws IOException{
        need(bytes.length>0&&bytes.length<=CAP,"Workbook compressed bound");
        Map<String,byte[]> map=new LinkedHashMap<>();Map<String,ZipEntry> locals=new HashMap<>();int total=0;
        try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(bytes))){
            for(ZipEntry e;(e=zip.getNextEntry())!=null;){
                String name=e.getName();need(PARTS.contains(name)&&!e.isDirectory()&&!map.containsKey(name),"Unexpected workbook member");
                byte[] raw=read(zip,8*1024*1024-total);total+=raw.length;
                need(raw.length>0,"Empty workbook member");zip.closeEntry();
                CRC32 crc=new CRC32();crc.update(raw);
                need(e.getSize()==raw.length&&e.getCrc()==crc.getValue()&&e.getCompressedSize()>0,
                        "Local workbook member metadata changed");
                locals.put(name,new ZipEntry(e));map.put(name,raw);
            }
        }
        need(map.keySet().equals(PARTS),"Workbook member inventory changed");
        // Streaming local headers alone accept an archive missing its entire
        // central directory and end record. Independently open the exact same
        // bounded bytes with ZipFile, enumerate every central entry and read
        // it to compare size, CRC and payload against the local entry.
        // Only a freshly created private QA cache file is touched.
        need(privateScratch!=null&&privateScratch.isDirectory(),"Private workbook scratch unavailable");
        Path tmp=Files.createTempFile(privateScratch.toPath(),"qa-xlsx-verify-",".zip");
        try {
            Files.write(tmp,bytes);
            try(ZipFile central=new ZipFile(tmp.toFile())){
                need(central.size()==PARTS.size(),"Central workbook member inventory changed");
                Set<String> seen=new HashSet<>();Enumeration<? extends ZipEntry> entries=central.entries();
                while(entries.hasMoreElements()){
                    ZipEntry e=entries.nextElement();String name=e.getName();ZipEntry local=locals.get(name);
                    need(local!=null&&!e.isDirectory()&&seen.add(name),"Unexpected central workbook member");
                    byte[] expected=map.get(name);
                    need(e.getSize()==local.getSize()&&e.getCrc()==local.getCrc()&&e.getMethod()==local.getMethod()&&
                            e.getCompressedSize()==local.getCompressedSize(),"Central/local workbook metadata differs");
                    byte[] raw;try(InputStream in=central.getInputStream(e)){raw=read(in,expected.length);}
                    CRC32 crc=new CRC32();crc.update(raw);
                    need(e.getSize()==raw.length&&e.getCrc()==crc.getValue()&&Arrays.equals(expected,raw),
                            "Central/local workbook bytes differ");
                }
                need(seen.equals(PARTS),"Central workbook member inventory changed");
            }
        }finally{Files.delete(tmp);}
        return map;
    }
    private static Document xml(byte[] bytes)throws Exception{
        need(bytes!=null&&bytes.length>0&&bytes.length<=2*1024*1024,"Bounded worksheet XML");
        String raw=new String(bytes,StandardCharsets.UTF_8);
        need(!raw.contains("\u0000")&&!java.util.regex.Pattern.compile("<!\\s*(DOCTYPE|ENTITY)",java.util.regex.Pattern.CASE_INSENSITIVE).matcher(raw).find(),"Unsafe worksheet XML");
        DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);f.setExpandEntityReferences(false);
        javax.xml.parsers.DocumentBuilder b=f.newDocumentBuilder();b.setEntityResolver((a,c)->{throw new org.xml.sax.SAXException("External XML refused");});
        Document d=b.parse(new ByteArrayInputStream(bytes));need(NS.equals(d.getDocumentElement().getNamespaceURI())&&"worksheet".equals(d.getDocumentElement().getLocalName()),"Wrong worksheet root");return d;
    }
    private static Element child(Element parent,String tag)throws IOException{
        Element match=null;for(Node n=parent.getFirstChild();n!=null;n=n.getNextSibling())if(n.getNodeType()==Node.ELEMENT_NODE&&NS.equals(n.getNamespaceURI())&&tag.equals(n.getLocalName())){
            need(match==null,"Duplicate worksheet child");match=(Element)n;
        }
        need(match!=null,"Missing worksheet child");return match;
    }
    private static Element cell(Document d,String ref)throws IOException{
        NodeList list=d.getElementsByTagNameNS(NS,"c");Element match=null;
        for(int i=0;i<list.getLength();i++){Element e=(Element)list.item(i);if(ref.equals(e.getAttribute("r"))){need(match==null,"Duplicate cell");match=e;}}
        need(match!=null,"Missing exact cell");return match;
    }
    private static void exactText(Element e,String expected)throws IOException{need(expected.equals(e.getTextContent()),"Unexpected cell content");}
    private static boolean numeric(Element e){return !e.hasAttribute("t")||"n".equals(e.getAttribute("t"));}
    private static void normalizeNumeric(Element e)throws IOException{need(numeric(e),"Unexpected numeric cell type");e.removeAttribute("t");}
    // Length-delimited semantic tree fingerprint: namespace and attribute
    // identities, element order, all non-markup text and other node kinds.
    // Ignore only xmlns declarations and indentation between elements.
    private static void append(StringBuilder s,String value){if(value==null)value="";s.append(value.length()).append(':').append(value);}
    private static void fp(Node node,StringBuilder s)throws IOException{
        switch(node.getNodeType()){
            case Node.ELEMENT_NODE:
                s.append('E');append(s,node.getNamespaceURI());append(s,node.getLocalName());
                TreeMap<String,String> attrs=new TreeMap<>();NamedNodeMap a=node.getAttributes();
                for(int i=0;i<a.getLength();i++){Node attr=a.item(i);if(!"http://www.w3.org/2000/xmlns/".equals(attr.getNamespaceURI())){
                    String key=String.valueOf(attr.getNamespaceURI())+"#"+attr.getLocalName();need(!attrs.containsKey(key),"Duplicate worksheet attribute");attrs.put(key,attr.getNodeValue());}}
                s.append(attrs.size()).append(';');for(Map.Entry<String,String> e:attrs.entrySet()){append(s,e.getKey());append(s,e.getValue());}
                for(Node ch=node.getFirstChild();ch!=null;ch=ch.getNextSibling())fp(ch,s);s.append('e');break;
            case Node.TEXT_NODE:case Node.CDATA_SECTION_NODE:
                String text=node.getNodeValue();Node parent=node.getParentNode();String tag=parent==null?"":parent.getLocalName();
                if(text.trim().isEmpty()&&!"t".equals(tag)&&!"f".equals(tag)&&!"v".equals(tag)&&!"formula".equals(tag)&&!"formula1".equals(tag)&&!"formula2".equals(tag))break;
                s.append('T');append(s,text);break;
            case Node.COMMENT_NODE:case Node.PROCESSING_INSTRUCTION_NODE:
                s.append('C');append(s,node.getNodeName());append(s,node.getNodeValue());break;
            default:throw new IOException("Unexpected worksheet XML node");
        }
    }
    private static String fingerprint(Document d)throws IOException{StringBuilder s=new StringBuilder();fp(d.getDocumentElement(),s);return s.toString();}
    private static void formula(Document original,Document edited,String ref,String formula,String value)throws IOException{
        Element a=cell(original,ref),b=cell(edited,ref);exactText(child(a,"f"),formula);exactText(child(b,"f"),formula);
        Element av=child(a,"v"),bv=child(b,"v");exactText(av,"");exactText(bv,value);av.setTextContent(value);
    }
    public static void verify(byte[] original,byte[] edited,File privateScratch)throws Exception{
        need(SOURCE_SHA.equals(sha(original))&&!Arrays.equals(original,edited),"Exact source/distinct export required");
        Map<String,byte[]> a=parts(original,privateScratch),b=parts(edited,privateScratch);
        for(String part:PARTS)if(!SHEET.equals(part))need(Arrays.equals(a.get(part),b.get(part)),"Unrelated workbook member changed");
        Document old=xml(a.get(SHEET)),now=xml(b.get(SHEET));
        Element oldB=cell(old,"B2"),newB=cell(now,"B2");normalizeNumeric(oldB);normalizeNumeric(newB);
        exactText(child(oldB,"v"),"1");exactText(child(newB,"v"),"10");child(oldB,"v").setTextContent("10");
        Element oldF=cell(old,"F1"),newF=cell(now,"F1");need("inlineStr".equals(oldF.getAttribute("t"))&&"inlineStr".equals(newF.getAttribute("t")),"Exact inline string required");
        Element f0=child(child(oldF,"is"),"t"),f1=child(child(newF,"is"),"t");exactText(f0,OLD_TEXT);exactText(f1,NEW_TEXT);f0.setTextContent(NEW_TEXT);
        for(int i=2;i<=21;i++)formula(old,now,"D"+i,"B"+i+"*C"+i,String.valueOf(i==2?30:3*(i-1)));
        formula(old,now,"G1","SUM(D2:D21)","657");
        need(fingerprint(old).equals(fingerprint(now)),"Worksheet changed beyond exact edits and recalculated caches");
    }
}
