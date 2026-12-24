package qa.officeshell.labqa;

import static qa.officeshell.labqa.QaColorMarkerGeometry.*;

/** Host-only deterministic synthetic pixel controls; not Android execution. */
public final class QaColorMarkerGeometryTest {
    private static int checked;static void need(boolean b,String label){if(!b)throw new AssertionError(label);checked++;}
    private static final int C=0xffd000a0;
    static final class Frame implements Pixels {
        final int w,h;final int[] px;Frame(int w,int h){this.w=w;this.h=h;this.px=new int[w*h];java.util.Arrays.fill(px,0xffffffff);}
        public int width(){return w;}public int height(){return h;}public void row(int y,int x,int count,int[] row){System.arraycopy(px,y*w+x,row,0,count);}
        void paint(int x,int y,int c){px[y*w+x]=c;}
        void fill(int l,int t,int r,int b,int c){for(int y=t;y<b;y++)for(int x=l;x<r;x++)paint(x,y,c);}
    }
    static final float D=2.625f;static QaExactMarkerGeometry.Box view(Frame f){return new QaExactMarkerGeometry.Box(0,0,f.w,f.h);}
    static void glyphRow(Frame f,int l,int t,int width,int h,int comps){
        for(int i=0;i<comps;i++){int x=l+Math.round((float)i*(width-1)/(comps-1)),y=t+i%(h-2);for(int dy=0;dy<3;dy++)f.paint(x,y+dy,C);}
    }
    static Frame initial(){Frame f=new Frame(945,1260);glyphRow(f,212,473,218,9,46);return f;}
    static Frame after(){Frame f=new Frame(945,1260);glyphRow(f,212,473,361,11,69);return f;}
    static Region scan(Frame f){return QaColorMarkerGeometry.scan(f,view(f),D);}
    public static void main(String[] args){
        Region a=scan(initial()),b=scan(after()),c=scan(after());
        need(original(a),"unique initial row");need(expanded(a,b),"expanded row");need(reopened(a,b,c),"same verified reopen geometry");need(stable(b,c),"stable two captures");need(a.tapX()>a.l&&a.tapX()<a.r&&a.tapY()>a.t&&a.tapY()<a.b,"touch inside actual glyph row");
        need(!expanded(a,a),"unchanged after edit rejected");need(!reopened(a,b,a),"reopen lost token-region expansion");need(scan(new Frame(945,1260)).code==Code.NO_COLOR,"blank");
        Frame decoy=initial();decoy.fill(220,230,270,240,C);need(scan(decoy).code==Code.MULTIPLE_ROWS,"extra color decoy");
        Frame dup=initial();glyphRow(dup,212,300,218,9,46);need(scan(dup).code==Code.MULTIPLE_ROWS,"duplicate row");
        Frame edge=new Frame(945,1260);glyphRow(edge,1,473,218,9,46);need(scan(edge).code==Code.EDGE,"edge-clipped row");
        Frame solid=new Frame(945,1260);solid.fill(212,473,430,482,C);need(scan(solid).code==Code.SHAPE,"solid overlay rectangle");
        Frame stripe=new Frame(945,1260);stripe.fill(212,473,430,482,0xffd000a0);need(scan(stripe).code==Code.SHAPE,"non-glyph solid color");
        Frame narrow=new Frame(945,1260);glyphRow(narrow,212,473,80,9,16);need(scan(narrow).code==Code.SHAPE,"partial horizontal crop shape");
        Frame broad=new Frame(945,1260);glyphRow(broad,212,473,490,9,62);need(scan(broad).code==Code.SHAPE,"too broad decoy");
        Frame shifted=new Frame(945,1260);glyphRow(shifted,215,473,218,9,46);need(!stable(a,scan(shifted)),"stale motion");
        need(QaColorMarkerGeometry.scan(initial(),new QaExactMarkerGeometry.Box(0,0,945,478),D).code==Code.EDGE,"crop through bottom of marker");
        need(QaColorMarkerGeometry.scan(initial(),new QaExactMarkerGeometry.Box(0,0,945,450),D).code==Code.NO_COLOR,"completely offscreen");
        need(QaColorMarkerGeometry.scan(initial(),view(initial()),1f).code==Code.BAD_VIEWPORT,"unsupported density");
        // A single identical copied glyph region is optically indistinguishable; not a claimed negative.
        need(original(scan(initial())),"identical region necessarily passes geometry only, independent fixture/paragraph proof mandatory");
        System.out.println("Pure synthetic color geometry: "+checked+" assertions PASS (including explicit indistinguishable-decoy limitation).");
    }
}
