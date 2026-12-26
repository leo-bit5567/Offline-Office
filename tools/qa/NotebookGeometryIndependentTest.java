package qa.officeshell.labqa;
import java.util.*;
public final class NotebookGeometryIndependentTest {
 static NotebookIndependent.Point p(float x,float y){return new NotebookIndependent.Point(x,y,.5f);}
 static NotebookIndependent.Stroke s(float x,float y,float u,float v){return new NotebookIndependent.Stroke(1,.006f,List.of(p(x,y),p(u,v)));}
 static NotebookIndependent.Book b(List<NotebookIndependent.Stroke> s){return new NotebookIndependent.Book("QA-geometry-control",List.of(new NotebookIndependent.Page("",s),new NotebookIndependent.Page("",List.of())));}
 static void need(boolean q){if(!q)throw new AssertionError("Geometry host control failed");}
 public static void main(String[] args){
  var a=s(.3f,.25f,.3f,.75f);var b=s(.7f,.25f,.7f,.75f);var c=s(.15f,.15f,.85f,.15f);var d=s(.7f,.9f,1f,.9f);
  var initial=b(List.of(a,b,c,d));need(NotebookGeometryIndependent.original(initial));
  need(NotebookGeometryIndependent.erased(initial,b(List.of(c,d))));
  need(!NotebookGeometryIndependent.erased(initial,b(List.of(d,c))));
  need(!NotebookGeometryIndependent.erased(initial,b(List.of(b,c,d))));
  need(!NotebookGeometryIndependent.original(b(List.of(a,b,c,s(.7f,.9f,.98f,.9f)))));
  need(!NotebookGeometryIndependent.erased(initial,b(List.of(c,new NotebookIndependent.Stroke(d.color,d.width,List.of(p(.7f,.9f),new NotebookIndependent.Point(1,.9f,.6f)))))));
  need(!NotebookGeometryIndependent.line(s(.3f,.25f,.35f,.75f),.3f,.25f,.3f,.75f));
  // Exact endpoints and bounding box alone do not prove a simple line.
  var backtrack=new NotebookIndependent.Stroke(1,.006f,List.of(p(.3f,.25f),p(.3f,.70f),p(.3f,.45f),p(.3f,.75f)));
  need(!NotebookGeometryIndependent.line(backtrack,.3f,.25f,.3f,.75f));
  var cumulative=new NotebookIndependent.Stroke(1,.006f,List.of(p(.3f,.25f),p(.3f,.70f),p(.3f,.695f),p(.3f,.69f),p(.3f,.685f),p(.3f,.75f)));
  need(!NotebookGeometryIndependent.line(cumulative,.3f,.25f,.3f,.75f));
  var rounded=new NotebookIndependent.Stroke(1,.006f,List.of(p(.3f,.25f),p(.3f,.70f),p(.3f,.695f),p(.3f,.75f)));
  need(NotebookGeometryIndependent.line(rounded,.3f,.25f,.3f,.75f));
  System.out.println("Independent notebook geometry Java controls PASS");
 }
}
