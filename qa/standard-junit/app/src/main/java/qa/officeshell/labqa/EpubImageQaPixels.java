package qa.officeshell.labqa;
import android.graphics.Bitmap;import android.graphics.Rect;
/** Actual in-memory screenshot and reference adapter. No screenshot is retained. */
final class EpubImageQaPixels {
 static boolean full(Rect b){return b!=null&&EpubImagePixelPolicy.full(b.width(),b.height());}
 static boolean matches(Bitmap shot,Rect b,Bitmap reference){return shot!=null&&b!=null&&reference!=null&&EpubImagePixelPolicy.matches(shot.getWidth(),shot.getHeight(),b.left,b.top,b.right,b.bottom,shot::getPixel,reference.getWidth(),reference.getHeight(),reference::getPixel);}
}
