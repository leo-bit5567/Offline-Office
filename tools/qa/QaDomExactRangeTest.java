package qa.officeshell.labqa;

import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.concurrent.atomic.AtomicReference;
import qa.officeshell.labqa.QaCharacterMarkerLocator.DomRefusal;
import qa.officeshell.labqa.QaCharacterMarkerLocator.ResultCode;
import qa.officeshell.labqa.QaCharacterMarkerLocator.Pixel;
import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.awt.image.BufferedImage;
import java.util.Base64;

/** Pure mapping/raster test. Optional host input is synthetic local screenshot
 * bytes via stdin, never written/logged/persisted by test. */
final class QaDomExactRangeTest {
    private static int assertions;
    private static void check(boolean b){assertions++;if(!b)throw new AssertionError("case "+assertions);}
    private static QaExactMarkerGeometry.Box b(float l,float t,float r,float bot){return new QaExactMarkerGeometry.Box(l,t,r,bot);}
    static QaExactMarkerGeometry.Hit map(QaExactMarkerGeometry.Box w,QaExactMarkerGeometry.Box leaf,QaExactMarkerGeometry.Box axClip,double iw,double ih,double vw,double vh,double scale,QaExactMarkerGeometry.Box node,QaExactMarkerGeometry.Box clip,List<QaExactMarkerGeometry.Box> glyphs){
        return QaDomExactRange.mapProof(w,leaf,axClip,iw,ih,vw,vh,scale,node,clip,glyphs,glyphs.size());
    }
    private static QaExactMarkerGeometry.Box read(Scanner s){return b(s.nextFloat(),s.nextFloat(),s.nextFloat(),s.nextFloat());}
    public static void main(String[] args)throws Exception{
        if(args.length==1&&args[0].equals("host")){
            try(Scanner s=new Scanner(System.in)){
                double iw=s.nextDouble(),ih=s.nextDouble(),vw=s.nextDouble(),vh=s.nextDouble(),density=s.nextDouble();
                QaExactMarkerGeometry.Box node=read(s),clip=read(s);
                String token=s.next();ArrayList<QaExactMarkerGeometry.Box> glyphs=new ArrayList<>();
                for(int i=0;i<token.length();i++)glyphs.add(read(s));
                BufferedImage image=ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(s.next())));
                check(image!=null);QaExactMarkerGeometry.Box viewport=b(0,0,image.getWidth(),image.getHeight());
                QaExactMarkerGeometry.Box leaf=b((float)Math.floor(node.l*density),(float)Math.floor(node.t*density),(float)Math.ceil(node.r*density),(float)Math.ceil(node.b*density));
                QaExactMarkerGeometry.Hit hit=map(viewport,leaf,viewport,iw,ih,vw,vh,density,node,clip,glyphs);
                check(hit!=null);
                QaMarkerPixelEvidence.Pixels pixels=new QaMarkerPixelEvidence.Pixels(){public int width(){return image.getWidth();}public int height(){return image.getHeight();}public int argb(int x,int y){return image.getRGB(x,y);}};
                check(QaMarkerPixelEvidence.check(pixels,hit,token)==QaMarkerPixelEvidence.Code.CORROBORATED);
                QaMarkerPixelEvidence.Pixels blank=new QaMarkerPixelEvidence.Pixels(){public int width(){return image.getWidth();}public int height(){return image.getHeight();}public int argb(int x,int y){return 0xffffffff;}};
                check(QaMarkerPixelEvidence.check(blank,hit,token)!=QaMarkerPixelEvidence.Code.CORROBORATED);
            }
        }else{
            // 100x100 CSS maps to 263x263 physical pixels at calibrated density.
            QaExactMarkerGeometry.Box w=b(5,9,268,272),leaf=b(20,25,200,90),node=b(5,6,75,31),clip=b(0,0,100,100);
            List<QaExactMarkerGeometry.Box> chars=List.of(b(10,10,14,18),b(15,10,19,18),b(20,10,24,18));
            var h=map(w,leaf,w,100,100,100,100,2.625,node,clip,chars);check(h!=null);
            check(h.x==50&&h.y==46);
            check(QaDomExactRange.scriptRefusal("\"DOM_GLYPH_CLIPPED\"")==DomRefusal.DOM_GLYPH_CLIPPED);
            check(QaDomExactRange.scriptRefusal("\"DOM_HIT\"")==DomRefusal.DOM_HIT);
            check(QaDomExactRange.scriptRefusal("\"NATIVE_GLOBAL_FRAME\"")==null);
            check(QaDomExactRange.scriptRefusal("\"DOM_HIT private\"")==null);
            check(QaDomExactRange.scriptRefusal("\"NONE\"")==null);
            check(QaDomExactRange.scriptRefusal("null")==null);
            check(QaCharacterMarkerLocator.domPixelReason(ResultCode.WINDOW_OCCLUDED,Pixel.NOT_CHECKED,DomRefusal.PIXELS_FIRST)==DomRefusal.PIXEL_WINDOW_OCCLUDED);
            check(QaCharacterMarkerLocator.domPixelReason(ResultCode.PIXEL_NOT_CORROBORATED,Pixel.NO_GLYPH_LIKE_INK,DomRefusal.PIXELS_SECOND)==DomRefusal.PIXEL_NO_GLYPH_LIKE_INK);
            check(QaCharacterMarkerLocator.domPixelReason(ResultCode.FOUND,Pixel.CORROBORATED,DomRefusal.PIXELS_FIRST)==DomRefusal.PIXELS_FIRST);
            check(QaCharacterMarkerLocator.domPixelReason(ResultCode.PIXEL_NOT_CORROBORATED,Pixel.NOT_CHECKED,DomRefusal.PIXELS_SECOND)==DomRefusal.PIXELS_SECOND);
            AtomicReference<DomRefusal> why=new AtomicReference<>(DomRefusal.NOT_CHECKED);
            check(QaDomExactRange.mapProof(w,leaf,w,101,100,100,100,2.625,node,clip,chars,3,why)==null&&why.get()==DomRefusal.DOM_VIEWPORT_MAPPING);
            check(QaDomExactRange.mapProof(w,leaf,w,100,100,100,100,2.625,node,b(120,0,140,100),chars,3,why)==null&&why.get()==DomRefusal.DOM_CLIP_MAPPING);
            check(QaDomExactRange.mapProof(w,leaf,w,100,100,100,100,2.625,node,clip,List.of(chars.get(0),chars.get(0),chars.get(2)),3,why)==null&&why.get()==DomRefusal.DOM_GLYPH_MAPPING);
            check(map(w,leaf,w,100,100,100,100,1,node,clip,chars)==null);
            check(map(w,leaf,w,100,100,100,100,Double.NaN,node,clip,chars)==null);
            check(map(w,leaf,w,101,100,100,100,2.625,node,clip,chars)==null);
            check(map(w,leaf,w,100,100,98,100,2.625,node,clip,chars)==null);
            check(map(w,leaf,w,100,100,100,100,2.625,node,b(12,0,100,100),chars)==null);
            check(map(w,leaf,b(40,0,268,272),100,100,100,100,2.625,node,clip,chars)==null);
            check(map(w,b(50,25,200,90),w,100,100,100,100,2.625,node,clip,chars)==null);
            check(map(w,leaf,w,100,100,100,100,2.625,node,clip,List.of(chars.get(0),chars.get(0),chars.get(2)))==null);
            check(map(w,leaf,w,100,100,100,100,2.625,node,clip,List.of(chars.get(0),b(15,20,19,28),chars.get(2)))==null);
            check(map(w,leaf,w,100,100,100,100,2.625,node,clip,List.of(chars.get(0),b(Float.NaN,10,19,18),chars.get(2)))==null);
            var shifted=map(w,leaf,w,100,100,100,100,2.625,node,clip,List.of(b(12,10,16,18),b(17,10,21,18),b(22,10,26,18)));
            check(shifted!=null&&QaExactMarkerGeometry.stable(h,shifted).code!=QaExactMarkerGeometry.Code.FOUND);
            check(QaExactMarkerGeometry.stable(h,h).code==QaExactMarkerGeometry.Code.FOUND);
            check(QaDomExactRange.exactGeometry(h,h));
            check(!QaDomExactRange.exactGeometry(h,shifted));
            var tiny=map(w,leaf,w,100,100,100,100,2.625,node,clip,List.of(b(10.1f,10,14.1f,18),b(15.1f,10,19.1f,18),b(20.1f,10,24.1f,18)));
            check(tiny!=null&&QaExactMarkerGeometry.stable(h,tiny).code==QaExactMarkerGeometry.Code.FOUND&&!QaDomExactRange.exactGeometry(h,tiny));
        }
        System.out.println("QA strict DOM mapping/raster assertions: "+assertions);
    }
}
