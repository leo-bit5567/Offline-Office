package qa.officeshell.labqa;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.graphics.Rect;
import android.os.*;
import android.view.*;
import android.view.accessibility.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.*;
import androidx.test.uiautomator.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.*;
import org.junit.runner.RunWith;
import static qa.officeshell.labqa.QaTrace.Reason.*;
import static qa.officeshell.labqa.QaTrace.Stage.*;

/** Separate, opt-in synthetic finger-input geometry cases on the native lane.
 * No production model introspection, physical stylus or performance claim. */
@RunWith(AndroidJUnit4.class)
public final class NotebookGeometryUiTest {
 private static final String APP=DocxSmokeTest.APP, RESOURCE=APP+":id/"+NotebookGeometryTargetPolicy.ENTRY;
 private static final String DESC="Editable handwriting canvas", SAVED="Saved on this device";
 private static final long WAIT=30000;
 @Rule public final QaTrace trace=new QaTrace(QaTrace.Group.NOTEBOOK_GEOMETRY);
 private NotebookUiTest h;private Instrumentation instr;private UiDevice device;private UiAutomation ui;
 @Before public void setup()throws Exception{
  h=new NotebookUiTest(trace);h.setup();instr=InstrumentationRegistry.getInstrumentation();device=UiDevice.getInstance(instr);ui=instr.getUiAutomation();
 }
 private static void need(boolean condition){QaTrace.require(condition,NODE_GEOMETRY);}
 private static final class Canvas {
  final Activity activity;final View view;final Rect screen;final int width,height;
  Canvas(Activity a,View v,Rect r,int w,int h){activity=a;view=v;screen=r;width=w;height=h;}
  boolean same(Canvas c){return c!=null&&activity==c.activity&&view==c.view&&screen.equals(c.screen)&&width==c.width&&height==c.height;}
  float paperW(){return Math.min(screen.width(),screen.height()*.75f);}
  float paperH(){return paperW()/.75f;}
  float left(){return screen.left+(screen.width()-paperW())/2;}
  float top(){return screen.top+(screen.height()-paperH())/2;}
  int x(float n){return Math.round(left()+paperW()*n);}
  int y(float n){return Math.round(top()+paperH()*n);}
 }
 private static boolean scan(View v,int targetId,int depth,int[] count,List<View> ids,List<View> descriptions){
  if(v==null||depth>24||++count[0]>768)return false;
  if(v.getId()==targetId)ids.add(v);
  if(DESC.contentEquals(v.getContentDescription()==null?"":v.getContentDescription()))descriptions.add(v);
  if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;int children=g.getChildCount();for(int i=0;i<children;i++)if(!scan(g.getChildAt(i),targetId,depth+1,count,ids,descriptions))return false;if(g.getChildCount()!=children)return false;}
  return true;
 }
 private Canvas nativeCanvas(){
  CountDownLatch done=new CountDownLatch(1);AtomicBoolean live=new AtomicBoolean(true);AtomicReference<Canvas> result=new AtomicReference<>();
  Handler handler=new Handler(Looper.getMainLooper());
  Runnable task=()->{try{
   if(!live.get())return;
   Collection<Activity> resumed=ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED);
   if(resumed==null||resumed.size()!=1)return;
   Activity a=resumed.iterator().next();
   if(a==null||!APP.equals(a.getPackageName())||!"org.example.officeshell.MainActivity".equals(a.getClass().getName())||a.isFinishing()||a.isDestroyed()||!a.hasWindowFocus())return;
   View decor=a.getWindow().getDecorView();if(decor==null||!decor.isShown())return;
   // Native resource identity is independent of R8's private implementation class name.
   android.content.res.Resources resources=a.getResources();
   int id=resources.getIdentifier(NotebookGeometryTargetPolicy.ENTRY,"id",APP);
   if(id==0||!NotebookGeometryTargetPolicy.resourceIdentity(id,APP,resources.getResourcePackageName(id),resources.getResourceTypeName(id),resources.getResourceEntryName(id)))return;
   List<View> ink=new ArrayList<>(),labels=new ArrayList<>();
   if(!scan(decor,id,0,new int[]{0},ink,labels)||!NotebookGeometryTargetPolicy.uniqueIdentity(id,ink.size(),labels.size(),ink.size()==1&&labels.size()==1&&ink.get(0)==labels.get(0)))return;
   View v=ink.get(0);
   android.content.res.Resources own=v.getResources();
   if(!APP.equals(v.getContext().getPackageName())||!NotebookGeometryTargetPolicy.resourceIdentity(v.getId(),APP,own.getResourcePackageName(id),own.getResourceTypeName(id),own.getResourceEntryName(id)))return;
   if(!v.isAttachedToWindow()||!v.isShown()||!v.isEnabled()||!v.hasWindowFocus()||!DESC.contentEquals(v.getContentDescription()==null?"":v.getContentDescription()))return;
   // Enough actual pixels for integer sample mapping; no hidden/clipped view.
   int w=v.getWidth(),h=v.getHeight();if(w<120||h<120||v.getDisplay()==null||v.getDisplay().getDisplayId()!=Display.DEFAULT_DISPLAY)return;
   for(View q=v;;){if(!q.getMatrix().isIdentity()||q.getAlpha()!=1f||q.getScrollX()!=0||q.getScrollY()!=0)return;if(q==decor)break;ViewParent p=q.getParent();if(!(p instanceof View))return;q=(View)p;}
   // Full visibility is proved in native local coordinates, without assuming the root
   // window origin equals screen (getGlobalVisibleRect is root-relative).
   Rect local=new Rect();boolean visible=v.getLocalVisibleRect(local);
   if(!NotebookGeometryTargetPolicy.fullLocal(visible,local.left,local.top,local.right,local.bottom,w,h,v.getScrollX(),v.getScrollY()))return;
   int[] pos=new int[2];v.getLocationOnScreen(pos);
   android.util.DisplayMetrics m=new android.util.DisplayMetrics();v.getDisplay().getRealMetrics(m);
   if(m.densityDpi!=420||!((m.widthPixels==944&&m.heightPixels==1890)||(m.widthPixels==1890&&m.heightPixels==944))||
      !NotebookGeometryTargetPolicy.fullScreen(pos[0],pos[1],w,h,m.widthPixels,m.heightPixels))return;
   Rect full=new Rect(pos[0],pos[1],pos[0]+w,pos[1]+h);
   if(live.get())result.set(new Canvas(a,v,full,m.widthPixels,m.heightPixels));
  }catch(RuntimeException refused){}finally{done.countDown();}};
  try{if(!handler.post(task)||!done.await(2,TimeUnit.SECONDS)){live.set(false);handler.removeCallbacks(task);return null;}return result.get();}
  catch(InterruptedException e){Thread.currentThread().interrupt();live.set(false);handler.removeCallbacks(task);return null;}
 }
 private Canvas observed(){
  try{
   if(!APP.equals(device.getCurrentPackageName()))return null;
   List<UiObject2> nodes=device.findObjects(By.pkg(APP).desc(DESC)),ids=device.findObjects(By.pkg(APP).res(RESOURCE));
   if(nodes.size()!=1||ids.size()!=1||!nodes.get(0).equals(ids.get(0))||!nodes.get(0).isEnabled()||!RESOURCE.equals(nodes.get(0).getResourceName()))return null;
   Rect ax=nodes.get(0).getVisibleBounds();Canvas c=nativeCanvas();
   if(c==null||!c.screen.equals(ax)||!APP.equals(device.getCurrentPackageName()))return null;
   // Source places a 3:4 aspect-ratio AndroidView centered in its Box;
   // integer aspectRatio rounding at most one pixel per dimension.
   if(Math.abs(c.screen.width()*4L-c.screen.height()*3L)>4L)return null;
   return c;
  }catch(StaleObjectException stale){return null;}
 }
 private Canvas canvas(){
  long end=SystemClock.elapsedRealtime()+WAIT;
  do{Canvas a=observed(),b=observed();if(a!=null&&a.same(b))return b;SystemClock.sleep(100);}while(SystemClock.elapsedRealtime()<end);
  QaTrace.require(false,NODE_GEOMETRY);return null;
 }
 private boolean clear(Rect area){
  AccessibilityNodeInfo root=ui.getRootInActiveWindow();
  List<AccessibilityWindowInfo> windows=null;
  try{
   if(root==null||!APP.contentEquals(root.getPackageName()==null?"":root.getPackageName())||!root.isVisibleToUser())return false;
   Rect rootBounds=new Rect();root.getBoundsInScreen(rootBounds);if(!rootBounds.contains(area))return false;
   int id=root.getWindowId();windows=ui.getWindows();int layer=Integer.MIN_VALUE,count=0;
   if(windows==null||windows.isEmpty()||windows.size()>32)return false;
   for(var w:windows)if(w.getId()==id){if(!w.isActive()||!w.isFocused())return false;layer=w.getLayer();count++;}
   if(count!=1)return false;
   for(var w:windows)if(w.getId()!=id&&w.getLayer()>=layer){Rect b=new Rect();w.getBoundsInScreen(b);if(Rect.intersects(b,area))return false;}
   return APP.equals(device.getCurrentPackageName());
  }finally{if(root!=null)root.recycle();if(windows!=null)for(var w:windows)w.recycle();}
 }
 private void withWindows(Runnable action){
  AccessibilityServiceInfo info=ui.getServiceInfo();need(info!=null);int old=info.flags;
  try{info.flags=old|AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;ui.setServiceInfo(info);need((ui.getServiceInfo().flags&AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS)!=0);action.run();}
  finally{AccessibilityServiceInfo restore=ui.getServiceInfo();need(restore!=null);restore.flags=old;ui.setServiceInfo(restore);need(ui.getServiceInfo().flags==old);}
 }
 private void inject(Canvas c,int[][] path,boolean outsideStart){
  need(path.length>=2&&path.length<=5);
  Rect all=new Rect(path[0][0],path[0][1],path[0][0]+1,path[0][1]+1);
  for(int[] p:path){need(p[0]>=0&&p[0]<c.width&&p[1]>=0&&p[1]<c.height);all.union(p[0],p[1],p[0]+1,p[1]+1);}
  need(outsideStart?!c.screen.contains(path[0][0],path[0][1]):c.screen.contains(path[0][0],path[0][1]));
  withWindows(()->{
   need(c.same(observed())&&clear(all)&&c.same(observed()));
   if(outsideStart)for(UiObject2 action:device.findObjects(By.pkg(APP).clickable(true)))need(!action.getVisibleBounds().contains(path[0][0],path[0][1]));
   long down=SystemClock.uptimeMillis();
   MotionEvent.PointerProperties props=new MotionEvent.PointerProperties();props.id=0;props.toolType=MotionEvent.TOOL_TYPE_FINGER;
   MotionEvent.PointerCoords coords=new MotionEvent.PointerCoords();coords.pressure=.5f;coords.size=.1f;
   for(int i=0;i<path.length;i++){
    coords.x=path[i][0];coords.y=path[i][1];int mask=i==0?MotionEvent.ACTION_DOWN:i==path.length-1?MotionEvent.ACTION_UP:MotionEvent.ACTION_MOVE;
    MotionEvent e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),mask,1,new MotionEvent.PointerProperties[]{props},new MotionEvent.PointerCoords[]{coords},0,0,1,1,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);
    try{QaTrace.require(ui.injectInputEvent(e,true),INPUT_FAILED);}finally{e.recycle();}
    if(i+1<path.length)SystemClock.sleep(80);
   }
  });
 }
 private void line(Canvas c,float x1,float y1,float x2,float y2){inject(c,new int[][]{{c.x(x1),c.y(y1)},{c.x(x2),c.y(y2)}},false);}
 private void control(String label,String anchor){
  // Existing reviewed toolbar scroll, then fresh unique visible exact label
  // and one nearest contained actionable ancestor. No action retry.
  h.inRow(label,anchor);
  UiObject2 selected=null;Rect bounds=null;
  for(int sample=0;sample<2;sample++){
   List<UiObject2> candidates=device.findObjects(By.pkg(APP).text(label));QaTrace.require(candidates.size()==1,CONTROL_LABEL);
   UiObject2 lab=candidates.get(0),n=lab;Rect lb=lab.getVisibleBounds();
   for(int depth=0;depth<3&&n!=null&&!n.isClickable();depth++)n=n.getParent();
   QaTrace.require(n!=null&&n.isClickable()&&n.isEnabled()&&APP.equals(n.getApplicationPackage())&&n.getVisibleBounds().contains(lb)&&lb.width()>0&&lb.height()>0&&APP.equals(device.getCurrentPackageName()),CONTROL_DISABLED);
   Rect b=n.getVisibleBounds();QaTrace.require(b.width()>0&&b.height()>0&&(bounds==null||bounds.equals(b)),CONTROL_LABEL);bounds=b;selected=n;
  }
  QaTrace.require(selected!=null&&selected.isEnabled()&&selected.isClickable()&&bounds.equals(selected.getVisibleBounds())&&APP.equals(device.getCurrentPackageName()),CONTROL_DISABLED);selected.click();
 }
 private void page(String label){
  long end=SystemClock.elapsedRealtime()+WAIT;
  do{List<UiObject2> nodes=device.findObjects(By.pkg(APP).text(label));if(nodes.size()==1&&!nodes.get(0).getVisibleBounds().isEmpty()&&APP.equals(device.getCurrentPackageName()))return;SystemClock.sleep(100);}while(SystemClock.elapsedRealtime()<end);
  QaTrace.require(false,CONTROL_LABEL);
 }
 private NotebookUiTest.Saved draw(String id,NotebookUiTest.Saved prior,float x1,float y1,float x2,float y2,int size)throws Exception{
  Canvas c=canvas();line(c,x1,y1,x2,y2);
  var saved=h.awaitSaved(id,prior.generation,b->b.pages.get(0).strokes.size()==size);
  need(NotebookGeometryIndependent.line(saved.book.pages.get(0).strokes.get(size-1),x1,y1,x2,y2));return saved;
 }
 /** No-op is proved only for observed stable saved generation, not absence of
  * all UI work; the same actual editor must still be visible. */
 private boolean sameTitleAndPage(NotebookUiTest.Saved expected,Canvas c){
  try{
   if(!APP.equals(device.getCurrentPackageName()))return false;
   List<UiObject2> fields=device.findObjects(By.pkg(APP).clazz("android.widget.EditText"));
   List<UiObject2> pages=device.findObjects(By.pkg(APP).text("Page 1 / "+expected.book.pages.size()));
   List<UiObject2> saved=device.findObjects(By.pkg(APP).text(SAVED));
   if(fields.size()!=1||pages.size()!=1||saved.size()!=1)return false;
   UiObject2 title=fields.get(0);Rect b=title.getVisibleBounds(),screen=new Rect(0,0,c.width,c.height);
   return title.isEnabled()&&expected.book.title.equals(title.getText())&&!b.isEmpty()&&screen.contains(b)&&
       !Rect.intersects(b,c.screen)&&!pages.get(0).getVisibleBounds().isEmpty()&&screen.contains(pages.get(0).getVisibleBounds())&&
       !saved.get(0).getVisibleBounds().isEmpty()&&screen.contains(saved.get(0).getVisibleBounds())&&APP.equals(device.getCurrentPackageName());
  }catch(StaleObjectException stale){return false;}
 }
 private void stable(String id,NotebookUiTest.Saved expected,Canvas expectedCanvas)throws Exception{
  long end=SystemClock.elapsedRealtime()+1800;
  do{
   need(expectedCanvas.same(observed())&&sameTitleAndPage(expected,expectedCanvas));
   var current=h.latest(id);
   need(current.generation==expected.generation&&Arrays.equals(current.bytes,expected.bytes)&&
       sameTitleAndPage(expected,expectedCanvas)&&expectedCanvas.same(observed()));
   SystemClock.sleep(150);
  }while(SystemClock.elapsedRealtime()<end);
 }
 private void evidence(String name,byte[] bytes)throws Exception{
  File dir=instr.getTargetContext().getExternalFilesDir("qa-junit-results");QaTrace.require(dir!=null&&(dir.isDirectory()||dir.mkdirs()),EVIDENCE_UNAVAILABLE);
  File file=new File(dir,name);QaTrace.require(file.createNewFile(),EVIDENCE_UNAVAILABLE);try(FileOutputStream out=new FileOutputStream(file)){out.write(bytes);out.getFD().sync();}
 }
 private int outsideRight(Canvas c){
  int x=c.screen.right+8;
  // The view itself is 3:4, not a large letterboxed view. Outside point is
  // in the surrounding app row, not a claimed internal InkView gutter.
  need(x<c.width-8);
  for(UiObject2 action:device.findObjects(By.pkg(APP).clickable(true)))need(!action.getVisibleBounds().contains(x,c.y(.90f))&&!action.getVisibleBounds().contains(x,c.y(.50f)));
  return x;
 }
 @Test public void actualContinuousWholeStrokeEraseAndExport()throws Exception{
  trace.stage(NB_CREATE);String title="QA-geometry-"+UUID.randomUUID().toString().substring(0,8),id=h.create(title);
  trace.stage(NB_GEOMETRY_DRAW);var base=h.latest(id);need(base.book.pages.size()==1&&base.book.pages.get(0).strokes.isEmpty());
  var first=draw(id,base,.30f,.25f,.30f,.75f,1);var second=draw(id,first,.70f,.25f,.70f,.75f,2);var third=draw(id,second,.15f,.15f,.85f,.15f,3);
  trace.stage(NB_GEOMETRY_EDGE);Canvas c=canvas();int gutter=outsideRight(c);
  // Down inside, then leave the paper once, then re-enter far from terminal
  // edge: existing touch capture must clip at x=1 and never resume the path.
  inject(c,new int[][]{{c.x(.70f),c.y(.90f)},{gutter,c.y(.90f)},{c.x(.60f),c.y(.50f)},{c.x(.55f),c.y(.50f)}},false);
  var clipped=h.awaitSaved(id,third.generation,b->b.pages.get(0).strokes.size()==4);
  var edge=clipped.book.pages.get(0).strokes.get(3);need(NotebookGeometryIndependent.line(edge,.70f,.90f,1f,.90f)&&Math.abs(edge.points.get(edge.points.size()-1).x-1f)<.00001f);
  trace.stage(NB_GEOMETRY_OUTSIDE);c=canvas();gutter=outsideRight(c);
  inject(c,new int[][]{{gutter,c.y(.50f)},{gutter,c.y(.50f)}},true);stable(id,clipped,c);
  trace.stage(NB_PAGES_NOTE);control("Add","Previous");var two=h.awaitSaved(id,clipped.generation,b->b.pages.size()==2);page("Page 2 / 2");control("Previous","Next");page("Page 1 / 2");
  need(NotebookGeometryIndependent.original(two.book));
  trace.stage(NB_EXPORT);var source=h.export(two,title+"-original.onb");
  trace.stage(NB_UNDO_REDO_ERASE);control("Eraser","Undo");c=canvas();
  // Sparse samples at .10/.50/.90: each is far from the crossing ink at
  // .30/.70. A continuous segment (not proximity of isolated points) is needed.
  inject(c,new int[][]{{c.x(.10f),c.y(.50f)},{c.x(.50f),c.y(.50f)},{c.x(.90f),c.y(.50f)}},false);
  var erased=h.awaitSaved(id,two.generation,b->NotebookGeometryIndependent.erased(two.book,b));
  trace.stage(NB_GEOMETRY_NOOP);c=canvas();line(c,.10f,.05f,.90f,.05f);stable(id,erased,c);
  trace.stage(NB_GEOMETRY_UNDO);control("Undo","Eraser");var undone=h.awaitSaved(id,erased.generation,b->b.pages.get(0).strokes.size()==4);need(Arrays.equals(two.bytes,undone.bytes));
  trace.stage(NB_GEOMETRY_REDO);control("Redo","Undo");var redone=h.awaitSaved(id,undone.generation,b->NotebookGeometryIndependent.erased(two.book,b));need(Arrays.equals(erased.bytes,redone.bytes));
  trace.stage(NB_REOPEN);h.library();h.openFromLibrary(title);need(Arrays.equals(redone.bytes,h.latest(id).bytes));
  trace.stage(NB_EXPORT_COPY);var out=h.export(redone,title+"-erased.onb");
  trace.stage(NB_SOURCE_UNCHANGED);need(!source.id.equals(out.id)&&Arrays.equals(source.bytes,h.output(source.id))&&Arrays.equals(redone.bytes,h.latest(id).bytes)&&NotebookGeometryIndependent.erased(NotebookIndependent.decode(source.bytes),NotebookIndependent.decode(out.bytes)));
  trace.stage(NB_GEOMETRY_EVIDENCE);evidence("notebook-geometry-original.onb",source.bytes);evidence("notebook-geometry-erased.onb",out.bytes);
  trace.stage(CLEANUP);h.library();trace.stage(COMPLETE);
 }
 @Test public void actualCommittedGeometryAcrossOrientation()throws Exception{
  // Separate case, never silently skip or make the core geometry proof green.
  // The fresh runner starts in verified natural portrait. No wm override.
  need(device.getDisplayWidth()==944&&device.getDisplayHeight()==1890&&device.isNaturalOrientation()&&device.getDisplayRotation()==Surface.ROTATION_0);
  trace.stage(NB_CREATE);String title="QA-rotate-"+UUID.randomUUID().toString().substring(0,8),id=h.create(title);
  trace.stage(NB_GEOMETRY_DRAW);var before=draw(id,h.latest(id),.20f,.40f,.78f,.40f,1);
  trace.stage(NB_PAGES_NOTE);control("Add","Previous");var two=h.awaitSaved(id,before.generation,b->b.pages.size()==2);page("Page 2 / 2");control("Previous","Next");page("Page 1 / 2");
  Canvas portrait=canvas();trace.stage(NB_EXPORT);var original=h.export(two,title+"-portrait.onb");h.library();
  trace.stage(NB_GEOMETRY_ROTATION);
  try{
   device.setOrientationLeft();
   long end=SystemClock.elapsedRealtime()+WAIT;while(SystemClock.elapsedRealtime()<end&&(device.getDisplayWidth()!=1890||device.getDisplayHeight()!=944))SystemClock.sleep(100);
   need(device.getDisplayWidth()==1890&&device.getDisplayHeight()==944);
   // Activity may recreate; normal home/library navigation and source bytes,
   // not assumed preservation of transient Compose editor selection.
   h.awaitNotebookHome();h.openFromLibrary(title);Canvas landscape=canvas();
   need(!portrait.screen.equals(landscape.screen)&&landscape.width==1890&&landscape.height==944&&Arrays.equals(two.bytes,h.latest(id).bytes));
   var changed=draw(id,two,.25f,.60f,.75f,.60f,2);need(NotebookGeometryIndependent.same(two.book.pages.get(0).strokes.get(0),changed.book.pages.get(0).strokes.get(0)));
   h.library();
  }finally{
   device.setOrientationNatural();device.unfreezeRotation();
   long end=SystemClock.elapsedRealtime()+WAIT;while(SystemClock.elapsedRealtime()<end&&(device.getDisplayWidth()!=944||device.getDisplayHeight()!=1890))SystemClock.sleep(100);
   need(device.getDisplayWidth()==944&&device.getDisplayHeight()==1890&&device.getDisplayRotation()==Surface.ROTATION_0);
  }
  trace.stage(NB_REOPEN);h.awaitNotebookHome();h.openFromLibrary(title);var after=h.latest(id);
  need(after.book.pages.get(0).strokes.size()==2&&NotebookGeometryIndependent.same(two.book.pages.get(0).strokes.get(0),after.book.pages.get(0).strokes.get(0))&&NotebookGeometryIndependent.line(after.book.pages.get(0).strokes.get(1),.25f,.60f,.75f,.60f));
  trace.stage(NB_EXPORT_COPY);var out=h.export(after,title+"-rotation.onb");need(Arrays.equals(after.bytes,out.bytes));
  trace.stage(NB_SOURCE_UNCHANGED);need(!original.id.equals(out.id)&&Arrays.equals(original.bytes,h.output(original.id)));
  trace.stage(NB_GEOMETRY_EVIDENCE);evidence("notebook-geometry-rotation-before.onb",original.bytes);evidence("notebook-geometry-rotation.onb",out.bytes);
  trace.stage(CLEANUP);h.library();trace.stage(COMPLETE);
 }
}
