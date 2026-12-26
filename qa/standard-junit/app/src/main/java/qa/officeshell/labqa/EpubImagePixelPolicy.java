package qa.officeshell.labqa;
import java.util.function.IntBinaryOperator;
/** Pure score over bounded geometry and caller-provided pixel reads. */
final class EpubImagePixelPolicy {
 static int diff(int a,int b){return Math.max(Math.abs((a>>16&255)-(b>>16&255)),Math.max(Math.abs((a>>8&255)-(b>>8&255)),Math.abs((a&255)-(b&255))));}
 static int saturation(int c){int r=c>>16&255,g=c>>8&255,b=c&255;return Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b));}
 static boolean full(int w,int h){return w>=180&&h>=108&&Math.abs(w*480L-h*800L)<=800L*4;}
 static boolean matches(int sw,int sh,int left,int top,int right,int bottom,IntBinaryOperator shot,int rw,int rh,IntBinaryOperator reference){int width=right-left,height=bottom-top;if(shot==null||reference==null||rw!=800||rh!=480||!full(width,height)||left<0||top<0||right>sw||bottom>sh)return false;int eligible=0,matching=0;for(int y=20;y<460;y+=20)for(int x=20;x<780;x+=20){int expected=reference.applyAsInt(x,y);if(saturation(expected)<70)continue;boolean uniform=true;for(int dy=-4;dy<=4;dy+=4)for(int dx=-4;dx<=4;dx+=4)if(diff(expected,reference.applyAsInt(x+dx,y+dy))>7)uniform=false;if(!uniform)continue;int sx=left+(int)Math.round(x*width/800.0),sy=top+(int)Math.round(y*height/480.0);if(sx<=left||sy<=top||sx>=right-1||sy>=bottom-1)return false;eligible++;int hits=0;for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++)if(diff(expected,shot.applyAsInt(sx+dx,sy+dy))<=26)hits++;if(hits>=7)matching++;}return eligible>=80&&matching*100L>=eligible*90L;}
}
