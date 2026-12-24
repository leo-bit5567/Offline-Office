package qa.officeshell.labqa;

import java.util.ArrayList;
import java.util.List;
import static qa.officeshell.labqa.QaExactMarkerGeometry.*;

/** Synthetic raster controls; no Android runtime or screenshot capture. */
public final class QaMarkerPixelEvidenceTest {
    private static int checked;
    static void need(boolean b,String label){if(!b)throw new AssertionError(label);checked++;}
    static final class Frame implements QaMarkerPixelEvidence.Pixels {
        final int w,h;final int[] px;
        Frame(int w,int h,int fill){this.w=w;this.h=h;this.px=new int[w*h];java.util.Arrays.fill(px,fill);}
        public int width(){return w;}public int height(){return h;}public int argb(int x,int y){return px[y*w+x];}
        void paint(int l,int t,int r,int b,int color){for(int y=t;y<b;y++)for(int x=l;x<r;x++)px[y*w+x]=color;}
    }
    static Hit ranges(int count){Box v=new Box(0,0,500,700),n=new Box(20,50,450,600);List<Box> boxes=new ArrayList<>();for(int i=0;i<count;i++)boxes.add(new Box(80+i*9,100,89+i*9,116));return range(v,n,boxes,count);}
    static Frame strokes(String token,Hit hit){Frame f=new Frame(500,700,0xffffffff);for(int i=0;i<token.length();i++){Box b=hit.characters.get(i);int l=(int)b.l,t=(int)b.t;if(token.charAt(i)=='-')f.paint(l+2,t+8,l+7,t+9,0xff111111);else{f.paint(l+2,t+3,l+4,t+13,0xff111111);f.paint(l+2,t+3,l+7,t+5,0xff111111);}}return f;}
    public static void main(String[] args){
        String marker="EDIT-ME-001",token="QAJUNITINSERT2026";Hit m=ranges(marker.length()),inserted=ranges(token.length());
        need(m.code==Code.FOUND&&inserted.code==Code.FOUND,"valid exact geometry");
        need(QaMarkerPixelEvidence.check(strokes(marker,m),m,marker)==QaMarkerPixelEvidence.Code.CORROBORATED,"letter/hyphen contrast");
        need(QaMarkerPixelEvidence.check(strokes(token,inserted),inserted,token)==QaMarkerPixelEvidence.Code.CORROBORATED,"inserted and reopened token contrast");
        need(QaMarkerPixelEvidence.check(new Frame(500,700,0xffffffff),m,marker)==QaMarkerPixelEvidence.Code.BLANK_OR_OCCLUDED,"blank white");
        need(QaMarkerPixelEvidence.check(new Frame(500,700,0xff000000),m,marker)==QaMarkerPixelEvidence.Code.BLANK_OR_OCCLUDED,"blank black");
        Frame gray=strokes(marker,m);gray.paint(70,90,200,130,0xff888888);need(QaMarkerPixelEvidence.check(gray,m,marker)==QaMarkerPixelEvidence.Code.BLANK_OR_OCCLUDED,"opaque whole-range overlay");
        Frame one=strokes(marker,m);one.paint(107,100,116,116,0xffffffff);need(QaMarkerPixelEvidence.check(one,m,marker)==QaMarkerPixelEvidence.Code.BLANK_OR_OCCLUDED,"one obscured glyph");
        Frame block=strokes(marker,m);block.paint(80,100,89,116,0xff000000);need(QaMarkerPixelEvidence.check(block,m,marker)==QaMarkerPixelEvidence.Code.BLANK_OR_OCCLUDED,"solid block masquerading as glyph");
        Frame line=new Frame(500,700,0xffffffff);line.paint(80,108,179,109,0xff111111);need(QaMarkerPixelEvidence.check(line,m,marker)==QaMarkerPixelEvidence.Code.NO_GLYPH_LIKE_INK,"thin overlay line across range");
        Frame checker=new Frame(500,700,0xffffffff);for(int y=100;y<116;y++)for(int x=80;x<179;x++)if((x+y)%2==0)checker.paint(x,y,x+1,y+1,0xff000000);need(QaMarkerPixelEvidence.check(checker,m,marker)==QaMarkerPixelEvidence.Code.BLANK_OR_OCCLUDED,"checkerboard overlay");
        need(QaMarkerPixelEvidence.check(new Frame(90,115,0xffffffff),m,marker)==QaMarkerPixelEvidence.Code.OUTSIDE_SCREEN,"edge-cropped screenshot");
        need(QaMarkerPixelEvidence.check(strokes(marker,m),Hit.fail(Code.AGGREGATE_FALLBACK),marker)==QaMarkerPixelEvidence.Code.INVALID_RANGE,"whole-box fallback cannot pass pixel proof");
        need(QaMarkerPixelEvidence.check(strokes(marker,m),m,token)==QaMarkerPixelEvidence.Code.INVALID_RANGE,"wrong token geometry count");
        List<Box> small=new ArrayList<>();for(int i=0;i<marker.length();i++)small.add(new Box(80+i*3,100,83+i*3,106));Hit low=range(new Box(0,0,500,700),new Box(20,50,450,600),small,marker.length());
        need(QaMarkerPixelEvidence.check(strokes(marker,m),low,marker)==QaMarkerPixelEvidence.Code.LOW_RESOLUTION,"tiny unverified pixels");
        System.out.println("Pure in-memory marker pixel evidence: "+checked+" assertions PASS; no device screenshot or OCR identity claim.");
    }
}
