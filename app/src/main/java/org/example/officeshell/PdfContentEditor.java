package org.example.officeshell;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;

/**
 * Preservation-first classic-xref PDF editor. Rewrites selected existing content streams,
 * never the page or image as a raster. No native parsing, external resources or document
 * regeneration. Unsupported structures are refused, not flattened. Latin standard-font
 * one-run replacement and axis-aligned isolated image/text geometry are intentionally
 * separate from the existing shaped native text route.
 */
public final class PdfContentEditor {
    private static final int MAX=16*1024*1024, STREAM=4*1024*1024, MAX_OBJECTS=4096, MAX_TOKENS=160000, MAX_EDIT_PAGES=128;
    private static final Set<String> FORBIDDEN=Set.of("Encrypt","Prev","XRefStm","ObjStm","XRef","ByteRange","Sig","JavaScript","JS","Launch","AA","OpenAction","EmbeddedFiles","EmbeddedFile","RichMedia","XFA","AcroForm","Annots","ToUnicode","Differences","ActualText","StructTreeRoot");
    private static final Set<String> FONT_NAMES=Set.of("Helvetica","Helvetica-Bold","Helvetica-Oblique","Helvetica-BoldOblique","Times-Roman","Times-Bold","Times-Italic","Times-BoldItalic","Courier","Courier-Bold","Courier-Oblique","Courier-BoldOblique");
    private static final Set<String> OPERATORS=Set.of("q","Q","cm","w","J","j","M","d","ri","i","gs","m","l","c","v","y","h","re","S","s","f","F","f*","B","B*","b","b*","n","W","W*","BT","ET","Tc","Tw","Tz","TL","Tf","Tr","Ts","Td","TD","Tm","T*","Tj","TJ","'","\"","d0","d1","CS","cs","SC","SCN","sc","scn","G","g","RG","rg","K","k","sh","Do","MP","DP","BMC","BDC","EMC","BX","EX");
    private static IllegalArgumentException bad(){return new IllegalArgumentException("Unsupported or malformed PDF content structure");}
    private static void need(boolean b){if(!b)throw bad();}
    private static String latin(byte[] b){return new String(b,StandardCharsets.ISO_8859_1);}
    private static byte[] bytes(String s){return s.getBytes(StandardCharsets.ISO_8859_1);}
    private static void append(ByteArrayOutputStream out,byte[] b){out.write(b,0,b.length);}
    private static boolean ws(char c){return c==0||c==9||c==10||c==12||c==13||c==32;}
    private static boolean delim(char c){return ws(c)||"()<>[]{}/%".indexOf(c)>=0;}
    private static boolean number(String s){return s.matches("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)");}
    private static int integer(String s){need(s.matches("[0-9]{1,10}"));long n=Long.parseLong(s);need(n<=Integer.MAX_VALUE);return (int)n;}
    private static double numeric(V a){need(a.kind=='n');double x=Double.parseDouble(a.value);need(Double.isFinite(x)&&Math.abs(x)<=1000000);return x;}
    private static String sha(byte[] in){try{return HexFormatCompat.hex(MessageDigest.getInstance("SHA-256").digest(in));}catch(Exception e){throw new IllegalStateException(e);}}
    private static final class HexFormatCompat{static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte v:b){s.append(Character.forDigit((v>>>4)&15,16));s.append(Character.forDigit(v&15,16));}return s.toString();}}
    static class V {
        final char kind; final String value; final int first,last; final List<V> arr; final Map<String,V> dict;final int generation;
        V(char k,String v,int f,int l,List<V>a,Map<String,V>d){this(k,v,f,l,a,d,0);}
        V(char k,String v,int f,int l,List<V>a,Map<String,V>d,int g){kind=k;value=v;first=f;last=l;arr=a;dict=d;generation=g;}
        V(char k,String v,int f,int l){this(k,v,f,l,null,null);}
        V get(String key){return dict==null?null:dict.get(key);}
        boolean name(String x){return kind=='/'&&value.equals(x);}
        int ref(){need(kind=='r');return integer(value);}
        int asInt(){need(kind=='n');return integer(value);}
    }
    /** Exact logical PDF tokens; strings, escapes, comments and names never interpreted as operators. */
    static class Lex {
        final String s; int p,end,tokens; private final java.util.function.Predicate<String> denied;private final boolean allGenerations;
        Lex(String s,int p,int end){this(s,p,end,false);}
        Lex(String s,int p,int end,boolean modern){this(s,p,end,modern?ModernPdfPreflight.FORBIDDEN::contains:FORBIDDEN::contains,false);}
        // A separate read-only metadata policy can share the already bounded PDF
        // lexical grammar, without weakening either native editing profile.
        Lex(String s,int p,int end,java.util.function.Predicate<String> denied,boolean allGenerations){this.s=s;this.p=p;this.end=end;this.denied=denied;this.allGenerations=allGenerations;}
        private boolean forbidden(String name){return denied.test(name);}
        void skip(){while(p<end){char c=s.charAt(p);if(ws(c)){p++;continue;}if(c=='%'){while(p<end&&s.charAt(p)!='\r'&&s.charAt(p)!='\n')p++;continue;}break;}}
        boolean starts(String x){return p+x.length()<=end&&s.startsWith(x,p);}
        String word(){skip();int f=p;while(p<end&&!delim(s.charAt(p)))p++;need(p>f);return s.substring(f,p);}
        void keyword(String k){need(word().equals(k));}
        V read(int depth,boolean refs){
            skip();need(depth<=24&&p<end&&++tokens<=MAX_TOKENS);int f=p;char c=s.charAt(p++);
            if(c=='/'){
                StringBuilder o=new StringBuilder();while(p<end&&!delim(s.charAt(p))){char h=s.charAt(p++);if(h=='#'){need(p+2<=end);int a=Character.digit(s.charAt(p++),16),b=Character.digit(s.charAt(p++),16);need(a>=0&&b>=0);h=(char)(a*16+b);}need(h>0&&o.length()<256);o.append(h);}
                need(o.length()>0&&!forbidden(o.toString()));return new V('/',o.toString(),f,p);
            }
            if(c=='('){
                StringBuilder o=new StringBuilder();int nest=1;
                while(p<end&&nest>0){char h=s.charAt(p++);if(h=='\\'){
                    need(p<end);h=s.charAt(p++);if(h=='\r'||h=='\n'){if(h=='\r'&&p<end&&s.charAt(p)=='\n')p++;continue;}
                    if(h>='0'&&h<='7'){int n=h-'0';for(int i=0;i<2&&p<end&&s.charAt(p)>='0'&&s.charAt(p)<='7';i++)n=n*8+s.charAt(p++)-'0';h=(char)(n&255);}
                    else if(h=='n')h='\n';else if(h=='r')h='\r';else if(h=='t')h='\t';else if(h=='b')h='\b';else if(h=='f')h='\f';
                }else if(h=='('){need(++nest<=24);}else if(h==')'){if(--nest==0)break;}else if(h=='\r'){if(p<end&&s.charAt(p)=='\n')p++;h='\n';}
                    need(o.length()<STREAM);o.append(h);
                }need(nest==0);return new V('s',o.toString(),f,p);
            }
            if(c=='<'&&p<end&&s.charAt(p)=='<'){
                p++;Map<String,V> out=new LinkedHashMap<>();while(true){skip();need(p<end);if(starts(">>")){p+=2;break;}V key=read(depth+1,false);need(key.kind=='/'&&!out.containsKey(key.value)&&out.size()<2048&&!forbidden(key.value));out.put(key.value,read(depth+1,true));}return new V('d',"",f,p,null,out);
            }
            if(c=='<'){
                StringBuilder o=new StringBuilder();int high=-1;while(p<end&&s.charAt(p)!='>'){char h=s.charAt(p++);if(ws(h))continue;int n=Character.digit(h,16);need(n>=0&&o.length()<STREAM);if(high<0)high=n;else{o.append((char)(16*high+n));high=-1;}}need(p<end);p++;if(high>=0)o.append((char)(16*high));return new V('s',o.toString(),f,p);
            }
            if(c=='['){
                List<V> a=new ArrayList<>();while(true){skip();need(p<end&&a.size()<MAX_TOKENS);if(s.charAt(p)==']'){p++;break;}a.add(read(depth+1,refs));}return new V('a',"",f,p,a,null);
            }
            need(!delim(c));while(p<end&&!delim(s.charAt(p)))p++;String w=s.substring(f,p);need(w.length()<256);
            if(number(w)){
                if(refs&&w.matches("[0-9]{1,9}")){
                    int saved=p;skip();int z=p;while(p<end&&!delim(s.charAt(p)))p++;String g=s.substring(z,p);skip();
                    if((g.equals("0")||allGenerations&&g.matches("[0-9]{1,5}")&&Integer.parseInt(g)<=65535)&&starts("R")&&(p+1==end||delim(s.charAt(p+1)))){p++;return new V('r',w,f,p,null,null,Integer.parseInt(g));}p=saved;
                }return new V('n',w,f,p);
            }
            return new V('w',w,f,p);
        }
    }
    private static class Obj {
        final int id,start,end; final V value; final int streamStart; int streamEnd,logicalEnd; 
        Obj(int id,int start,int end,V value,int streamStart){this.id=id;this.start=start;this.end=end;this.value=value;this.streamStart=streamStart;}
    }
    private static class Page {
        final int index;final double width,height; final V resources;final List<Integer> contents,allContents;
        Page(int i,double w,double h,V r,List<Integer> c,List<Integer> all){index=i;width=w;height=h;resources=r;contents=c;allContents=all;}
    }
    public enum Kind { TEXT, IMAGE }
    public static final class Target {
        public final String id,label,text; public final Kind kind; public final int page;
        public final double x,y,width,height; public final boolean canReplace,canMove,canResize,canReplaceImage; public final int pixelWidth,pixelHeight; private final int imageId;
        private final int stream,first,last,geometryFirst,geometryLast; private final String geometryPrefix;
        private Target(String id,String label,String text,Kind kind,int page,double x,double y,double w,double h,boolean replace,boolean move,boolean resize,int stream,int first,int last,int gf,int gl,String prefix,int imageId,int pixelWidth,int pixelHeight){
            this.id=id;this.label=label;this.text=text;this.kind=kind;this.page=page;this.x=x;this.y=y;width=w;height=h;canReplace=replace;canMove=move;canResize=resize;this.stream=stream;this.first=first;this.last=last;geometryFirst=gf;geometryLast=gl;geometryPrefix=prefix;this.imageId=imageId;this.pixelWidth=pixelWidth;this.pixelHeight=pixelHeight;canReplaceImage=imageId>0;
        }
    }
    static Target modernTarget(int page,int object,int type,String text,double x,double y,double w,double h,int pw,int ph){
        need(type==1||type==3);boolean image=type==3,replaceImage=image&&pw>0&&ph>0&&pw<=1024&&ph<=1024;
        return new Target("M:"+page+":"+object+":"+type,image?"Image · object "+(object+1):"Text · "+shortText(text),text,image?Kind.IMAGE:Kind.TEXT,page,x,y,image?w:0,image?h:0,!image,true,image,-1,-1,-1,-1,-1,"",replaceImage?1:-1,pw,ph);
    }
    public static final class Edit {
        public final String id,replacement; public final Double x,y,width,height; private final byte[] imagePng;
        public Edit(String id,String replacement,Double x,Double y,Double width,Double height){this(id,replacement,x,y,width,height,null);}
        public Edit(String id,String replacement,Double x,Double y,Double width,Double height,byte[] imagePng){this.id=id;this.replacement=replacement;this.x=x;this.y=y;this.width=width;this.height=height;need(imagePng==null||imagePng.length<=EpubPng.ENCODED_CAP);this.imagePng=imagePng==null?null:imagePng.clone();}
        byte[] imagePngCopy(){return imagePng==null?null:imagePng.clone();}
    }
    public static final class Inspection {
        public final String sourceHash; public final List<Target> targets; public final int pageCount;public final boolean nativeTextSafe;
        Inspection(String h,List<Target> t,int n,boolean safe){sourceHash=h;targets=Collections.unmodifiableList(t);pageCount=n;nativeTextSafe=safe;}
    }
    private final String raw; private final TreeMap<Integer,Obj> objects=new TreeMap<>();private final List<Obj> physical=new ArrayList<>();
    private final List<Page> pages=new ArrayList<>();private final Map<Integer,Integer> refs=new HashMap<>();
    private final Map<Integer,String> streams=new HashMap<>();private final List<Target> targets=new ArrayList<>();
    private final String trailer;private final int xref,objectCount;private final Map<Integer,String> freeEntries=new HashMap<>();
    private PdfContentEditor(byte[] in){
        need(in!=null&&in.length>=32&&in.length<=MAX);raw=latin(in);need(raw.startsWith("%PDF-1.")&&Character.isDigit(raw.charAt(7)));
        int start=raw.lastIndexOf("startxref");need(start>8&&raw.length()-start<256);Lex tail=new Lex(raw,start,raw.length());tail.keyword("startxref");xref=integer(tail.word());need(xref>=8&&xref<start);tail.skip();
        // skip() consumes the EOF comment, so check the actual anchored raw tail independently.
        need(raw.substring(start).matches("startxref[\\x00\\t\\n\\f\\r ]+[0-9]+[\\x00\\t\\n\\f\\r ]+%%EOF[\\x00\\t\\n\\f\\r ]*"));
        Lex x=new Lex(raw,xref,start);x.keyword("xref");Map<Integer,Integer> offsets=new HashMap<>();Set<Integer> ids=new HashSet<>();
        while(true){x.skip();if(x.starts("trailer")){x.keyword("trailer");break;}int first=integer(x.word()),count=integer(x.word());need(count>0&&first>=0&&first+count<=MAX_OBJECTS);
            for(int i=0;i<count;i++){int id=first+i,off=integer(x.word()),gen=integer(x.word());String flag=x.word();need(ids.add(id)&&gen<=65535);if(flag.equals("n")){need(id>0&&gen==0&&off>=8&&off<xref);offsets.put(id,off);}else {need(flag.equals("f"));freeEntries.put(id,String.format(Locale.ROOT,"%010d %05d f \n",off,gen));}}
        }
        V t=x.read(0,true);need(t.kind=='d'&&t.get("Size")!=null&&t.get("Root")!=null&&t.get("Root").kind=='r');objectCount=t.get("Size").asInt();need(objectCount>1&&objectCount<=MAX_OBJECTS&&ids.size()==objectCount&&ids.contains(0)&&!offsets.containsKey(0));
        for(int i=0;i<objectCount;i++)need(ids.contains(i)); x.skip();need(x.p==start);trailer=raw.substring(t.first,t.last);
        List<Map.Entry<Integer,Integer>> order=new ArrayList<>(offsets.entrySet());order.sort(Map.Entry.comparingByValue());
        need(!order.isEmpty());int objectTokens=0;
        for(int i=0;i<order.size();i++){
            int id=order.get(i).getKey(),off=order.get(i).getValue(),end=i+1<order.size()?order.get(i+1).getValue():xref;
            need(off<end);Lex l=new Lex(raw,off,end);need(integer(l.word())==id&&l.word().equals("0"));l.keyword("obj");V v=l.read(0,true);need((objectTokens+=l.tokens)<=300000);l.skip();
            int stream=-1;if(l.starts("stream")){need(v.kind=='d');l.keyword("stream");need(l.p<end);if(raw.charAt(l.p)=='\r'){l.p++;if(l.p<end&&raw.charAt(l.p)=='\n')l.p++;}else{need(raw.charAt(l.p)=='\n');l.p++;}stream=l.p;}
            Obj o=new Obj(id,off,end,v,stream);objects.put(id,o);physical.add(o);
        }
        // Resolve indirect lengths only after xref has provided every object.
        for(Obj o:physical){
            Lex l=new Lex(raw,o.streamStart>=0?o.streamStart:o.value.last,o.end);
            if(o.streamStart>=0){V len=resolve(o.value.get("Length"));int n=len.asInt();need(n>=0&&n<=MAX&&o.streamStart<=o.end-n);o.streamEnd=o.streamStart+n;l.p=o.streamEnd;l.keyword("endstream");}
            l.keyword("endobj");o.logicalEnd=l.p;l.skip();need(l.p==o.end);
            scanRefs(o.value,0);
        }scanRefs(t,0);
        V catalog=resolve(t.get("Root"));need(catalog.kind=='d'&&hasName(catalog,"Type","Catalog"));walkPages(catalog.get("Pages"),null,null,false,-1,new HashSet<>(),0);need(!pages.isEmpty()&&pages.size()<=MAX_EDIT_PAGES);
        int decodedTotal=0;for(Page pg:pages)for(int id:pg.contents){if(refs.getOrDefault(id,0)!=1)continue;Obj o=objects.get(id);try{String content=content(o);need((decodedTotal+=content.length())<=8*1024*1024);List<Target> found=scan(pg,o,content);need(targets.size()+found.size()<=4096);streams.put(id,content);targets.addAll(found);}catch(IllegalArgumentException unsupported){/* never edit a partially inspected stream */}}
    }
    private V resolve(V v){need(v!=null);if(v.kind=='r'){Obj o=objects.get(v.ref());need(o!=null);return o.value;}return v;}
    private void scanRefs(V v,int depth){need(depth<=24);if(v.kind=='r'){need(objects.containsKey(v.ref()));refs.merge(v.ref(),1,Integer::sum);}else if(v.arr!=null)for(V a:v.arr)scanRefs(a,depth+1);else if(v.dict!=null)for(V a:v.dict.values())scanRefs(a,depth+1);else if(v.kind=='w')need(Set.of("true","false","null").contains(v.value));}
    private static boolean hasName(V v,String key,String name){V a=v.get(key);return a!=null&&a.name(name);}
    private void walkPages(V reference,V media,V resources,boolean restricted,int parentId,Set<Integer> visited,int depth){
        need(reference!=null&&depth<=16&&reference.kind=='r'&&visited.add(reference.ref())&&pages.size()<MAX_EDIT_PAGES);V d=resolve(reference);need(d.kind=='d');V parent=d.get("Parent");need(parentId<0?parent==null:parent!=null&&parent.kind=='r'&&parent.ref()==parentId);
        if(d.get("MediaBox")!=null)media=resolve(d.get("MediaBox"));if(d.get("Resources")!=null)resources=resolve(d.get("Resources"));
        restricted=restricted||d.get("CropBox")!=null||d.get("UserUnit")!=null||(d.get("Rotate")!=null&&numeric(resolve(d.get("Rotate")))!=0);
        if(hasName(d,"Type","Pages")){V kids=resolve(d.get("Kids"));need(kids.kind=='a'&&!kids.arr.isEmpty());int before=pages.size();for(V k:kids.arr)walkPages(k,media,resources,restricted,reference.ref(),visited,depth+1);need(resolve(d.get("Count")).asInt()==pages.size()-before);return;}
        need(hasName(d,"Type","Page")&&media!=null&&media.kind=='a'&&media.arr.size()==4&&resources!=null&&resources.kind=='d');
        double left=numeric(media.arr.get(0)),bottom=numeric(media.arr.get(1)),w=numeric(media.arr.get(2)),h=numeric(media.arr.get(3)); boolean editable=!restricted&&left==0&&bottom==0&&w>0&&h>0&&w<=4000&&h<=4000&&d.get("CropBox")==null&&d.get("UserUnit")==null&&(d.get("Rotate")==null||numeric(resolve(d.get("Rotate")))==0);
        V c=d.get("Contents");List<Integer> contents=new ArrayList<>(),all=new ArrayList<>();
        // Multiple streams may share graphics/text state; refuse them rather than guessing.
        if(editable&&c!=null&&c.kind=='r'&&objects.get(c.ref()).streamStart>=0)contents.add(c.ref());
        else if(editable&&c!=null&&resolve(c).kind=='a'&&resolve(c).arr.size()==1&&resolve(c).arr.get(0).kind=='r')contents.add(resolve(c).arr.get(0).ref());
        if(c!=null){if(c.kind=='r'&&objects.get(c.ref()).streamStart>=0)all.add(c.ref());else{V a=resolve(c);need(a.kind=='a');for(V r:a.arr){need(r.kind=='r'&&objects.get(r.ref()).streamStart>=0);all.add(r.ref());}}}
        pages.add(new Page(pages.size(),w,h,resources,contents,all));
    }
    private static byte[] inflate(byte[] b){Inflater i=new Inflater();try{i.setInput(b);ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[8192];while(!i.finished()){int n=i.inflate(buf);need(n>0&&out.size()<=STREAM-n);out.write(buf,0,n);}need(i.getRemaining()==0);return out.toByteArray();}catch(DataFormatException e){throw bad();}finally{i.end();}}
    private static byte[] ascii85(byte[] b){ByteArrayOutputStream out=new ByteArrayOutputStream();long v=0;int n=0,p=0;boolean end=false;while(p<b.length){int c=b[p++]&255;if(ws((char)c))continue;if(c=='~'){need(p<b.length&&b[p++]=='>'&&n!=1);end=true;break;}if(c=='z'){need(n==0);out.write(new byte[4],0,4);}else{need(c>=33&&c<=117);v=v*85+c-33;n++;if(n==5){need(v<=0xffffffffL);for(int i=3;i>=0;i--)out.write((int)(v>>>(8*i)));n=0;v=0;}}need(out.size()<=STREAM);}need(end);while(p<b.length)need(ws((char)(b[p++]&255)));if(n>0){int old=n;while(n++<5)v=v*85+84;need(v<=0xffffffffL);for(int i=3;i>=5-old;i--)out.write((int)(v>>>(8*i)));}need(out.size()<=STREAM);return out.toByteArray();}
    private String content(Obj o){
        need(o!=null&&o.streamStart>=0&&o.streamEnd-o.streamStart<=STREAM&&o.value.dict.keySet().stream().allMatch(k->k.equals("Length")||k.equals("Filter")||k.equals("DecodeParms")));
        V par=o.value.get("DecodeParms");need(par==null||(par.kind=='w'&&par.value.equals("null")));
        byte[] b=bytes(raw.substring(o.streamStart,o.streamEnd));V f=o.value.get("Filter");
        if(f!=null){List<V> filters=f.kind=='a'?f.arr:List.of(f);need(filters.size()<=2);for(V a:filters){if(a.name("ASCII85Decode"))b=ascii85(b);else if(a.name("FlateDecode"))b=inflate(b);else throw bad();}}
        need(b.length<=STREAM);return latin(b);
    }
    private V resource(Page p,String group,String name){V g=p.resources.get(group);if(g==null)return null;V r=resolve(g);if(r.kind!='d')return null;return r.get(name);}
    private boolean standardFont(Page p,String name){
        if(name==null)return false;V r=resource(p,"Font",name);if(r==null)return false;V f=resolve(r);V base=f.get("BaseFont"),enc=f.get("Encoding");
        return hasName(f,"Type","Font")&&hasName(f,"Subtype","Type1")&&base!=null&&base.kind=='/'&&FONT_NAMES.contains(base.value)&&(enc==null||enc.name("WinAnsiEncoding")||enc.name("StandardEncoding"))&&f.get("FontDescriptor")==null&&f.get("ToUnicode")==null;
    }
    private static class Op {final String name;final List<V>a;final int start,end;Op(V w,List<V>a){name=w.value;this.a=a;start=a.isEmpty()?w.first:a.get(0).first;end=w.last;}}
    private static double[] matrix(Op op){need(op.a.size()==6);double[] m=new double[6];for(int i=0;i<6;i++)m[i]=numeric(op.a.get(i));return m;}
    private static boolean ascii(String s){return !s.isEmpty()&&s.length()<=512&&s.chars().allMatch(c->c>=32&&c<=126);}
    private static boolean inside(Page p,double x,double y,double w,double h){return x>=0&&y>=0&&w>0&&h>0&&x+w<=p.width&&y+h<=p.height;}
    private List<Target> scan(Page p,Obj o,String decoded){
        Lex l=new Lex(decoded,0,decoded.length()); List<Op> ops=new ArrayList<>();List<V>a=new ArrayList<>();
        while(true){l.skip();if(l.p==l.end)break;V v=l.read(0,false);if(v.kind=='w'&&!Set.of("true","false","null").contains(v.value)){need(OPERATORS.contains(v.value)&&ops.size()<20000);ops.add(new Op(v,a));a=new ArrayList<>();}else{need(a.size()<1024);a.add(v);}}need(a.isEmpty());
        List<Target> out=new ArrayList<>();int depth=0,bt=-1;boolean baseIdentity=true,baseClip=false;String font=null;double fontSize=0;Deque<String> fonts=new ArrayDeque<>();Deque<Double> sizes=new ArrayDeque<>();
        for(int i=0;i<ops.size();i++){Op op=ops.get(i);String n=op.name;
            if(Set.of("q","Q","BT","ET").contains(n))need(op.a.isEmpty());
            if(n.equals("cm"))matrix(op);
            if(Set.of("Tr","Ts","Tz").contains(n))throw bad();
            if(n.equals("q")){need(bt==-1);depth++;need(depth<=32);fonts.push(font==null?"":font);sizes.push(fontSize);}
            else if(n.equals("Q")){need(bt==-1&&depth>0);depth--;font=fonts.pop();if(font.isEmpty())font=null;fontSize=sizes.pop();}
            else if(n.equals("cm")&&depth==0){double[] m=matrix(op);baseIdentity=baseIdentity&&m[0]==1&&m[1]==0&&m[2]==0&&m[3]==1&&m[4]==0&&m[5]==0;}
            else if((n.equals("W")||n.equals("W*")||n.equals("gs"))&&depth==0)baseClip=true;
            else if(n.equals("Tf")){need(op.a.size()==2&&op.a.get(0).kind=='/');font=op.a.get(0).value;fontSize=numeric(op.a.get(1));}
            else if(n.equals("BT")){need(bt==-1);bt=i;}
            else if(n.equals("ET")){
                need(bt>=0);int show=-1,tm=-1;boolean simple=true;
                for(int j=bt+1;j<i;j++){String k=ops.get(j).name;if(k.equals("Tj")){if(show>=0)simple=false;show=j;}else if(k.equals("Tm")&&show<0){if(tm>=0)simple=false;tm=j;}else if(k.equals("Tf")&&show>=0 || k.equals("T*")&&show<0 || k.equals("Tr")||k.equals("Ts")||k.equals("Tz")||!Set.of("Tf","TL","Tc","Tw","T*").contains(k))simple=false;}
                if(simple&&show>=0&&tm>=0&&depth==0&&baseIdentity&&!baseClip&&ops.get(show).a.size()==1&&ops.get(show).a.get(0).kind=='s'&&standardFont(p,font)){
                    V str=ops.get(show).a.get(0);double[] m=matrix(ops.get(tm));double x=m[4],y=m[5];
                    if(ascii(str.value)&&m[0]==1&&m[1]==0&&m[2]==0&&m[3]==1&&fontSize>0&&fontSize<=144&&inside(p,x,y,1,fontSize)){
                        String id=p.index+":"+o.id+":T:"+show;
                        out.add(new Target(id,"Text · "+shortText(str.value),str.value,Kind.TEXT,p.index,x,y,0,0,true,true,false,o.id,str.first,str.last,ops.get(tm).start,ops.get(tm).end,"1 0 0 1 ",-1,0,0));
                    }
                }bt=-1;
            }else if(n.equals("Do")&&bt==-1&&depth==1&&baseIdentity&&!baseClip&&i>=2&&i+1<ops.size()&&ops.get(i-2).name.equals("q")&&ops.get(i-1).name.equals("cm")&&ops.get(i+1).name.equals("Q")&&op.a.size()==1&&op.a.get(0).kind=='/'){
                V r=resource(p,"XObject",op.a.get(0).value);if(r!=null&&r.kind=='r'){V im=resolve(r);double[] m=matrix(ops.get(i-1));if(hasName(im,"Subtype","Image")&&m[1]==0&&m[2]==0&&inside(p,m[4],m[5],m[0],m[3])){
                    int[] image=replaceableImage(p,r,op.a.get(0).value,ops);
                    out.add(new Target(p.index+":"+o.id+":I:"+i,"Image · "+op.a.get(0).value,"",Kind.IMAGE,p.index,m[4],m[5],m[0],m[3],false,true,true,o.id,-1,-1,ops.get(i-1).start,ops.get(i-1).end,"",image[0],image[1],image[2]));
                }}
            }
        }need(depth==0&&bt==-1);return out;
    }
    /** Unique image resource and invocation; never unknowingly change a shared image. */
    private int[] replaceableImage(Page p,V r,String name,List<Op> ops){
        int[] no={-1,0,0};
        try {
            V d=resolve(r);int id=r.ref();Obj o=objects.get(id);
            need(refs.getOrDefault(id,0)==1&&p.resources.get("XObject").kind=='d'&&pages.stream().filter(pg->pg.resources==p.resources).count()==1);
            need(ops.stream().filter(op->op.name.equals("Do")&&op.a.size()==1&&op.a.get(0).name(name)).count()==1);
            need(o.streamStart>=0&&hasName(d,"Type","XObject")&&hasName(d,"Subtype","Image")&&hasName(d,"ColorSpace","DeviceRGB")&&resolve(d.get("BitsPerComponent")).asInt()==8);
            need(d.dict.keySet().stream().allMatch(k->Set.of("Type","Subtype","ColorSpace","Width","Height","BitsPerComponent","Filter","Length","Interpolate").contains(k)));
            V interp=d.get("Interpolate");need(interp==null||(interp.kind=='w'&&Set.of("true","false").contains(interp.value)));
            int w=resolve(d.get("Width")).asInt(),h=resolve(d.get("Height")).asInt();need(w>0&&h>0&&w<=EpubPng.SIDE_CAP&&h<=EpubPng.SIDE_CAP&&(long)w*h<=EpubPng.PIXEL_CAP);
            return new int[]{id,w,h};
        } catch(IllegalArgumentException e){return no;}
    }
    private static String shortText(String s){return s.length()>64?s.substring(0,61)+"…":s;}
    private static String literal(String s){need(ascii(s));return "("+s.replace("\\","\\\\").replace("(","\\(").replace(")","\\)")+")";}
    private static String decimal(double val){need(Double.isFinite(val)&&Math.abs(val)<=4000&&Math.abs(val-Math.rint(val*1000)/1000)<0.0000001);return java.math.BigDecimal.valueOf(val).stripTrailingZeros().toPlainString();}
    private static class Patch{final int first,last;final String replacement;Patch(int f,int l,String r){first=f;last=l;replacement=r;}}
    /** Native shaped text route only on structurally parsed text/path-only inputs with
     * bounded decoded content; never fall through malformed/mixed images to that decoder. */
    private boolean nativeTextSafe(){
        if(pages.size()>16)return false;
        try {
            Set<Integer> contentIds=new HashSet<>();int total=0;
            for(Page p:pages){
                need(p.resources.get("XObject")==null&&p.resources.get("ExtGState")==null&&p.resources.get("Pattern")==null&&p.resources.get("Shading")==null);
                for(int id:p.allContents){contentIds.add(id);String c=content(objects.get(id));need((total+=c.length())<=8*1024*1024);
                    Lex l=new Lex(c,0,c.length());while(true){l.skip();if(l.p==l.end)break;V v=l.read(0,false);if(v.kind=='w')need((OPERATORS.contains(v.value)&&!Set.of("Do","sh","gs","SCN","scn","BDC","DP","BX","EX").contains(v.value))||Set.of("true","false","null").contains(v.value));}
                }
            }
            for(Obj o:physical)if(o.streamStart>=0)need(contentIds.contains(o.id));
            return true;
        }catch(IllegalArgumentException e){return false;}
    }
    public static Inspection inspect(byte[] source){PdfContentEditor d=new PdfContentEditor(source);return new Inspection(sha(source),new ArrayList<>(d.targets),d.pages.size(),d.nativeTextSafe());}
    /** Reparse immutable original, validate every selection, then produce and reparse a separate copy. */
    public static byte[] stage(byte[] original,String expectedHash,List<Edit> edits){
        need(original!=null&&original.length<=MAX&&edits!=null&&!edits.isEmpty()&&edits.size()<=32);original=original.clone();need(sha(original).equals(expectedHash));edits=new ArrayList<>(edits);
        PdfContentEditor d=new PdfContentEditor(original);Map<String,Target> byId=new HashMap<>();for(Target t:d.targets)byId.put(t.id,t);
        Map<Integer,List<Patch>> patches=new HashMap<>();Map<Integer,byte[]> imageData=new HashMap<>();int imageBytes=0;Set<String> seen=new HashSet<>();
        for(Edit e:edits){Target t=byId.get(e.id);need(t!=null&&seen.add(e.id));List<Patch> pp=patches.computeIfAbsent(t.stream,k->new ArrayList<>());boolean change=false;
            if(e.replacement!=null&&!e.replacement.equals(t.text)){need(t.canReplace&&ascii(e.replacement));pp.add(new Patch(t.first,t.last,literal(e.replacement)));change=true;}
            double x=e.x==null?t.x:e.x,y=e.y==null?t.y:e.y,w=e.width==null?t.width:e.width,h=e.height==null?t.height:e.height;Page pg=d.pages.get(t.page);
            if(t.kind==Kind.TEXT){need(e.width==null&&e.height==null);if(x!=t.x||y!=t.y){need(t.canMove&&inside(pg,x,y,1,1));pp.add(new Patch(t.geometryFirst,t.geometryLast,t.geometryPrefix+decimal(x)+" "+decimal(y)+" Tm"));change=true;}}
            else if(x!=t.x||y!=t.y||w!=t.width||h!=t.height){need(t.canMove&&t.canResize&&inside(pg,x,y,w,h));pp.add(new Patch(t.geometryFirst,t.geometryLast,decimal(w)+" 0 0 "+decimal(h)+" "+decimal(x)+" "+decimal(y)+" cm"));change=true;}
            if(e.imagePng!=null){
                need(t.canReplaceImage&&!imageData.containsKey(t.imageId));EpubPng png=EpubPng.decode(e.imagePng);
                need(png.width==t.pixelWidth&&png.height==t.pixelHeight);byte[] rgb=png.opaqueRgb();
                need((imageBytes+=rgb.length)<=8*1024*1024);imageData.put(t.imageId,rgb);change=true;
            }
            need(change);
        }
        Map<Integer,byte[]> changed=new HashMap<>();for(Map.Entry<Integer,List<Patch>> entry:patches.entrySet()){
            String s=d.streams.get(entry.getKey());List<Patch> pp=entry.getValue();if(pp.isEmpty())continue;pp.sort((a,b)->Integer.compare(b.first,a.first));StringBuilder out=new StringBuilder(s);int end=s.length();
            for(Patch p:pp){need(p.first>=0&&p.first<p.last&&p.last<=end);out.replace(p.first,p.last,p.replacement);end=p.first;}need(out.length()<=STREAM);changed.put(entry.getKey(),bytes(out.toString()));
        }
        byte[] output=d.write(changed,imageData);need(output.length<=MAX);PdfContentEditor result=new PdfContentEditor(output);
        need(result.objects.keySet().equals(d.objects.keySet())&&result.pages.size()==d.pages.size()&&result.trailer.equals(d.trailer)&&result.targets.size()==d.targets.size());
        for(Obj o:d.physical){Obj v=result.objects.get(o.id);if(imageData.containsKey(o.id)){need(hasName(v.value,"Filter","FlateDecode")&&Arrays.equals(imageData.get(o.id),inflate(bytes(result.raw.substring(v.streamStart,v.streamEnd)))));}else if(!changed.containsKey(o.id))need(d.raw.substring(o.start,o.end).equals(result.raw.substring(v.start,v.end)));else need(Arrays.equals(changed.get(o.id),bytes(result.streams.get(o.id))));}
        Map<String,Target> after=new HashMap<>();for(Target v:result.targets)after.put(v.id,v);
        for(Edit e:edits){Target before=byId.get(e.id),a=after.get(e.id);need(a!=null&&a.kind==before.kind&&a.text.equals(e.replacement==null?before.text:e.replacement)&&a.x==(e.x==null?before.x:e.x)&&a.y==(e.y==null?before.y:e.y)&&a.width==(e.width==null?before.width:e.width)&&a.height==(e.height==null?before.height:e.height));}
        return output;
    }
    private byte[] write(Map<Integer,byte[]> changed,Map<Integer,byte[]> imageData){
        ByteArrayOutputStream out=new ByteArrayOutputStream();append(out,bytes(raw.substring(0,physical.get(0).start)));Map<Integer,Integer> offsets=new HashMap<>();
        for(Obj o:physical){offsets.put(o.id,out.size());byte[] b=changed.get(o.id);boolean image=imageData.containsKey(o.id);if(image)b=imageData.get(o.id);if(b==null)append(out,bytes(raw.substring(o.start,o.end)));
            else{ByteArrayOutputStream compressed=new ByteArrayOutputStream();try(DeflaterOutputStream zip=new DeflaterOutputStream(compressed)){zip.write(b);}catch(IOException e){throw bad();}
                byte[] z=compressed.toByteArray();String extra="";if(image){V d=o.value;extra=" /Type /XObject /Subtype /Image /ColorSpace /DeviceRGB /BitsPerComponent 8 /Width "+resolve(d.get("Width")).asInt()+" /Height "+resolve(d.get("Height")).asInt();V i=d.get("Interpolate");if(i!=null)extra+=" /Interpolate "+i.value;}
                append(out,bytes(o.id+" 0 obj\n<< /Length "+z.length+" /Filter /FlateDecode"+extra+" >>\nstream\n"));append(out,z);append(out,bytes("\nendstream\nendobj"+raw.substring(o.logicalEnd,o.end)));}
            need(out.size()<=MAX);
        }
        int x=out.size();append(out,bytes("xref\n0 "+objectCount+"\n"));for(int i=0;i<objectCount;i++)append(out,bytes(offsets.containsKey(i)?String.format(Locale.ROOT,"%010d 00000 n \n",offsets.get(i)):freeEntries.get(i)));
        append(out,bytes("trailer\n"+trailer+"\nstartxref\n"+x+"\n%%EOF\n"));return out.toByteArray();
    }
}
