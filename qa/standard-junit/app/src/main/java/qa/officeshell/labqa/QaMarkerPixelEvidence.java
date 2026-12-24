package qa.officeshell.labqa;

/** Bounded in-memory contrast corroboration of already matched exact AX character boxes.
 * Does not recognize glyph identity (AX text is the identity). Fixed synthetic page only. */
final class QaMarkerPixelEvidence {
    enum Code { CORROBORATED, INVALID_RANGE, OUTSIDE_SCREEN, PIXEL_LIMIT, LOW_RESOLUTION, BLANK_OR_OCCLUDED, NO_GLYPH_LIKE_INK, ERROR }
    interface Pixels { int width();int height();int argb(int x,int y); }
    private static int lum(int p){int r=(p>>>16)&255,g=(p>>>8)&255,b=p&255;return (54*r+183*g+19*b+128)>>8;}
    static Code check(Pixels p,QaExactMarkerGeometry.Hit hit,String literal){
        if(p==null||hit==null||hit.code!=QaExactMarkerGeometry.Code.FOUND||literal==null||hit.characters==null||literal.length()!=hit.characters.size())return Code.INVALID_RANGE;
        int w=p.width(),h=p.height();if(w<=0||h<=0||w>4096||h>4096||(long)w*h>12_000_000L)return Code.PIXEL_LIMIT;
        QaExactMarkerGeometry.Box screen=new QaExactMarkerGeometry.Box(0,0,w,h);
        if(!screen.contains(hit.viewport,0)||!screen.contains(hit.range,1))return Code.OUTSIDE_SCREEN;
        int total=0;
        try{
            for(int i=0;i<literal.length();i++){
                QaExactMarkerGeometry.Box box=hit.characters.get(i);
                int l=Math.round(box.l),t=Math.round(box.t),r=Math.round(box.r),b=Math.round(box.b),gw=r-l,gh=b-t;
                if(l<1||t<1||r>=w||b>=h||gw<=0||gh<=0)return Code.OUTSIDE_SCREEN;
                if(gw<3||gh<8||gw*gh<24)return Code.LOW_RESOLUTION;
                if(gw>96||gh>96||gw*gh>4096||(total+=gw*gh)>32768)return Code.PIXEL_LIMIT;
                int dark=0,light=0,min=255,max=0,rows=0,cols=0;
                boolean[] rowInk=new boolean[gh],colInk=new boolean[gw];
                for(int y=t;y<b;y++)for(int x=l;x<r;x++){
                    int color=p.argb(x,y);if((color>>>24)!=255)return Code.BLANK_OR_OCCLUDED;
                    int v=lum(color);min=Math.min(min,v);max=Math.max(max,v);
                    if(v<=170){dark++;rowInk[y-t]=true;colInk[x-l]=true;}if(v>=200)light++;
                }
                int n=gw*gh;
                // Known synthetic dark/magenta glyphs on white document paper. Fail closed on forced dark/inversion,
                // solid/blank/low-contrast/overlaid region. Thresholds checked against real host glyph ranges.
                if(dark<Math.max(2,n/100)||dark*100>45*n||light*2<n||max<220||max-min<90)return Code.BLANK_OR_OCCLUDED;
                for(boolean set:rowInk)if(set)rows++;for(boolean set:colInk)if(set)cols++;
                if(cols<2)return Code.NO_GLYPH_LIKE_INK;
                if(literal.charAt(i)=='-'){
                    if(rows<1||rows*2>gh)return Code.NO_GLYPH_LIKE_INK;
                }else if(rows<Math.max(3,gh/4))return Code.NO_GLYPH_LIKE_INK;
            }
        }catch(RuntimeException e){return Code.ERROR;}
        return Code.CORROBORATED;
    }
}
