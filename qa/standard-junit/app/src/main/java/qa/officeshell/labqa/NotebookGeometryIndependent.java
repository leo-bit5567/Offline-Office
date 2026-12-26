package qa.officeshell.labqa;
import java.io.IOException;
import java.util.*;

/** Independent proof over decoded ONB1 from actual committed/exported bytes.
 * No production model, canvas transform, or test-supplied replacement bytes. */
final class NotebookGeometryIndependent {
 static final float TOL=.01f; // At >=120px, 1px/120 plus Float rounding; no visual tolerance.
 static boolean near(float a,float b){return Math.abs(a-b)<=TOL;}
 static boolean same(NotebookIndependent.Stroke a,NotebookIndependent.Stroke b){
  if(a.color!=b.color||Float.floatToIntBits(a.width)!=Float.floatToIntBits(b.width)||a.points.size()!=b.points.size())return false;
  for(int i=0;i<a.points.size();i++){var x=a.points.get(i);var y=b.points.get(i);if(Float.floatToIntBits(x.x)!=Float.floatToIntBits(y.x)||Float.floatToIntBits(x.y)!=Float.floatToIntBits(y.y)||Float.floatToIntBits(x.pressure)!=Float.floatToIntBits(y.pressure))return false;}return true;
 }
 static boolean line(NotebookIndependent.Stroke s,float x1,float y1,float x2,float y2){
  if(s.points.size()<2||!near(s.points.get(0).x,x1)||!near(s.points.get(0).y,y1)||!near(s.points.get(s.points.size()-1).x,x2)||!near(s.points.get(s.points.size()-1).y,y2))return false;
  double dx=(double)x2-x1,dy=(double)y2-y1,length=Math.hypot(dx,dy),furthest=Double.NEGATIVE_INFINITY;
  if(length==0)return false;
  for(var p:s.points){
   if(p.x<Math.min(x1,x2)-TOL||p.x>Math.max(x1,x2)+TOL||p.y<Math.min(y1,y2)-TOL||p.y>Math.max(y1,y2)+TOL)return false;
   double progress=(((double)p.x-x1)*dx+((double)p.y-y1)*dy)/length;
   // Compare against the furthest prior sample, not just the last one:
   // small incremental reversals must not accumulate into a false line.
   if(progress<furthest-TOL)return false;
   furthest=Math.max(furthest,progress);
  }
  return true;
 }
 static boolean original(NotebookIndependent.Book b){
  if(b.pages.size()!=2||!b.pages.get(0).note.isEmpty()||!b.pages.get(1).note.isEmpty()||!b.pages.get(1).strokes.isEmpty())return false;
  var s=b.pages.get(0).strokes;
  return s.size()==4&&line(s.get(0),.30f,.25f,.30f,.75f)&&line(s.get(1),.70f,.25f,.70f,.75f)&&line(s.get(2),.15f,.15f,.85f,.15f)&&line(s.get(3),.70f,.90f,1f,.90f)&&Math.abs(s.get(3).points.get(s.get(3).points.size()-1).x-1f)<.00001f;
 }
 static boolean erased(NotebookIndependent.Book a,NotebookIndependent.Book b){
  if(!original(a)||!a.title.equals(b.title)||b.pages.size()!=2||!b.pages.get(0).note.isEmpty()||!b.pages.get(1).note.isEmpty()||!b.pages.get(1).strokes.isEmpty())return false;
  var as=a.pages.get(0).strokes;var bs=b.pages.get(0).strokes;
  return bs.size()==2&&same(as.get(2),bs.get(0))&&same(as.get(3),bs.get(1));
 }
}
