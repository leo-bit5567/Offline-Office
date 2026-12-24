package qa.officeshell.labqa;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/** Synthetic-only D000A0 glyph-row locator. NOT text recognition, and never a general document matcher. */
final class QaColorMarkerGeometry {
    enum Code { FOUND, NO_COLOR, BAD_VIEWPORT, PIXEL_LIMIT, EDGE, MULTIPLE_ROWS, SHAPE, NOT_EXPANDED, REOPEN_MISMATCH, STALE, ERROR }
    interface Pixels { int width();int height();void row(int y,int x,int count,int[] into); }
    static final class Region {
        final Code code;final int l,t,r,b,count,components,large,columns;final float density;final QaExactMarkerGeometry.Box viewport;
        Region(Code code,int l,int t,int r,int b,int count,int components,int large,int columns,float density,QaExactMarkerGeometry.Box viewport){this.code=code;this.l=l;this.t=t;this.r=r;this.b=b;this.count=count;this.components=components;this.large=large;this.columns=columns;this.density=density;this.viewport=viewport;}
        static Region fail(Code c){return new Region(c,0,0,0,0,0,0,0,0,0,null);}
        int width(){return r-l;}int height(){return b-t;}
        int tapX(){return Math.round(l+.70f*width());}int tapY(){return Math.round(t+.50f*height());}
        QaExactMarkerGeometry.Box box(){return new QaExactMarkerGeometry.Box(l,t,r,b);}
    }
    private static boolean core(int color){return (color>>>24)==255&&Math.abs(((color>>>16)&255)-208)<=22&&((color>>>8)&255)<=22&&Math.abs((color&255)-160)<=22;}
    static Region scan(Pixels p,QaExactMarkerGeometry.Box view,float density){
        if(p==null||view==null||!view.valid()||!Float.isFinite(density)||density<1.5f||density>4.5f)return Region.fail(Code.BAD_VIEWPORT);
        int sw=p.width(),sh=p.height(),left=(int)Math.ceil(view.l),top=(int)Math.ceil(view.t),right=(int)Math.floor(view.r),bottom=(int)Math.floor(view.b);
        int w=right-left,h=bottom-top;
        if(sw<=0||sh<=0||sw>4096||sh>4096||(long)sw*sh>12_000_000L||left<0||top<0||right>sw||bottom>sh||w<40||h<40||(long)w*h>6_000_000)return Region.fail(Code.BAD_VIEWPORT);
        int[] row=new int[w];boolean[] xUsed=new boolean[w],yUsed=new boolean[h];Set<Integer> hit=new HashSet<>();int l=right,t=bottom,r=left,b=top;
        try{
            for(int y=top;y<bottom;y++){
                p.row(y,left,w,row);
                for(int i=0;i<w;i++)if(core(row[i])){
                    if(hit.size()>=8192)return Region.fail(Code.PIXEL_LIMIT);
                    int x=left+i;hit.add(y*sw+x);xUsed[i]=true;yUsed[y-top]=true;l=Math.min(l,x);r=Math.max(r,x+1);t=Math.min(t,y);b=Math.max(b,y+1);
                }
            }
        }catch(RuntimeException e){return Region.fail(Code.ERROR);}
        int count=hit.size();if(count==0)return Region.fail(Code.NO_COLOR);
        // Every color-key pixel across the entire visible WebView contributes: no choosing the largest blob.
        int marginX=(int)Math.ceil(3*density),marginY=(int)Math.ceil(4*density);
        if(l-left<marginX||right-r<marginX||t-top<marginY||bottom-b<marginY)return Region.fail(Code.EDGE);
        int rows=0,columns=0;boolean prev=false;for(boolean set:yUsed){if(set&&!prev)rows++;prev=set;}
        if(rows!=1)return Region.fail(Code.MULTIPLE_ROWS);prev=false;for(boolean set:xUsed){if(set&&!prev)columns++;prev=set;}
        int bw=r-l,bh=b-t;float cssW=bw/density,cssH=bh/density,normalized=count/(density*density),fill=(float)count/(bw*bh);
        if(cssW<70||cssW>180||cssH<3||cssH>7.5f||normalized<14||normalized>65||fill<.02f||fill>.18f||columns<12)return Region.fail(Code.SHAPE);
        // Eight-neighbor connected-component topology rejects solid blocks/continuous stripes.
        int components=0,large=0;ArrayDeque<Integer> queue=new ArrayDeque<>();
        while(!hit.isEmpty()){
            int k=hit.iterator().next();hit.remove(k);queue.add(k);int n=0;
            while(!queue.isEmpty()){
                int p0=queue.removeFirst(),x=p0%sw,y=p0/sw;n++;
                for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++){
                    if(dx==0&&dy==0)continue;int xx=x+dx,yy=y+dy;if(xx<left||xx>=right||yy<top||yy>=bottom)continue;
                    int key=yy*sw+xx;if(hit.remove(key))queue.add(key);
                }
            }
            components++;if(n>2)large++;
        }
        if(components<12||large<6)return Region.fail(Code.SHAPE);
        return new Region(Code.FOUND,l,t,r,b,count,components,large,columns,density,view);
    }
    static boolean good(Region r){return r!=null&&r.code==Code.FOUND;}
    static boolean original(Region r){if(!good(r))return false;float w=r.width()/r.density,h=r.height()/r.density,c=r.count/(r.density*r.density);return w>=70&&w<=105&&h>=3&&h<=5.5f&&c>=14&&c<=40&&r.width()/r.viewport.width()>=.17f&&r.width()/r.viewport.width()<=.32f;}
    private static boolean sameWidthScale(Region a,Region b){return good(a)&&good(b)&&Math.abs(a.density-b.density)<.001f&&Math.abs(a.viewport.width()-b.viewport.width())<=2;}
    static boolean expanded(Region first,Region after){
        if(!original(first)||!sameWidthScale(first,after))return false;
        float wr=(float)after.width()/first.width(),hr=(float)after.height()/first.height(),cr=(float)after.count/first.count;
        return after.width()/after.density>=112&&wr>=1.40f&&wr<=1.90f&&hr>=.8f&&hr<=1.5f&&cr>=1.20f&&cr<=1.90f&&after.columns>first.columns;
    }
    static boolean reopened(Region first,Region edited,Region reopen){
        if(!expanded(first,edited)||!expanded(first,reopen)||!sameWidthScale(edited,reopen))return false;
        float wr=(float)reopen.width()/edited.width(),hr=(float)reopen.height()/edited.height(),cr=(float)reopen.count/edited.count;
        return wr>=.90f&&wr<=1.10f&&hr>=.80f&&hr<=1.25f&&cr>=.80f&&cr<=1.20f&&Math.abs(reopen.columns-edited.columns)<=Math.max(3,edited.columns/5);
    }
    static boolean stable(Region a,Region b){
        return sameWidthScale(a,b)&&a.viewport.exact(b.viewport)&&Math.abs(a.l-b.l)<=2&&Math.abs(a.t-b.t)<=2&&Math.abs(a.r-b.r)<=2&&Math.abs(a.b-b.b)<=2&&Math.abs(a.count-b.count)<=Math.max(3,a.count*.08f)&&Math.abs(a.columns-b.columns)<=2;
    }
}
