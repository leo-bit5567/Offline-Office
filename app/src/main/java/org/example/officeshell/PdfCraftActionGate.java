package org.example.officeshell;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import static org.example.officeshell.PdfContentEditor.*;

/**
 * Read-only PDFCraft action/container gate, not an editor or the native
 * PDFium mutation profile. Shares the bounded PDF lexer. Finds dictionary
 * action names in classic/xref-stream and object-stream PDFs, including
 * PDFCraft's actual incremental saves. Ordinary page content, font, image,
 * annotations, form and masks are NOT decoded or subjected to the old
 * native edit restrictions. Platform reader validates actual rendered pages.
 */
public final class PdfCraftActionGate {
    private static final int INPUT=16*1024*1024, STREAM=4*1024*1024, STRUCTURE_TOTAL=16*1024*1024,
            OBJECTS=16384, REVISIONS=32, TOKENS=400000;
    private static final Set<String> ACTIVE=Set.of("JavaScript","JS","AA","Launch","SubmitForm","ImportData",
            "RichMedia","EmbeddedFile","EmbeddedFiles","FileAttachment","Filespec","Rendition","Sound","Movie",
            "XFA","GoToR","GoToE","ByteRange","Sig","DocMDP","Encrypt","Crypt");
    public enum Reason { ACTIVE_OR_PROTECTED, UNVERIFIED_CONTAINER }
    public static final class Refused extends IllegalArgumentException {
        public final Reason reason;
        Refused(Reason reason){super(reason==Reason.ACTIVE_OR_PROTECTED?
                "This PDF has active or protected content; PDFCraft editing is disabled. Original unchanged.":
                "This PDF container could not be independently verified for editing. Original unchanged.");this.reason=reason;}
    }
    private static void need(boolean v){if(!v)throw new Refused(Reason.UNVERIFIED_CONTAINER);}
    private static boolean deny(String name){if(ACTIVE.contains(name))throw new Refused(Reason.ACTIVE_OR_PROTECTED);return false;}
    private static int integer(String s){need(s.matches("[0-9]{1,10}"));long n=Long.parseLong(s);need(n<=Integer.MAX_VALUE);return (int)n;}
    private static boolean ws(char c){return c==0||c==9||c==10||c==12||c==13||c==32;}
    private static String latin(byte[] b){return new String(b,StandardCharsets.ISO_8859_1);}
    private static byte[] bytes(String s){return s.getBytes(StandardCharsets.ISO_8859_1);}
    private static boolean name(V v,String k,String n){V a=v.get(k);return a!=null&&a.name(n);}
    private static int val(V v){need(v!=null);return v.asInt();}
    private static Lex lex(String s,int start,int end){return new Lex(s,start,end,PdfCraftActionGate::deny,true);}
    private static final class Slot {
        final int type,a,b;Slot(int t,int a,int b){type=t;this.a=a;this.b=b;}
    }
    private static final class Physical {
        final int id,generation,start,stream,endHeader;final V value;
        int bound,revision;List<Embedded> embedded;
        Physical(int id,int gen,int start,int stream,int endHeader,V value){this.id=id;generation=gen;this.start=start;this.stream=stream;this.endHeader=endHeader;this.value=value;}
    }
    private static final class Embedded {
        final int id;final V value;Embedded(int id,V value){this.id=id;this.value=value;}
    }
    private static final class Revision {
        final int xref,end;final V trailer;final Map<Integer,Slot> slots;final Physical xrefObject;
        Map<Integer,Slot> effective;
        Revision(int xref,int end,V trailer,Map<Integer,Slot> slots,Physical xo){this.xref=xref;this.end=end;this.trailer=trailer;this.slots=slots;xrefObject=xo;}
    }
    private final String raw;
    private final Map<Integer,Physical> physical=new TreeMap<>();
    private int tokens,structureBytes;
    public static void requireInactive(byte[] data){
        try{new PdfCraftActionGate(data);}
        catch(Refused e){throw e;}
        catch(RuntimeException e){throw new Refused(Reason.UNVERIFIED_CONTAINER);}
    }
    private PdfCraftActionGate(byte[] data){
        need(data!=null&&data.length>=40&&data.length<=INPUT);
        raw=latin(data);need(raw.startsWith("%PDF-1.")||raw.startsWith("%PDF-2."));
        int last=raw.lastIndexOf("startxref");need(last>8&&raw.length()-last<512);
        Lex tail=lex(raw,last,raw.length());tail.keyword("startxref");int x=integer(tail.word());need(x>=8&&x<last);
        ArrayList<Revision> revisions=new ArrayList<>();
        for(int current=x;current>=0;){
            need(revisions.size()<REVISIONS);
            Revision rev=revision(current);revisions.add(rev);
            V prev=rev.trailer.get("Prev");
            if(prev==null)break;
            int earlier=val(prev);need(earlier>=8&&earlier<current);current=earlier;
        }
        need(!revisions.isEmpty()&&revisions.get(0).end==raw.length());
        Collections.reverse(revisions);
        // Every physical object that any revision references must be lexed, even
        // objects replaced by a later incremental revision. No disguised old action.
        Map<Integer,int[]> offsets=new TreeMap<>();
        Map<Integer,Slot> effective=new TreeMap<>();int revisionSlots=0;
        for(Revision r:revisions){
            for(var e:r.slots.entrySet()){
                Slot s=e.getValue();effective.put(e.getKey(),s);
                if(s.type==1){int[] old=offsets.putIfAbsent(s.a,new int[]{e.getKey(),s.b});need(old==null||old[0]==e.getKey()&&old[1]==s.b);}
            }
            need(effective.size()<=OBJECTS&&(revisionSlots+=effective.size())<=100000);
            r.effective=new TreeMap<>(effective);
        }
        need(offsets.size()<=OBJECTS);
        int previousEnd=0;
        for(int i=0;i<revisions.size();i++){
            Revision rev=revisions.get(i);need(rev.xref>=previousEnd&&rev.end>rev.xref);
            List<Integer> body=new ArrayList<>();
            for(int off:offsets.keySet())if(off>=previousEnd&&off<rev.xref)body.add(off);
            int first=body.isEmpty()?rev.xref:body.get(0);
            Lex gap=lex(raw,previousEnd,first);gap.skip();need(gap.p==first);
            for(int j=0;j<body.size();j++){
                int off=body.get(j),bound=j+1<body.size()?body.get(j+1):rev.xref;
                int[] id=offsets.get(off);
                Physical p=parse(off,bound,id[0],id[1]);p.bound=bound;p.revision=i;
                need(physical.put(off,p)==null);
                if(p.stream<0)checkEnd(p.endHeader,bound);
            }
            if(rev.xrefObject!=null){Physical p=rev.xrefObject;p.revision=i;need(physical.put(rev.xref,p)==null);}
            previousEnd=rev.end;
        }
        need(physical.size()==offsets.size());
        for(var e:offsets.entrySet()){Physical p=physical.get(e.getKey());need(p!=null&&p.id==e.getValue()[0]&&p.generation==e.getValue()[1]);}
        // Decode structural object streams only (no image, font or page stream).
        for(Physical p:physical.values())if(name(p.value,"Type","ObjStm"))decodeObjects(p);
        for(Physical p:physical.values()){
            if(p.stream>=0&&p.embedded==null&&!name(p.value,"Type","XRef")){
                int n=streamLength(p,revisions.get(p.revision).effective);
                finishStream(p,n,p.bound,true);
            }
            inspectValue(p.value,0);
        }
        for(Revision r:revisions){
            for(var e:r.effective.entrySet()){
                Slot s=e.getValue();
                if(s.type==2)resolveSlot(e.getKey(),s,r.effective);
                if(s.type==1){
                    Physical p=physical.get(s.a);need(p!=null);
                    if(p.stream>=0&&p.embedded==null&&!name(p.value,"Type","XRef"))
                        finishStream(p,streamLength(p,r.effective),p.bound,true);
                }
            }
        }
        V root=null;
        for(int i=revisions.size()-1;i>=0&&root==null;i--)root=revisions.get(i).trailer.get("Root");
        need(root!=null&&root.kind=='r');
        V catalog=resolve(root,effective);need(catalog.kind=='d'&&name(catalog,"Type","Catalog"));
    }
    private Revision revision(int offset){
        need(offset>=8&&offset<raw.length());Map<Integer,Slot> slots=new TreeMap<>();V trailer;int at;Physical xo=null;
        if(raw.startsWith("xref",offset)){
            Lex l=lex(raw,offset,raw.length());l.keyword("xref");
            while(true){l.skip();if(l.starts("trailer")){l.keyword("trailer");break;}
                int first=integer(l.word()),count=integer(l.word());need(count>0&&first>=0&&first<=OBJECTS-count);
                for(int i=0;i<count;i++){int a=integer(l.word()),b=integer(l.word());String f=l.word();need(b<=65535&&(f.equals("n")||f.equals("f")));
                    int kind=f.equals("n")?1:0;need(kind==0||first+i>0&&a>=8&&a<offset);need(slots.put(first+i,new Slot(kind,a,b))==null);}
            }
            trailer=l.read(0,true);at=l.p;
        }else{
            xo=parse(offset,raw.length(),-1,-1);need(xo.stream>=0&&name(xo.value,"Type","XRef"));
            trailer=xo.value;int n=val(trailer.get("Length"));at=finishStream(xo,n,raw.length(),false);xo.bound=at;
            byte[] table=decodeStructure(xo,n);
            V w=trailer.get("W");need(w!=null&&w.kind=='a'&&w.arr.size()==3);
            int a=val(w.arr.get(0)),b=val(w.arr.get(1)),c=val(w.arr.get(2));need(a>=0&&a<=4&&b>=1&&b<=4&&c>=0&&c<=4);
            int cols=a+b+c,size=val(trailer.get("Size"));need(size>1&&size<=OBJECTS);
            V index=trailer.get("Index");List<Integer> ranges=new ArrayList<>();
            if(index==null){ranges.add(0);ranges.add(size);}else{need(index.kind=='a'&&index.arr.size()%2==0&&index.arr.size()<=OBJECTS);for(V q:index.arr)ranges.add(val(q));}
            int rows=0;for(int i=0;i<ranges.size();i+=2){int f=ranges.get(i),nrow=ranges.get(i+1);need(nrow>0&&f>=0&&f<=size-nrow);rows+=nrow;need(rows<=size);}
            table=unpredict(table,trailer.get("DecodeParms"),rows,cols);need(table.length==rows*cols);
            int p=0;
            for(int i=0;i<ranges.size();i+=2){int f=ranges.get(i),nr=ranges.get(i+1);for(int j=0;j<nr;j++){
                int type=a==0?1:unsigned(table,p,a);p+=a;int field=unsigned(table,p,b);p+=b;int generation=unsigned(table,p,c);p+=c;
                need(type>=0&&type<=2&&slots.put(f+j,new Slot(type,field,generation))==null);
                if(type==1)need(f+j>0&&field>=8&&field<=offset&&generation<=65535);
            }}
            Slot own=slots.get(xo.id);need(own!=null&&own.type==1&&own.a==offset&&own.b==xo.generation);
        }
        need(trailer.kind=='d'&&trailer.get("XRefStm")==null); // hybrid layouts not independently covered
        int size=val(trailer.get("Size"));need(size>1&&size<=OBJECTS&&!slots.isEmpty());
        for(int id:slots.keySet())need(id>=0&&id<size);
        inspectValue(trailer,0);
        Lex end=lex(raw,at,raw.length());end.keyword("startxref");need(integer(end.word())==offset);
        int pos=end.p;while(pos<raw.length()&&ws(raw.charAt(pos)))pos++;
        need(raw.startsWith("%%EOF",pos));pos+=5;while(pos<raw.length()&&ws(raw.charAt(pos)))pos++;
        return new Revision(offset,pos,trailer,slots,xo);
    }
    private Physical parse(int offset,int bound,int idExpected,int genExpected){
        Lex l=lex(raw,offset,bound);int id=integer(l.word()),gen=integer(l.word());
        need(id>0&&id<OBJECTS&&gen<=65535&&(idExpected<0||id==idExpected&&gen==genExpected));l.keyword("obj");
        V v=l.read(0,true);need((tokens+=l.tokens)<=TOKENS);inspectValue(v,0);l.skip();
        int stream=-1;
        if(l.starts("stream")){need(v.kind=='d');l.keyword("stream");need(l.p<bound);if(raw.charAt(l.p)=='\r'){l.p++;if(l.p<bound&&raw.charAt(l.p)=='\n')l.p++;}else{need(raw.charAt(l.p)=='\n');l.p++;}stream=l.p;}
        else l.keyword("endobj");
        return new Physical(id,gen,offset,stream,l.p,v);
    }
    private void inspectValue(V v,int depth){
        need(depth<=24);
        if(v.kind=='w')need(Set.of("true","false","null").contains(v.value));
        if(v.dict!=null){
            // A direct destination array is only an initial local page/view, not
            // executable action. Any automatic action dictionary is refused.
            V open=v.get("OpenAction");if(open!=null&&(open.kind!='a'||open.arr.size()<2||!(open.arr.get(0).kind=='r'||open.arr.get(0).kind=='n')||open.arr.get(1).kind!='/'||!Set.of("XYZ","Fit","FitH","FitV","FitR","FitB","FitBH","FitBV").contains(open.arr.get(1).value)))
                throw new Refused(Reason.ACTIVE_OR_PROTECTED);
            for(V child:v.dict.values())inspectValue(child,depth+1);
        }else if(v.arr!=null)for(V child:v.arr)inspectValue(child,depth+1);
    }
    private void checkEnd(int start,int bound){Lex l=lex(raw,start,bound);l.skip();need(l.p==bound);}
    private int finishStream(Physical p,int len,int bound,boolean exact){
        need(p.stream>=0&&len>=0&&len<=INPUT&&p.stream<=bound-len);
        int at=p.stream+len,delimiter=0;
        while(at<bound&&ws(raw.charAt(at))){need(++delimiter<=8);at++;}
        need(raw.startsWith("endstream",at));
        Lex l=lex(raw,at,bound);l.keyword("endstream");l.keyword("endobj");int end=l.p;
        if(exact)checkEnd(end,bound);return end;
    }
    private int streamLength(Physical p,Map<Integer,Slot> map){return val(resolve(p.value.get("Length"),map));}
    private V resolve(V v,Map<Integer,Slot> map){
        need(v!=null);if(v.kind!='r')return v;
        Slot slot=map.get(v.ref());need(slot!=null&&slot.type!=0&&(slot.type==2?v.generation==0:slot.b==v.generation));
        return resolveSlot(v.ref(),slot,map);
    }
    private V resolveSlot(int id,Slot s,Map<Integer,Slot> map){
        if(s.type==1){Physical p=physical.get(s.a);need(p!=null&&p.id==id&&p.generation==s.b);return p.value;}
        need(s.type==2);Slot container=map.get(s.a);need(container!=null&&container.type==1);
        Physical p=physical.get(container.a);need(p!=null&&p.embedded!=null&&s.b>=0&&s.b<p.embedded.size());
        Embedded e=p.embedded.get(s.b);need(e.id==id);return e.value;
    }
    private void decodeObjects(Physical p){
        int len=val(p.value.get("Length"));finishStream(p,len,p.bound,true);
        byte[] d=decodeStructure(p,len);need(p.value.get("DecodeParms")==null);
        int n=val(p.value.get("N")),first=val(p.value.get("First"));need(n>0&&n<=OBJECTS&&first>0&&first<d.length);
        String text=latin(d);Lex h=lex(text,0,first);int[] ids=new int[n],offsets=new int[n];Set<Integer> seen=new HashSet<>();
        for(int i=0;i<n;i++){ids[i]=integer(h.word());offsets[i]=integer(h.word());need(ids[i]>0&&ids[i]<OBJECTS&&seen.add(ids[i])&&offsets[i]>=0&&offsets[i]<d.length-first&&(i==0?offsets[i]==0:offsets[i]>offsets[i-1]));}
        h.skip();need(h.p==first);p.embedded=new ArrayList<>();
        for(int i=0;i<n;i++){int from=first+offsets[i],to=i+1<n?first+offsets[i+1]:d.length;
            Lex l=lex(text,from,to);V v=l.read(0,true);need((tokens+=l.tokens)<=TOKENS);l.skip();need(l.p==to);inspectValue(v,0);p.embedded.add(new Embedded(ids[i],v));}
    }
    private byte[] decodeStructure(Physical p,int len){
        need(len>=0&&len<=STREAM&&p.stream>=0&&p.stream<=raw.length()-len);
        byte[] b=bytes(raw.substring(p.stream,p.stream+len));V f=p.value.get("Filter");
        List<V> filters=f==null?List.of():f.kind=='a'?f.arr:List.of(f);need(filters.size()<=2);
        for(V v:filters){if(v.name("FlateDecode"))b=inflate(b);else if(v.name("ASCII85Decode"))b=ascii85(b);else throw new Refused(Reason.UNVERIFIED_CONTAINER);}
        need((structureBytes+=b.length)<=STRUCTURE_TOTAL);return b;
    }
    private static byte[] inflate(byte[] b){
        Inflater i=new Inflater();try{i.setInput(b);ByteArrayOutputStream o=new ByteArrayOutputStream();byte[] buf=new byte[8192];
            while(!i.finished()){int n=i.inflate(buf);need(n>0||i.finished());need(o.size()<=STREAM-n);o.write(buf,0,n);}
            need(i.getRemaining()==0);return o.toByteArray();
        }catch(DataFormatException e){throw new Refused(Reason.UNVERIFIED_CONTAINER);}finally{i.end();}
    }
    private static byte[] ascii85(byte[] b){
        ByteArrayOutputStream out=new ByteArrayOutputStream();long v=0;int n=0,p=0;boolean end=false;
        while(p<b.length){int c=b[p++]&255;if(ws((char)c))continue;if(c=='~'){need(p<b.length&&b[p++]=='>'&&n!=1);end=true;break;}
            if(c=='z'){need(n==0);for(int i=0;i<4;i++)out.write(0);}else{need(c>=33&&c<=117);v=v*85+c-33;if(++n==5){need(v<=0xffffffffL);for(int i=3;i>=0;i--)out.write((int)(v>>>(8*i)));n=0;v=0;}}need(out.size()<=STREAM);}
        need(end);while(p<b.length)need(ws((char)(b[p++]&255)));if(n>0){int old=n;while(n++<5)v=v*85+84;need(v<=0xffffffffL);for(int i=3;i>=5-old;i--)out.write((int)(v>>>(8*i)));}
        need(out.size()<=STREAM);return out.toByteArray();
    }
    private static int unsigned(byte[] b,int p,int n){need(n>=0&&n<=4&&p<=b.length-n);long v=0;for(int i=0;i<n;i++)v=(v<<8)|(b[p+i]&255);need(v<=Integer.MAX_VALUE);return (int)v;}
    private static byte[] unpredict(byte[] b,V params,int rows,int cols){
        if(params==null||params.kind=='w'&&params.value.equals("null")){need(b.length==rows*cols);return b;}
        need(params.kind=='d');V pred=params.get("Predictor");int predictor=pred==null?1:val(pred);
        if(predictor==1){need(b.length==rows*cols);return b;}
        need(predictor>=10&&predictor<=15&&params.get("Columns")!=null&&val(params.get("Columns"))==cols&&(params.get("Colors")==null||val(params.get("Colors"))==1)&&(params.get("BitsPerComponent")==null||val(params.get("BitsPerComponent"))==8));
        need(params.dict.keySet().stream().allMatch(k->Set.of("Predictor","Columns","Colors","BitsPerComponent").contains(k)));
        need(b.length==rows*(cols+1));byte[] out=new byte[rows*cols];
        for(int y=0;y<rows;y++){int f=b[y*(cols+1)]&255;need(f<=4&&(predictor==15||f==predictor-10));
            for(int x=0;x<cols;x++){int a=x==0?0:out[y*cols+x-1]&255,u=y==0?0:out[(y-1)*cols+x]&255,c=x==0||y==0?0:out[(y-1)*cols+x-1]&255;int p=a+u-c,pa=Math.abs(p-a),pb=Math.abs(p-u),pc=Math.abs(p-c);
                int prior=f==0?0:f==1?a:f==2?u:f==3?(a+u)/2:pa<=pb&&pa<=pc?a:pb<=pc?u:c;out[y*cols+x]=(byte)((b[y*(cols+1)+x+1]&255)+prior);
            }
        }return out;
    }
}
