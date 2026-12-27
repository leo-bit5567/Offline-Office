package org.example.officeshell;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import static org.example.officeshell.PdfContentEditor.*;

/**
 * Read-only bounded structural validation for the mature native PDFium object editor.
 * Supports single-revision classic and PDF 1.5+ xref/object streams. This never edits
 * raw PDF tokens, never accepts a missing/repair xref, and bounds every stream before
 * handing immutable verified bytes to the native library.
 */
public final class ModernPdfPreflight {
    static final Set<String> FORBIDDEN=Set.of("Encrypt","Prev","XRefStm","ByteRange","Sig","JavaScript","JS","Launch","AA","OpenAction","EmbeddedFiles","EmbeddedFile","Filespec","RichMedia","XFA","AcroForm","Annots","StructTreeRoot","ActualText","Type3","Pattern","Shading","Outlines","Names","PageLabels","Mask","SMask","JBIG2Decode","JPXDecode","CCITTFaxDecode","LZWDecode","Crypt","Form");
    private static final int INPUT=16*1024*1024, STREAM=4*1024*1024, TOTAL=16*1024*1024, OBJECTS=4096;
    private static void need(boolean b){if(!b)throw new IllegalArgumentException("PDF outside bounded native object edit profile");}
    private static int integer(String s){need(s.matches("[0-9]{1,10}"));long n=Long.parseLong(s);need(n<=Integer.MAX_VALUE);return (int)n;}
    private static boolean ws(char c){return c==0||c==9||c==10||c==12||c==13||c==32;}
    private static String latin(byte[] b){return new String(b,StandardCharsets.ISO_8859_1);}
    private static byte[] bytes(String s){return s.getBytes(StandardCharsets.ISO_8859_1);}
    private static boolean name(V v,String k,String n){V a=v.get(k);return a!=null&&a.name(n);}
    private static int val(V v){need(v!=null);return v.asInt();}
    private static final class Slot {final int type,a,b;Slot(int t,int a,int b){this.type=t;this.a=a;this.b=b;}}
    private static final class ObjectData {
        final int id,start,end,stream;final V value;byte[] decoded;int length=-1;
        ObjectData(int id,int start,int end,int stream,V v){this.id=id;this.start=start;this.end=end;this.stream=stream;value=v;}
    }
    private final String raw;private final Map<Integer,Slot> slots=new TreeMap<>();private final Map<Integer,ObjectData> objects=new TreeMap<>();
    private int decodedTotal,tokenTotal,imagePixels;private final int pageCount;private final Set<Integer> pageStreams=new HashSet<>();
    public static int requireSafe(byte[] data){return new ModernPdfPreflight(data).pageCount;}
    private ModernPdfPreflight(byte[] data){
        need(data!=null&&data.length>=40&&data.length<=INPUT);raw=latin(data);need(raw.startsWith("%PDF-1.")||raw.startsWith("%PDF-2."));
        int sx=raw.lastIndexOf("startxref");need(sx>8&&raw.length()-sx<256&&raw.substring(sx).matches("startxref[\\x00\\t\\n\\f\\r ]+[0-9]+[\\x00\\t\\n\\f\\r ]+%%EOF[\\x00\\t\\n\\f\\r ]*"));
        Lex tail=new Lex(raw,sx,raw.length(),true);tail.keyword("startxref");int xref=integer(tail.word());need(xref>=8&&xref<sx);
        V trailer;boolean streamXref=!raw.startsWith("xref",xref);
        if(!streamXref){
            Lex x=new Lex(raw,xref,sx,true);x.keyword("xref");
            while(true){x.skip();if(x.starts("trailer")){x.keyword("trailer");break;}int first=integer(x.word()),n=integer(x.word());need(first>=0&&n>0&&first+n<=OBJECTS);
                for(int i=0;i<n;i++){int off=integer(x.word()),gen=integer(x.word());String flag=x.word();need(gen<=65535);
                    if(flag.equals("n"))need(gen==0&&first+i>0&&off>=8&&off<xref&&slots.put(first+i,new Slot(1,off,gen))==null);
                    else need(flag.equals("f")&&slots.put(first+i,new Slot(0,off,gen))==null);}
            }trailer=x.read(0,true);x.skip();need(x.p==sx);
        }else{
            ObjectData x=parseObject(xref,sx,-1);need(x.stream>=0&&name(x.value,"Type","XRef"));
            trailer=x.value;byte[] table=readStream(x,true);V w=trailer.get("W");need(w!=null&&w.kind=='a'&&w.arr.size()==3);
            int a=val(w.arr.get(0)),b=val(w.arr.get(1)),c=val(w.arr.get(2));need(a>=0&&a<=1&&b>=1&&b<=4&&c>=0&&c<=4);
            int cols=a+b+c,size=val(trailer.get("Size"));need(size>1&&size<=OBJECTS);
            V index=trailer.get("Index");List<Integer> ranges=new ArrayList<>();if(index==null){ranges.add(0);ranges.add(size);}else{need(index.kind=='a'&&index.arr.size()%2==0&&index.arr.size()<=OBJECTS);for(V v:index.arr)ranges.add(val(v));}
            int rows=0;for(int i=0;i<ranges.size();i+=2){int f=ranges.get(i),n=ranges.get(i+1);need(n>0&&f>=0&&f<=size-n);rows+=n;need(rows<=size);}
            table=unpredict(table,trailer.get("DecodeParms"),rows,cols);
            need(table.length==rows*cols);int p=0;for(int i=0;i<ranges.size();i+=2){int f=ranges.get(i),n=ranges.get(i+1);for(int j=0;j<n;j++){
                int type=a==0?1:unsigned(table,p,a);p+=a;int offs=unsigned(table,p,b);p+=b;int gen=unsigned(table,p,c);p+=c;
                need(type>=0&&type<=2&&slots.put(f+j,new Slot(type,offs,gen))==null);
                if(type==1)need(gen==0&&f+j>0&&offs>=8&&offs<sx);
            }}
            Slot known=slots.get(x.id);need(known!=null&&known.type==1&&known.a==xref);
        }
        need(trailer.kind=='d'&&trailer.get("Root")!=null&&trailer.get("Root").kind=='r');int size=val(trailer.get("Size"));need(size>1&&size<=OBJECTS&&slots.size()<=size);
        Slot zero=slots.get(0);need(zero!=null&&zero.type==0);
        for(int id:slots.keySet())need(id>=0&&id<size);
        List<Map.Entry<Integer,Slot>> physical=new ArrayList<>();for(var e:slots.entrySet())if(e.getValue().type==1)physical.add(e);
        physical.sort(Comparator.comparingInt(e->e.getValue().a));need(!physical.isEmpty());
        // Refuse unindexed object bodies or malformed cross-reference overlaps.
        Lex prefix=new Lex(raw,0,physical.get(0).getValue().a,true);prefix.skip();need(prefix.p==prefix.end);
        for(int i=0;i<physical.size();i++){
            int off=physical.get(i).getValue().a,end=i+1<physical.size()?physical.get(i+1).getValue().a:streamXref?sx:xref;need(off<end);
            ObjectData o=parseObject(off,end,physical.get(i).getKey());objects.put(o.id,o);
        }
        // Cross-reference object streams have direct lengths in this profile. Embedded
        // object offsets are exact and must agree with each type-2 cross-reference slot.
        Set<Integer> compressed=new HashSet<>();
        for(ObjectData o:new ArrayList<>(objects.values()))if(name(o.value,"Type","ObjStm")){
            byte[] d=readStream(o,true);need(o.value.get("DecodeParms")==null);int n=val(o.value.get("N")),first=val(o.value.get("First"));need(n>0&&n<=OBJECTS&&first>0&&first<d.length);
            String text=latin(d);Lex h=new Lex(text,0,first,true);int[] ids=new int[n],offsets=new int[n];
            for(int i=0;i<n;i++){ids[i]=integer(h.word());offsets[i]=integer(h.word());need(offsets[i]>=0&&first+offsets[i]<d.length&&(i==0?offsets[i]==0:offsets[i]>offsets[i-1]));}
            h.skip();need(h.p==first);
            for(int i=0;i<n;i++){int id=ids[i];Slot sl=slots.get(id);need(sl!=null&&sl.type==2&&sl.a==o.id&&sl.b==i&&compressed.add(id)&&!objects.containsKey(id));
                int start=first+offsets[i],end=i+1<n?first+offsets[i+1]:d.length;Lex l=new Lex(text,start,end,true);V v=l.read(0,true);need((tokenTotal+=l.tokens)<=300000);l.skip();need(l.p==end);objects.put(id,new ObjectData(id,-1,-1,-1,v));}
        }
        for(var e:slots.entrySet()){need(e.getValue().type!=2||compressed.contains(e.getKey()));need(e.getValue().type==0||objects.containsKey(e.getKey()));}
        for(ObjectData o:objects.values()){
            checkRefs(o.value,0);if(o.stream>=0)readStream(o,false);
        }
        checkRefs(trailer,0);
        V catalog=resolve(trailer.get("Root"));need(name(catalog,"Type","Catalog")&&catalog.get("Pages")!=null);
        int pages=walk(catalog.get("Pages"),-1,null,null,new HashSet<>(),0);need(pages>=1&&pages<=16);pageCount=pages;
        for(ObjectData o:objects.values()){
            if(o.value.kind=='d'){
                V subtype=o.value.get("Subtype");if(subtype!=null&&subtype.name("Image"))validateImage(o);
                if(o.stream>=0&&!pageStreams.contains(o.id)&&!name(o.value,"Subtype","Image")&&!name(o.value,"Type","ObjStm")&&!name(o.value,"Type","XRef")){
                    // Fonts/ToUnicode/metadata/ICC only decoded with bounded generic
                    // Flate/plain profile; no arbitrary predictors or special decoders.
                    need(o.value.get("DecodeParms")==null);need(!hasFilter(o.value,"DCTDecode"));
                }
            }
        }
        for(int id:pageStreams){ObjectData o=objects.get(id);need(o!=null&&o.decoded!=null&&o.decoded.length<=2*1024*1024&&o.value.get("DecodeParms")==null&&!hasFilter(o.value,"DCTDecode"));
            Lex l=new Lex(latin(o.decoded),0,o.decoded.length,true);int total=0;while(true){l.skip();if(l.p==l.end)break;V v=l.read(0,false);if(v.kind=='w'){need(!Set.of("BI","ID","EI","sh","SCN","scn","BDC","DP","BX","EX").contains(v.value)&&++total<=20000);}}
        }
    }
    private static int unsigned(byte[] b,int p,int n){need(n>=0&&n<=4&&p<=b.length-n);long v=0;for(int i=0;i<n;i++)v=(v<<8)|(b[p+i]&255);need(v<=Integer.MAX_VALUE);return (int)v;}
    private ObjectData parseObject(int off,int end,int expected){
        Lex l=new Lex(raw,off,end,true);int id=integer(l.word());need(id>0&&(expected<0||id==expected)&&l.word().equals("0"));l.keyword("obj");V v=l.read(0,true);need((tokenTotal+=l.tokens)<=300000);l.skip();int start=-1;
        if(l.starts("stream")){need(v.kind=='d');l.keyword("stream");need(l.p<end);if(raw.charAt(l.p)=='\r'){l.p++;if(l.p<end&&raw.charAt(l.p)=='\n')l.p++;}else{need(raw.charAt(l.p)=='\n');l.p++;}start=l.p;}
        else{l.keyword("endobj");l.skip();need(l.p==end);}
        return new ObjectData(id,off,end,start,v);
    }
    private V resolve(V v){need(v!=null);if(v.kind=='r'){ObjectData o=objects.get(v.ref());need(o!=null);return o.value;}return v;}
    private void checkRefs(V v,int depth){
        need(depth<=24);if(v.kind=='r')need(objects.containsKey(v.ref()));
        else if(v.arr!=null)for(V a:v.arr)checkRefs(a,depth+1);
        else if(v.dict!=null)for(V a:v.dict.values())checkRefs(a,depth+1);
        else if(v.kind=='w')need(Set.of("true","false","null").contains(v.value));
    }
    private static List<V> filters(V v){V f=v.get("Filter");if(f==null)return List.of();return f.kind=='a'?f.arr:List.of(f);}
    private static boolean hasFilter(V v,String name){return filters(v).stream().anyMatch(f->f.name(name));}
    private byte[] readStream(ObjectData o,boolean directLength){
        if(o.decoded!=null)return o.decoded;need(o.stream>=0);V len=o.value.get("Length");if(directLength)need(len!=null&&len.kind=='n');int n=val(resolve(len));need(n>=0&&n<=STREAM&&o.stream<=o.end-n);
        Lex l=new Lex(raw,o.stream+n,o.end,true);l.keyword("endstream");l.keyword("endobj");l.skip();need(l.p==o.end);
        byte[] b=bytes(raw.substring(o.stream,o.stream+n));List<V> f=filters(o.value);need(f.size()<=2);
        for(int i=0;i<f.size();i++){V a=f.get(i);if(a.name("FlateDecode"))b=inflate(b);else if(a.name("ASCII85Decode"))b=ascii85(b);else if(a.name("DCTDecode"))need(f.size()==1&&name(o.value,"Subtype","Image"));else throw new IllegalArgumentException("Unsupported PDF stream filter");}
        need((decodedTotal+=b.length)<=TOTAL);o.length=n;o.decoded=b;return b;
    }
    private static byte[] inflate(byte[] b){
        Inflater i=new Inflater();try{i.setInput(b);ByteArrayOutputStream o=new ByteArrayOutputStream();byte[] buf=new byte[8192];while(!i.finished()){int n=i.inflate(buf);need(n>0||i.finished());need(o.size()<=STREAM-n);o.write(buf,0,n);}need(i.getRemaining()==0);return o.toByteArray();}catch(DataFormatException e){throw new IllegalArgumentException("Malformed compressed PDF stream",e);}finally{i.end();}
    }
    private static byte[] ascii85(byte[] b){
        ByteArrayOutputStream out=new ByteArrayOutputStream();long v=0;int n=0,p=0;boolean end=false;while(p<b.length){int c=b[p++]&255;if(ws((char)c))continue;if(c=='~'){need(p<b.length&&b[p++]=='>'&&n!=1);end=true;break;}if(c=='z'){need(n==0);for(int i=0;i<4;i++)out.write(0);}else{need(c>=33&&c<=117);v=v*85+c-33;if(++n==5){need(v<=0xffffffffL);for(int i=3;i>=0;i--)out.write((int)(v>>>(8*i)));n=0;v=0;}}need(out.size()<=STREAM);}need(end);while(p<b.length)need(ws((char)(b[p++]&255)));if(n>0){int old=n;while(n++<5)v=v*85+84;need(v<=0xffffffffL);for(int i=3;i>=5-old;i--)out.write((int)(v>>>(8*i)));}need(out.size()<=STREAM);return out.toByteArray();
    }
    private static byte[] unpredict(byte[] b,V params,int rows,int cols){
        if(params==null||params.kind=='w'&&params.value.equals("null")){need(b.length==rows*cols);return b;}
        need(params.kind=='d');V pred=params.get("Predictor");int predictor=pred==null?1:val(pred);
        if(predictor==1){need(b.length==rows*cols);return b;}
        need(predictor>=10&&predictor<=15&&params.get("Columns")!=null&&val(params.get("Columns"))==cols&&(params.get("Colors")==null||val(params.get("Colors"))==1)&&(params.get("BitsPerComponent")==null||val(params.get("BitsPerComponent"))==8));
        need(params.dict.keySet().stream().allMatch(k->Set.of("Predictor","Columns","Colors","BitsPerComponent").contains(k)));
        need(b.length==rows*(cols+1));byte[] out=new byte[rows*cols];for(int y=0;y<rows;y++){int f=b[y*(cols+1)]&255;need(f<=4&&(predictor==15||f==predictor-10));for(int x=0;x<cols;x++){int a=x==0?0:out[y*cols+x-1]&255,u=y==0?0:out[(y-1)*cols+x]&255,c=x==0||y==0?0:out[(y-1)*cols+x-1]&255;int p=a+u-c,pa=Math.abs(p-a),pb=Math.abs(p-u),pc=Math.abs(p-c);int prior=f==0?0:f==1?a:f==2?u:f==3?(a+u)/2:pa<=pb&&pa<=pc?a:pb<=pc?u:c;out[y*cols+x]=(byte)((b[y*(cols+1)+x+1]&255)+prior);}}
        return out;
    }
    private int walk(V ref,int parent,V media,V resources,Set<Integer> seen,int depth){
        need(ref!=null&&ref.kind=='r'&&depth<=12&&seen.add(ref.ref()));V d=resolve(ref);V p=d.get("Parent");need(parent<0?p==null:p!=null&&p.kind=='r'&&p.ref()==parent);
        need(d.get("CropBox")==null&&d.get("UserUnit")==null&&(d.get("Rotate")==null||val(resolve(d.get("Rotate")))==0));
        if(d.get("MediaBox")!=null)media=resolve(d.get("MediaBox"));if(d.get("Resources")!=null)resources=resolve(d.get("Resources"));
        if(name(d,"Type","Pages")){V kids=resolve(d.get("Kids"));need(kids.kind=='a'&&kids.arr.size()<=16&&!kids.arr.isEmpty());int n=0;for(V k:kids.arr){n+=walk(k,ref.ref(),media,resources,seen,depth+1);need(n<=16);}need(val(resolve(d.get("Count")))==n);return n;}
        need(name(d,"Type","Page")&&media!=null&&media.kind=='a'&&media.arr.size()==4&&resources!=null&&resources.kind=='d');
        double[] m=new double[4];for(int i=0;i<4;i++){V v=media.arr.get(i);need(v.kind=='n');m[i]=Double.parseDouble(v.value);need(Double.isFinite(m[i]));}
        need(m[0]==0&&m[1]==0&&m[2]>0&&m[3]>0&&m[2]<=1600&&m[3]<=1600&&d.get("CropBox")==null&&d.get("UserUnit")==null&&(d.get("Rotate")==null||val(resolve(d.get("Rotate")))==0));
        V x=resources.get("XObject");if(x!=null){V r=resolve(x);need(r.kind=='d');for(V v:r.dict.values())need(v.kind=='r'&&name(resolve(v),"Subtype","Image"));}
        V gs=resources.get("ExtGState");if(gs!=null){V g=resolve(gs);need(g.kind=='d');for(V v:g.dict.values()){V a=resolve(v);need(a.kind=='d'&&a.dict.keySet().stream().allMatch(k->Set.of("Type","ca","CA","BM","AIS").contains(k)));for(String k:List.of("ca","CA")){V q=a.get(k);if(q!=null)need(q.kind=='n'&&Double.parseDouble(q.value)==1.0);}need(a.get("BM")==null||a.get("BM").name("Normal"));need(a.get("AIS")==null||a.get("AIS").value.equals("false"));}}
        V c=d.get("Contents");if(c!=null){if(c.kind=='r'&&objects.get(c.ref()).stream>=0)pageStreams.add(c.ref());else{V a=resolve(c);need(a.kind=='a'&&a.arr.size()<=16);for(V v:a.arr){need(v.kind=='r'&&objects.get(v.ref()).stream>=0);pageStreams.add(v.ref());}}}
        return 1;
    }
    private void validateImage(ObjectData o){
        V d=o.value;need(o.stream>=0&&name(d,"Type","XObject")&&d.get("Decode")==null&&d.get("ImageMask")==null);
        int w=val(resolve(d.get("Width"))),h=val(resolve(d.get("Height"))),bits=val(resolve(d.get("BitsPerComponent")));
        need(w>0&&h>0&&w<=1600&&h<=1600&&(long)w*h<=1500000&&bits==8&&(imagePixels+=w*h)<=4000000);
        V cs=resolve(d.get("ColorSpace"));int channels;
        if(cs.name("DeviceRGB"))channels=3;else if(cs.name("DeviceGray"))channels=1;
        else {need(cs.kind=='a'&&cs.arr.size()==2&&cs.arr.get(0).name("ICCBased")&&cs.arr.get(1).kind=='r');
            ObjectData profile=objects.get(cs.arr.get(1).ref());need(profile!=null&&profile.stream>=0&&profile.decoded!=null);
            channels=val(resolve(profile.value.get("N")));need(channels==1||channels==3);V alt=profile.value.get("Alternate");need(alt==null||alt.name(channels==3?"DeviceRGB":"DeviceGray"));validateIcc(profile.decoded,channels);}
        byte[] data=o.decoded;
        V parameters=d.get("DecodeParms");boolean plain=parameters==null||(parameters.kind=='d'&&parameters.dict.isEmpty())||(parameters.kind=='w'&&parameters.value.equals("null"));
        if(hasFilter(d,"DCTDecode")){need(plain);jpeg(data,w,h,channels);}
        else {
            V params=d.get("DecodeParms");if(plain)need(data.length==w*h*channels);
            else {need(params.kind=='d'&&params.get("Columns")!=null&&val(params.get("Columns"))==w&&(params.get("Colors")==null?channels==1:val(params.get("Colors"))==channels)&&(params.get("BitsPerComponent")==null||val(params.get("BitsPerComponent"))==8));int pred=params.get("Predictor")==null?1:val(params.get("Predictor"));if(pred==1||pred==2)need(data.length==w*h*channels);else{need(pred>=10&&pred<=15&&data.length==h*(w*channels+1));for(int y=0;y<h;y++)need((data[y*(w*channels+1)]&255)<=4);}}
        }
    }
    private static void validateIcc(byte[] p,int channels){
        need(p.length>=132&&p.length<=65536&&unsigned(p,0,4)==p.length&&latin(Arrays.copyOfRange(p,36,40)).equals("acsp"));
        need(latin(Arrays.copyOfRange(p,16,20)).equals(channels==3?"RGB ":"GRAY"));int n=unsigned(p,128,4);need(n>=1&&n<=64&&132+n*12<=p.length);
        for(int i=0;i<n;i++){int at=132+12*i,off=unsigned(p,at+4,4),len=unsigned(p,at+8,4);need(off>=132+12*n&&len>=8&&off<=p.length-len);
            String type=latin(Arrays.copyOfRange(p,off,off+4));need(Set.of("XYZ ","curv","para","mluc","desc","text","sf32","sig ","chrm","view","meas","cicp").contains(type));}
    }
    /** Reject JPEG dimensions/components differing from bounded PDF dictionary (including
     * progressive or multiple frame formats not in this narrow decode profile). */
    private static void jpeg(byte[] b,int w,int h,int channels){
        need(b.length>=16&&(b[0]&255)==255&&(b[1]&255)==216&&(b[b.length-2]&255)==255&&(b[b.length-1]&255)==217);
        int p=2;boolean frame=false;while(p<b.length-2){need((b[p++]&255)==255);while(p<b.length&&(b[p]&255)==255)p++;need(p<b.length);int m=b[p++]&255;need(m!=0&&m!=216&&m!=217&&!(m>=208&&m<=215));need(p+2<=b.length);int n=((b[p]&255)<<8)|(b[p+1]&255);need(n>=2&&p<=b.length-n);
            if(m==192){need(!frame&&n>=8&&(b[p+2]&255)==8&&(((b[p+3]&255)<<8)|(b[p+4]&255))==h&&(((b[p+5]&255)<<8)|(b[p+6]&255))==w&&(b[p+7]&255)==channels);frame=true;}
            else if(m==218){need(frame);p+=n;while(p<b.length){int v=b[p++]&255;if(v!=255)continue;while(p<b.length&&(b[p]&255)==255)p++;need(p<b.length);int marker=b[p++]&255;if(marker==0||marker>=208&&marker<=215)continue;need(marker==217&&p==b.length);return;}throw new IllegalArgumentException("Incomplete JPEG entropy stream");}
            else need(!(m>=192&&m<=207&&m!=196&&m!=204));
            p+=n;
        }throw new IllegalArgumentException("Malformed JPEG");
    }
}
