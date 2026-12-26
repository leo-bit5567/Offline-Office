package qa.officeshell.labqa;

import android.app.*;import android.content.*;import android.content.pm.PackageManager;import android.graphics.*;import android.net.Uri;import android.os.*;import androidx.test.ext.junit.runners.AndroidJUnit4;import androidx.test.platform.app.InstrumentationRegistry;import androidx.test.runner.lifecycle.*;import androidx.test.uiautomator.*;
import java.io.*;import java.util.*;import java.util.concurrent.*;import java.util.concurrent.atomic.AtomicReference;import java.util.function.Supplier;import java.util.zip.*;
import org.junit.*;import org.junit.runner.RunWith;
import static qa.officeshell.labqa.EpubImageQaProvider.*;
import static qa.officeshell.labqa.EpubImageQaTrace.Stage.*;

/** Actual Android UI only, with a separate mandatory independent host verifier. No fake Activity results. */
@RunWith(AndroidJUnit4.class) public final class EpubImageUiTest {
 @Rule public final EpubImageQaTrace trace=new EpubImageQaTrace();private Instrumentation instr;private Context app;private UiDevice device;private byte[] original,png,wrong;private Bitmap originalImage,replacement;private String document;
 private static final String ALT="Synthetic chart",ACTION=EpubImageActionPolicy.DESCRIPTION,OUTPUT="qa-epub-image-roundtrip.epub",REFUSAL_OUTPUT="qa-epub-image-refused.epub",APPLIED_MESSAGE="Edit applied in private session. Save copy to keep it.",REFUSED_MESSAGE="Image replacement rejected; choose a valid PNG of the same dimensions and color type. Original unchanged.",SAVED_MESSAGE="Saved copy verified byte-for-byte. The original source was not modified.";
 private static final Set<String> PICKERS=Set.of("com.android.documentsui","com.google.android.documentsui");
 private static void require(boolean b){if(!b)throw new AssertionError("EPUB_IMAGE_GATE");}
 @Before public void setup()throws Exception{instr=InstrumentationRegistry.getInstrumentation();app=instr.getTargetContext();device=UiDevice.getInstance(instr);}
 @After public void dispose(){if(originalImage!=null)originalImage.recycle();if(replacement!=null)replacement.recycle();}
 private void identity()throws Exception{trace.stage(IDENTITY);DocxSmokeTest d=new DocxSmokeTest();QaTrace inactive=new QaTrace(QaTrace.Group.DOCX);d.setup(inactive);d.identity(inactive);original=asset(BOOK);png=asset(VALID);wrong=asset(INVALID);for(String id:SHA.keySet())require(SHA.get(id).equals(sha(id.equals(BOOK)||id.equals(REFUSAL_BOOK)?original:id.equals(VALID)?png:wrong)));require(Arrays.equals(original,asset(REFUSAL_BOOK)));byte[] src=parts(original).get("OEBPS/chart.png");originalImage=BitmapFactory.decodeByteArray(src,0,src.length);replacement=BitmapFactory.decodeByteArray(png,0,png.length);require(originalImage!=null&&replacement!=null&&originalImage.getWidth()==800&&originalImage.getHeight()==480&&replacement.getWidth()==800&&replacement.getHeight()==480);}
 private byte[] asset(String id)throws IOException{return read(instr.getContext().getAssets().open("epub-image-fixtures/"+id));}
 private Bundle ctl(String method,String id){Bundle b=app.getContentResolver().call(EpubImageQaControl.BASE,method,id,null);require(b!=null);return b;}
 private byte[] direct(Uri uri)throws Exception{return bounded(()->read(app.getContentResolver().openInputStream(uri)));}
 private byte[] independent(String id)throws Exception{return direct(Uri.withAppendedPath(EpubImageQaControl.BASE,id));}
 private <T>T bounded(Callable<T> work)throws Exception{ExecutorService p=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"qa-epub-image-read");t.setDaemon(true);return t;});Future<T> f=p.submit(work);try{return f.get(10,TimeUnit.SECONDS);}finally{f.cancel(true);p.shutdownNow();}}
 private Set<String> outputs(){ArrayList<String> x=ctl("outputs",null).getStringArrayList("ids");require(x!=null&&new HashSet<>(x).size()==x.size());return new HashSet<>(x);}
 private long reads(String id){long n=ctl("reads",id).getLong("reads",-1);require(n>=0);return n;}
 private boolean grant(String id,int flag){return app.checkUriPermission(uri(id),android.os.Process.myPid(),android.os.Process.myUid(),flag)==PackageManager.PERMISSION_GRANTED;}
 private void noPngPregrant(){for(String id:new String[]{VALID,INVALID})require(!grant(id,Intent.FLAG_GRANT_READ_URI_PERMISSION)&&!grant(id,Intent.FLAG_GRANT_WRITE_URI_PERMISSION));}
 private void launch(String id,byte[] expected,String filename)throws Exception{Uri u=uri(id);Intent probe=new Intent(Intent.ACTION_VIEW).setDataAndType(u,EPUB);require(app.getPackageManager().queryIntentActivities(probe,PackageManager.MATCH_DEFAULT_ONLY).stream().anyMatch(x->APP.equals(x.activityInfo.packageName)));String nonce=UUID.randomUUID().toString().replace("-","");EpubImageQaLaunch.run(instr.getUiAutomation(),id,nonce);long end=SystemClock.elapsedRealtime()+30000;boolean ack=false;while(SystemClock.elapsedRealtime()<end){try{String s=ctl("receipt",nonce).getString("state");if("DISPATCHED".equals(s)){ack=true;break;}require("STARTED".equals(s)||"NONE".equals(s));}catch(SecurityException invisible){}SystemClock.sleep(100);}require(ack);Intent actual=null;end=SystemClock.elapsedRealtime()+30000;while(SystemClock.elapsedRealtime()<end){AtomicReference<Intent> current=new AtomicReference<>();instr.runOnMainSync(()->{for(Activity a:ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED))if(APP.equals(a.getPackageName())&&"org.example.officeshell.MainActivity".equals(a.getClass().getName())){require(current.get()==null);current.set(new Intent(a.getIntent()));}});Intent i=current.get();if(i!=null&&Intent.ACTION_VIEW.equals(i.getAction())&&u.equals(i.getData())&&APP.equals(device.getCurrentPackageName())){actual=i;break;}SystemClock.sleep(100);}require(actual!=null&&EPUB.equals(actual.getType())&&(actual.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0&&grant(id,Intent.FLAG_GRANT_READ_URI_PERMISSION));require(Arrays.equals(expected,direct(u))&&Arrays.equals(expected,independent(id))&&EPUB.equals(app.getContentResolver().getType(u)));document=filename;await(()->editor(By.res("document_name").text(filename),false),45000);await(()->editor(By.res("editor_save_state").text("Original unchanged"),false),45000);}
 private static final class Node{final UiObject2 o;final Rect b;final String pkg,clazz,res,desc,text;Node(UiObject2 o){this.o=o;this.b=new Rect(o.getVisibleBounds());pkg=o.getApplicationPackage();clazz=o.getClassName();res=o.getResourceName();desc=o.getContentDescription();text=o.getText();}}
 private boolean same(Node a,Node b){return a!=null&&b!=null&&a.o.equals(b.o)&&a.b.equals(b.b)&&Objects.equals(a.pkg,b.pkg)&&Objects.equals(a.clazz,b.clazz)&&Objects.equals(a.res,b.res)&&Objects.equals(a.desc,b.desc)&&Objects.equals(a.text,b.text);}
 private Rect screen(){return new Rect(0,0,device.getDisplayWidth(),device.getDisplayHeight());}
 private Node unique(List<UiObject2> xs,Rect within,boolean action){if(xs.size()!=1)return null;Node n=new Node(xs.get(0));if(n.b.width()<=0||n.b.height()<=0||!within.contains(n.b)||(action&&(!n.o.isEnabled()||!n.o.isClickable())))return null;return n;}
 private Node root(){if(!APP.equals(device.getCurrentPackageName()))return null;return unique(device.findObjects(By.pkg(APP).res("office_editor")),screen(),false);}
 private Node editor(BySelector selector,boolean action){Node root=root();if(root==null)return null;Node name=unique(root.o.findObjects(By.pkg(APP).res("document_name").text(document)),root.b,false);if(name==null)return null;return unique(root.o.findObjects(selector.pkg(APP)),root.b,action);}
 private Node await(Supplier<Node> locate,long ms){long end=SystemClock.elapsedRealtime()+ms;Node last=null;do{try{Node n=locate.get();if(n!=null){if(same(n,last))return n;last=n;}else last=null;}catch(StaleObjectException stale){last=null;}SystemClock.sleep(150);}while(SystemClock.elapsedRealtime()<end);throw new AssertionError("UI_WITNESS");}
 private Node scrollPane(){Node r=root();if(r==null)return null;ArrayList<UiObject2> options=new ArrayList<>();for(UiObject2 o:r.o.findObjects(By.pkg(APP).scrollable(true))){Rect b=o.getVisibleBounds();if(!r.b.contains(b)||b.width()<=r.b.width()/2||b.height()<100||!o.isEnabled())continue;boolean nested=false,reached=false;int depth=0;for(UiObject2 p=o.getParent();p!=null&&depth++<32;p=p.getParent()){if("office_editor".equals(p.getResourceName())){reached=true;break;}if(p.isScrollable())nested=true;}if(reached&&!nested)options.add(o);}return unique(options,r.b,false);}
 private Node reveal(Supplier<Node> locate){long end=SystemClock.elapsedRealtime()+45000;for(Direction dir:new Direction[]{Direction.DOWN,Direction.UP})for(int i=0;i<9;i++){try{return await(locate,Math.min(1200,Math.max(1,end-SystemClock.elapsedRealtime())));}catch(AssertionError absent){if(SystemClock.elapsedRealtime()>=end)throw absent;}Node pane=await(this::scrollPane,Math.min(2500,Math.max(1,end-SystemClock.elapsedRealtime())));Node fresh=scrollPane();require(same(pane,fresh));if(!fresh.o.scroll(dir,.32f))break;SystemClock.sleep(150);}return await(locate,Math.max(1,end-SystemClock.elapsedRealtime()));}
 // Only the fixture image and paired action use this stricter reveal path.
 // Generic text reveal and existing image/pixel/picker/export gates stay unchanged.
 private static final String IMAGE_INSTRUCTION="Replace with a PNG of the same dimensions and color type.";
 private static final long IMAGE_REVEAL_MS=45000;
 private static final int IMAGE_REVEAL_MOVES=9;
 private static EpubImageRevealPolicy.Box box(Rect b){return new EpubImageRevealPolicy.Box(b.left,b.top,b.right,b.bottom);}
 private static BySelector knownImageMarker(EpubImageRevealPolicy.Marker marker){
  return switch(marker){
   case CHAPTER->By.text("OEBPS/one.xhtml");
   case HEADING->By.text("Chapter one");
   case EDIT->By.text("EPUB-EDIT-ME-001");
   case ARABIC->By.text("اللغة العربية — اختبار");
   case IMAGE->By.desc(ALT);
   case CAPTION->By.text(ALT);
   case INSTRUCTION->By.text(IMAGE_INSTRUCTION);
   case ACTION->By.desc(ACTION);
  };
 }
 private static void imageDeadline(long end){require(SystemClock.elapsedRealtime()<end);}
 private static boolean boundedImageAttr(String value){return value==null||value.length()<=256;}
 private static final class ImageProofNode{
  final Node node;final int display,sourceHash;final boolean enabled,clickable,scrollable,focused,selected;
  ImageProofNode(Node node){
   require(node!=null&&APP.equals(node.pkg)&&node.clazz!=null&&boundedImageAttr(node.clazz)&&boundedImageAttr(node.res)&&boundedImageAttr(node.desc)&&boundedImageAttr(node.text));
   this.node=node;UiObject2 o=node.o;display=o.getDisplayId();sourceHash=o.hashCode();enabled=o.isEnabled();clickable=o.isClickable();scrollable=o.isScrollable();focused=o.isFocused();selected=o.isSelected();
  }
 }
 private boolean sameImageProjection(ImageProofNode a,ImageProofNode b,boolean bounds){
  if(a==null||b==null||a.node.o==b.node.o)return false;
  Node x=a.node,y=b.node;
  // UiObject2.equals in pinned 2.3.0 refreshes distinct underlying
  // AccessibilityNodeInfos and compares their source/window IDs. No reflection.
  return x.o.equals(y.o)&&(!bounds||x.b.equals(y.b))&&a.display==b.display&&a.sourceHash==b.sourceHash&&a.enabled==b.enabled&&a.clickable==b.clickable&&a.scrollable==b.scrollable&&a.focused==b.focused&&a.selected==b.selected&&
   Objects.equals(x.pkg,y.pkg)&&Objects.equals(x.clazz,y.clazz)&&Objects.equals(x.res,y.res)&&Objects.equals(x.desc,y.desc)&&Objects.equals(x.text,y.text);
 }
 private boolean ownedImagePath(ImageProofNode owner,ImageProofNode child){
  if(owner==null||child==null||owner.display!=child.display||!APP.equals(owner.node.pkg)||!APP.equals(child.node.pkg)||!owner.node.b.contains(child.node.b)||owner.node.o.equals(child.node.o))return false;
  int depth=0;
  for(UiObject2 p=child.node.o.getParent();p!=null&&depth++<32;p=p.getParent()){
   if(!APP.equals(p.getApplicationPackage())||p.getDisplayId()!=owner.display)return false;
   if(owner.node.o.equals(p))return true;
   if(p.isScrollable())return false;
  }
  return false;
 }
 private static final class ImageScope{
  final ImageProofNode root,name,pane;final Rect screen;
  ImageScope(ImageProofNode root,ImageProofNode name,ImageProofNode pane,Rect screen){this.root=root;this.name=name;this.pane=pane;this.screen=new Rect(screen);}
 }
 private ImageScope imageScope(long end){
  imageDeadline(end);require(APP.equals(device.getCurrentPackageName()));
  Node r=root();require(r!=null);
  Rect display=screen();require(display.contains(r.b));
  List<UiObject2> global=device.findObjects(By.pkg(APP).res("document_name").text(document));
  Node title=unique(r.o.findObjects(By.pkg(APP).res("document_name").text(document)),r.b,false);
  require(global.size()==1&&title!=null);
  ImageProofNode name=new ImageProofNode(title),globalName=new ImageProofNode(new Node(global.get(0))),ownedRoot=new ImageProofNode(r);
  require(sameImageProjection(name,globalName,true));
  imageDeadline(end);
  Node p=scrollPane();require(p!=null);
  ImageProofNode pane=new ImageProofNode(p);
  require(ownedImagePath(ownedRoot,name)&&ownedImagePath(ownedRoot,pane)&&pane.enabled&&pane.scrollable&&APP.equals(device.getCurrentPackageName()));
  imageDeadline(end);return new ImageScope(ownedRoot,name,pane,display);
 }
 private boolean sameImageScope(ImageScope a,ImageScope b){return a!=null&&b!=null&&a.screen.equals(b.screen)&&sameImageProjection(a.root,b.root,true)&&sameImageProjection(a.name,b.name,true)&&sameImageProjection(a.pane,b.pane,true);}
 private static final class ImageCapture{
  final ImageScope scope;final EnumMap<EpubImageRevealPolicy.Marker,ImageProofNode> markers;final Map<EpubImageRevealPolicy.Marker,EpubImageRevealPolicy.Box> geometry;final ImageProofNode target;final ActionProof action;
  ImageCapture(ImageScope scope,EnumMap<EpubImageRevealPolicy.Marker,ImageProofNode> markers,ImageProofNode target,ActionProof action){
   this.scope=scope;this.markers=markers;this.target=target;this.action=action;EnumMap<EpubImageRevealPolicy.Marker,EpubImageRevealPolicy.Box> geo=new EnumMap<>(EpubImageRevealPolicy.Marker.class);
   markers.forEach((key,value)->geo.put(key,box(value.node.b)));geometry=Collections.unmodifiableMap(geo);
  }
 }
 private ImageProofNode ownedImageMarker(ImageScope scope,EpubImageRevealPolicy.Marker key,long end){
  imageDeadline(end);
  // Exact selector only: global and scoped must agree uniquely.
  List<UiObject2> all=device.findObjects(knownImageMarker(key)),owned=scope.pane.node.o.findObjects(knownImageMarker(key));
  require(all.size()<=1&&owned.size()<=1&&all.size()==owned.size());
  if(all.isEmpty())return null;
  ImageProofNode current=new ImageProofNode(new Node(owned.get(0))),global=new ImageProofNode(new Node(all.get(0)));
  require(sameImageProjection(current,global,true)&&ownedImagePath(scope.pane,current)&&current.node.b.width()>0&&current.node.b.height()>0&&current.enabled);
  imageDeadline(end);return current;
 }
 private static final class ActionProof{
  final ImageProofNode projection,owner,label;final boolean direct,labelSelf;final EpubImageActionPolicy.Shape projectionShape,ownerShape,labelShape;
  ActionProof(ImageProofNode projection,ImageProofNode owner,ImageProofNode label,boolean direct,boolean labelSelf){
   this.projection=projection;this.owner=owner;this.label=label;this.direct=direct;this.labelSelf=labelSelf;
   projectionShape=actionShape(projection);ownerShape=actionShape(owner);labelShape=actionShape(label);
  }
 }
 private static EpubImageActionPolicy.Shape actionShape(ImageProofNode p){
  Node n=p.node;return new EpubImageActionPolicy.Shape(n.pkg,n.clazz,n.res,n.desc,n.text,box(n.b),p.display,p.enabled,p.clickable,p.scrollable,n.o.getChildCount());
 }
 /** Fresh child and parent queries must reciprocally identify the very same
  * accessibility sources/windows, not a matching string or a hash alone. */
 private boolean immediateActionChild(ImageProofNode owner,ImageProofNode child){
  UiObject2 p=child.node.o.getParent();if(p==null)return false;
  if(!sameImageProjection(owner,new ImageProofNode(new Node(p)),true))return false;
  List<UiObject2> children=owner.node.o.getChildren();if(children.size()>16)return false;
  int matches=0;for(UiObject2 o:children)if(o.equals(child.node.o)){
   if(!sameImageProjection(child,new ImageProofNode(new Node(o)),true))return false;
   matches++;
  }
  return matches==1;
 }
 private ImageProofNode exactOwnedLabel(ImageScope scope,ImageProofNode owner,long end){
  imageDeadline(end);
  BySelector label=By.text(EpubImageActionPolicy.LABEL);
  List<UiObject2> global=device.findObjects(label),pane=scope.pane.node.o.findObjects(label),local=owner.node.o.findObjects(label);
  require(global.size()==1&&pane.size()==1&&local.size()==1);
  ImageProofNode g=new ImageProofNode(new Node(global.get(0))),p=new ImageProofNode(new Node(pane.get(0))),l=new ImageProofNode(new Node(local.get(0)));
  require(sameImageProjection(g,p,true)&&sameImageProjection(p,l,true)&&ownedImagePath(scope.pane,l));
  imageDeadline(end);return l;
 }
 private ActionProof ownedImageAction(ImageScope scope,long end){
  require(APP.equals(EpubImageActionPolicy.APP));
  ImageProofNode projection=ownedImageMarker(scope,EpubImageRevealPolicy.Marker.ACTION,end);
  if(projection==null)return null;
  boolean direct=projection.clickable;
  // No ancestor search: either the projection is itself the actual action,
  // or exactly its immediate real parent is. A nonclickable projection alone
  // never authorizes an action or becomes the physical click target.
  UiObject2 parent=direct?null:projection.node.o.getParent();
  require(direct||parent!=null);
  ImageProofNode owner=direct?projection:new ImageProofNode(new Node(parent));
  require(ownedImagePath(scope.pane,owner)&&owner.enabled&&owner.clickable&&!owner.scrollable);
  List<UiObject2> exact=owner.node.o.findObjects(By.desc(ACTION));
  require(exact.size()==1&&sameImageProjection(projection,new ImageProofNode(new Node(exact.get(0))),true));
  boolean projectionChild=!direct&&immediateActionChild(owner,projection);
  if(!direct)require(projectionChild&&projection.sourceHash!=owner.sourceHash);
  ImageProofNode label=exactOwnedLabel(scope,owner,end);
  boolean labelSelf=owner.node.o.equals(label.node.o);
  if(labelSelf)require(sameImageProjection(owner,label,true));else require(label.sourceHash!=owner.sourceHash&&label.sourceHash!=projection.sourceHash);
  boolean labelChild=!labelSelf&&immediateActionChild(owner,label);
  ActionProof proof=new ActionProof(projection,owner,label,direct,labelSelf);
  require(EpubImageActionPolicy.exact(box(scope.pane.node.b),proof.projectionShape,proof.ownerShape,proof.labelShape,
    new EpubImageActionPolicy.Relation(direct,projection.node.o.equals(owner.node.o),projectionChild,labelSelf,labelChild,exact.size(),1,true,true,true,
      scope.pane.display==projection.display&&scope.pane.display==owner.display&&scope.pane.display==label.display)));
  imageDeadline(end);return proof;
 }
 private boolean sameAction(ActionProof a,ActionProof b,boolean bounds){
  return a==null&&b==null||a!=null&&b!=null&&a.direct==b.direct&&a.labelSelf==b.labelSelf
    &&EpubImageActionPolicy.sameShape(a.projectionShape,b.projectionShape,bounds)&&EpubImageActionPolicy.sameShape(a.ownerShape,b.ownerShape,bounds)&&EpubImageActionPolicy.sameShape(a.labelShape,b.labelShape,bounds)
    &&sameImageProjection(a.projection,b.projection,bounds)&&sameImageProjection(a.owner,b.owner,bounds)&&sameImageProjection(a.label,b.label,bounds);
 }
 /** Retain original exact image/action/pane containment, non-intersection
  * and ordering. The geometry and physical click are those of the real
  * action, never a fabricated or content-description-only leaf. */
 private ActionProof pairedAction(ImageScope scope,ActionProof observed,ImageProofNode expectedImage,long end){
  ActionProof action=ownedImageAction(scope,end);require(sameAction(observed,action,true));
  Node i=image(),p=scrollPane(),a=action==null?null:action.owner.node;
  if(expectedImage==null||i==null||a==null||p==null)return null;
  ImageProofNode freshImage=new ImageProofNode(i);
  require(sameImageProjection(expectedImage,freshImage,true)&&ownedImagePath(scope.pane,freshImage)&&sameImageProjection(scope.pane,new ImageProofNode(p),true));
  if(!descendant(p,i)||!descendant(p,a)||Rect.intersects(i.b,a.b)||a.b.top<i.b.bottom
    ||!EpubImageActionPolicy.pairedImage(box(p.b),box(expectedImage.node.b),box(i.b),box(a.b),true,true))return null;
  imageDeadline(end);return action;
 }
 private ImageCapture imageCapture(boolean paired,long end){
  ImageScope scope=imageScope(end);EnumMap<EpubImageRevealPolicy.Marker,ImageProofNode> markers=new EnumMap<>(EpubImageRevealPolicy.Marker.class);ActionProof action=null;
  for(EpubImageRevealPolicy.Marker key:EpubImageRevealPolicy.Marker.values()){
   ImageProofNode current;
   if(key==EpubImageRevealPolicy.Marker.ACTION){action=ownedImageAction(scope,end);current=action==null?null:action.owner;}else current=ownedImageMarker(scope,key,end);
   if(current==null)continue;
   // Hash equality is only a refusal (possible collision/duplicate),
   // never identity acceptance. Fresh hashCode refresh also refuses stale.
   for(ImageProofNode previous:markers.values()){
    require(previous.node.o.hashCode()==previous.sourceHash&&current.node.o.hashCode()==current.sourceHash&&previous.sourceHash!=current.sourceHash);
    if(key==EpubImageRevealPolicy.Marker.ACTION){
     require(action.projection.node.o.hashCode()==action.projection.sourceHash&&action.label.node.o.hashCode()==action.label.sourceHash&&previous.sourceHash!=action.projection.sourceHash&&previous.sourceHash!=action.label.sourceHash);
    }
   }
   markers.put(key,current);
  }
  imageDeadline(end);
  // Use the original exact image/paired gate, not a substitute locator.
  ActionProof pairedProof=paired?pairedAction(scope,action,markers.get(EpubImageRevealPolicy.Marker.IMAGE),end):null;
  Node found=paired?(pairedProof==null?null:pairedProof.owner.node):image();ImageProofNode target=null;
  if(found!=null){
   target=new ImageProofNode(found);
   EpubImageRevealPolicy.Marker targetKey=paired?EpubImageRevealPolicy.Marker.ACTION:EpubImageRevealPolicy.Marker.IMAGE;
   require(sameImageProjection(markers.get(targetKey),target,true)&&ownedImagePath(scope.pane,target));
   ImageProofNode image=markers.get(EpubImageRevealPolicy.Marker.IMAGE);
   require(image!=null&&EpubImageQaPixels.full(image.node.b));
   if(paired)require(target.enabled&&target.clickable&&target.node.b.top>=image.node.b.bottom);
  }
  require(sameImageScope(scope,imageScope(end)));
  ImageCapture capture=new ImageCapture(scope,markers,target,action);
  require(EpubImageRevealPolicy.valid(box(scope.pane.node.b),capture.geometry));
  imageDeadline(end);return capture;
 }
 private boolean sameImageCapture(ImageCapture a,ImageCapture b){
  if(a==null||b==null||!sameImageScope(a.scope,b.scope)||!a.markers.keySet().equals(b.markers.keySet())||!a.geometry.equals(b.geometry)||!sameAction(a.action,b.action,true))return false;
  for(EpubImageRevealPolicy.Marker key:a.markers.keySet())if(!sameImageProjection(a.markers.get(key),b.markers.get(key),true))return false;
  return a.target==null&&b.target==null||sameImageProjection(a.target,b.target,true);
 }
 private ImageCapture stableImageCapture(boolean paired,long end){
  ImageCapture a=imageCapture(paired,end);SystemClock.sleep(150);ImageCapture b=imageCapture(paired,end);
  require(sameImageCapture(a,b));imageDeadline(end);return b;
 }
 private ImageCapture revealOwnedImage(boolean paired){
  long end=SystemClock.elapsedRealtime()+IMAGE_REVEAL_MS;
  ImageCapture before=stableImageCapture(paired,end);if(before.target!=null)return before;
  EpubImageRevealPolicy.Move move=EpubImageRevealPolicy.direction(box(before.scope.pane.node.b),before.geometry,paired);
  require(move!=null);
  Direction direction=move==EpubImageRevealPolicy.Move.DOWN?Direction.DOWN:Direction.UP;
  for(int step=0;step<IMAGE_REVEAL_MOVES;step++){
   // No action after an uncertain or stale observation. Never reverse.
   ImageCapture fresh=imageCapture(paired,end);require(sameImageCapture(before,fresh)&&fresh.target==null&&APP.equals(device.getCurrentPackageName()));
   imageDeadline(end);boolean reported=fresh.scope.pane.node.o.scroll(direction,.32f); // exactly one .32 gesture in pinned UiAutomator
   imageDeadline(end);ImageCapture after=stableImageCapture(paired,end);
   require(sameImageScope(fresh.scope,after.scope));
   if(fresh.action!=null&&after.action!=null)require(sameAction(fresh.action,after.action,false));
   if(after.target!=null)return after; // Existing strict target positively reacquired in this exact owned scope.
   EnumSet<EpubImageRevealPolicy.Marker> common=EnumSet.noneOf(EpubImageRevealPolicy.Marker.class);
   for(EpubImageRevealPolicy.Marker key:fresh.markers.keySet())if(after.markers.containsKey(key)){
    require(sameImageProjection(fresh.markers.get(key),after.markers.get(key),false));
    if(key==EpubImageRevealPolicy.Marker.ACTION)require(sameAction(fresh.action,after.action,false));common.add(key);
   }
   require(EpubImageRevealPolicy.progressed(box(fresh.scope.pane.node.b),fresh.geometry,after.geometry,common,move,reported));
   require(EpubImageRevealPolicy.direction(box(after.scope.pane.node.b),after.geometry,paired)==move);
   before=after;
  }
  require(false);return null;
 }
 private static final class BoundImage{
  final ImageScope scope;final ImageProofNode image,target;final ActionProof action;
  BoundImage(ImageScope scope,ImageProofNode image,ImageProofNode target,ActionProof action){this.scope=scope;this.image=image;this.target=target;this.action=action;}
 }
 /** Bind the accepted reveal to every actual later screenshot and click.
  * No await may select a new rooted editor/pane/image/action with the
  * same text. A fresh strict target and original exact source/window
  * identities must agree, before and after each pixel observation. */
 private BoundImage boundImage(ImageCapture proof,boolean paired,long end){
  require(proof!=null&&proof.target!=null);
  ImageScope scope=imageScope(end);require(sameImageScope(proof.scope,scope));
  ImageProofNode markerImage=ownedImageMarker(scope,EpubImageRevealPolicy.Marker.IMAGE,end);
  ImageProofNode exactImage=new ImageProofNode(image());
  require(sameImageProjection(proof.markers.get(EpubImageRevealPolicy.Marker.IMAGE),markerImage,true)&&sameImageProjection(markerImage,exactImage,true)&&ownedImagePath(scope.pane,exactImage)&&EpubImageQaPixels.full(exactImage.node.b));
  ImageProofNode target=exactImage;ActionProof action=null;
  if(paired){
   ActionProof markerAction=ownedImageAction(scope,end);
   require(markerAction!=null&&sameAction(proof.action,markerAction,true));
   action=pairedAction(scope,markerAction,exactImage,end);require(action!=null&&sameAction(markerAction,action,true));
   target=action.owner;
   require(sameImageProjection(proof.markers.get(EpubImageRevealPolicy.Marker.ACTION),markerAction.owner,true)&&sameImageProjection(markerAction.owner,target,true)&&ownedImagePath(scope.pane,target)&&target.enabled&&target.clickable&&target.node.b.top>=exactImage.node.b.bottom);
  }
  require(sameImageProjection(proof.target,target,true)&&sameImageScope(scope,imageScope(end)));
  imageDeadline(end);return new BoundImage(scope,exactImage,target,action);
 }
 private void visibleOriginal()throws Exception{trace.stage(ORIGINAL_VISIBLE);reveal(()->editor(By.text("Fixture Book"),false));reveal(()->editor(By.text("OEBPS/one.xhtml"),false));reveal(()->editor(By.text("Chapter one"),false));reveal(()->editor(By.text("EPUB-EDIT-ME-001"),false));reveal(()->editor(By.text("اللغة العربية — اختبار"),false));trace.stage(ORIGINAL_PIXELS);pixels(originalImage,replacement);}
 private Node image(){Node n=editor(By.desc(ALT),false);return n!=null&&EpubImageQaPixels.full(n.b)?n:null;}
 private void screenshot(Node a,Bitmap expected,Bitmap forbidden,Node scope){Bitmap shot=instr.getUiAutomation().takeScreenshot();try{Node b=image(),r=root();require(same(a,b)&&same(scope,r)&&EpubImageQaPixels.matches(shot,a.b,expected)&&!EpubImageQaPixels.matches(shot,a.b,forbidden));}finally{if(shot!=null)shot.recycle();}}
 private void pixels(Bitmap expected,Bitmap forbidden){
  ImageCapture proof=revealOwnedImage(false);long end=SystemClock.elapsedRealtime()+IMAGE_REVEAL_MS;
  for(int i=0;i<2;i++)EpubImageRevealPolicy.boundScreenshot(()->boundImage(proof,false,end),at->{
   Node a=at.image.node,r=at.scope.root.node;
   require(same(a,image())&&same(r,root()));
   BoundImage immediate=boundImage(proof,false,end);imageDeadline(end);
   screenshot(immediate.image.node,expected,forbidden,immediate.scope.root.node);
  });
 }
 private boolean descendant(Node p,Node n){if(p==null||n==null||!p.b.contains(n.b))return false;int depth=0;for(UiObject2 q=n.o.getParent();q!=null&&depth++<32;q=q.getParent())if(p.o.equals(q))return true;return false;}
 private void clickImageAction(){
  ImageCapture proof=revealOwnedImage(true);long end=SystemClock.elapsedRealtime()+IMAGE_REVEAL_MS;
  for(int n=0;n<2;n++)EpubImageRevealPolicy.boundScreenshot(()->boundImage(proof,true,end),at->{
   Node a=at.target.node,i=at.image.node,r=at.scope.root.node,p=at.scope.pane.node;
   require(at.action!=null&&same(i,image())&&same(r,root())&&same(p,scrollPane()));
   BoundImage immediate=boundImage(proof,true,end);imageDeadline(end);
   screenshot(immediate.image.node,originalImage,replacement,immediate.scope.root.node);
   BoundImage after=boundImage(proof,true,end);require(same(a,after.target.node)&&same(p,scrollPane())&&sameAction(at.action,after.action,true));
  });
  EpubImageRevealPolicy.boundClick(()->{
   BoundImage at=boundImage(proof,true,end);
   Node fresh=at.target.node,i=at.image.node,r=at.scope.root.node,p=at.scope.pane.node;
   require(at.action!=null&&same(i,image())&&same(r,root())&&same(p,scrollPane())&&fresh.o.isClickable()&&fresh.o.isEnabled());
   return boundImage(proof,true,end); // immediately bind again after all old pre-action checks
  },at->{
   Node fresh=at.target.node;require(at.action!=null&&fresh==at.action.owner.node&&APP.equals(device.getCurrentPackageName())&&fresh.o.isClickable()&&fresh.o.isEnabled());
   EpubImageActionPolicy.clickExactly(box(fresh.b),box(at.scope.pane.node.b),()->{
    Point center=fresh.o.getVisibleCenter();return new EpubImageActionPolicy.Coordinate(center.x,center.y);
   },()->box(fresh.o.getVisibleBounds()),center->{
    Point actual=new Point(center.x(),center.y());
    imageDeadline(end);fresh.o.click(actual); // one physical click on the real owner, no replay
    // Pinned UiObject2.click(Point) clips in place. Refuse even if the
    // gesture returned after altering the originally authorized point.
    return new EpubImageActionPolicy.Coordinate(actual.x,actual.y);
   });
  });
 }
 private void clickOne(Supplier<Node> locate){Node before=await(locate,45000);Node fresh=locate.get();require(same(before,fresh)&&fresh.o.isEnabled()&&fresh.o.isClickable());fresh.o.click();} // Never replay an uncertain action.
 private String pickerForeground(){long end=SystemClock.elapsedRealtime()+45000;while(SystemClock.elapsedRealtime()<end){String pkg=device.getCurrentPackageName();if(PICKERS.contains(pkg)){SystemClock.sleep(150);if(pkg.equals(device.getCurrentPackageName()))return pkg;}SystemClock.sleep(150);}throw new AssertionError("PICKER_FOREGROUND");}
 private Node pickerContainer(String pkg,String id){if(!pkg.equals(device.getCurrentPackageName()))return null;ArrayList<UiObject2> options=new ArrayList<>();for(String ns:PICKERS)options.addAll(device.findObjects(By.pkg(pkg).res(ns,id)));return unique(options,screen(),false);}
 private Node scopedPicker(String pkg,Node scope,BySelector s,boolean click){if(scope==null||!pkg.equals(device.getCurrentPackageName()))return null;Node n=unique(scope.o.findObjects(s.pkg(pkg)),scope.b,false);if(n==null||!click)return n;UiObject2 o=n.o;for(int depth=0;depth<=3&&o!=null&&!scope.o.equals(o);depth++,o=o.getParent()){Rect b=o.getVisibleBounds();if(!pkg.equals(o.getApplicationPackage())||!scope.b.contains(b)||!b.contains(n.b))return null;if(o.isEnabled()&&o.isClickable())return new Node(o);}return null;}
 private Node toolbarTitle(String pkg){Node bar=pickerContainer(pkg,"toolbar");return scopedPicker(pkg,bar,By.text(TITLE),false);}
 private static final class RootWitness{final Node list,title,row;RootWitness(Node l,Node t,Node r){list=l;title=t;row=r;}}
 private RootWitness rootRow(String pkg){Node list=pickerContainer(pkg,"roots_list");if(list==null||!list.o.isEnabled()||!pkg.equals(device.getCurrentPackageName()))return null;Node title=unique(list.o.findObjects(By.pkg(pkg).res("android:id/title").text(TITLE)),list.b,false);if(title==null)return null;
  UiObject2 o=title.o;for(int depth=0;depth<=3&&o!=null&&!list.o.equals(o);depth++,o=o.getParent()){
   Node row=new Node(o);boolean geometry=pkg.equals(row.pkg)&&list.b.contains(row.b)&&row.b.contains(title.b)&&!row.b.equals(list.b);if(!geometry)return null;
   if(o.isClickable()){
    List<UiObject2> owned=new ArrayList<>(o.findObjects(By.pkg(pkg).res("android:id/title")));if(depth==0&&!owned.stream().anyMatch(title.o::equals))owned.add(o);Node projected=unique(owned,row.b,false);
    if(!EpubImageRootPolicy.projectedTitle(title.res,title.text,TITLE,owned.size(),same(title,projected),geometry,o.isClickable(),o.isEnabled()))return null;
    if(!pkg.equals(device.getCurrentPackageName()))return null;return new RootWitness(list,title,row);
   }
  }return null;
 }
 private boolean sameRoot(RootWitness a,RootWitness b){return a!=null&&b!=null&&same(a.list,b.list)&&same(a.title,b.title)&&same(a.row,b.row);}
 private RootWitness clickRoot(String pkg){long end=SystemClock.elapsedRealtime()+45000;RootWitness prior=null,stable=null;while(SystemClock.elapsedRealtime()<end){try{RootWitness fresh=rootRow(pkg);if(sameRoot(prior,fresh)){stable=fresh;break;}prior=fresh;}catch(StaleObjectException stale){prior=null;}SystemClock.sleep(150);}require(stable!=null);RootWitness action=rootRow(pkg);require(sameRoot(stable,action)&&pkg.equals(device.getCurrentPackageName())&&action.row.o.isEnabled()&&action.row.o.isClickable());action.row.o.click();return action;}
 private static final class PickerSelection{final RootWitness selected;final Node title,list;PickerSelection(RootWitness s,Node t,Node l){selected=s;title=t;list=l;}}
 private PickerSelection rootPicker(String pkg){if(pickerContainer(pkg,"roots_list")==null){Supplier<Node> drawer=()->{Node bar=pickerContainer(pkg,"toolbar");Node a=scopedPicker(pkg,bar,By.desc("Open navigation drawer"),true),b=scopedPicker(pkg,bar,By.desc("Show roots"),true);return a!=null&&b!=null?null:a!=null?a:b;};clickOne(drawer);}RootWitness selected=clickRoot(pkg);Node title=await(()->toolbarTitle(pkg),15000),list=await(()->pickerContainer(pkg,"dir_list"),15000);return new PickerSelection(selected,title,list);}
 // Only the open-document PNG fixture path changes. API35 photo-grid
 // deliberately has no filename TextView; select the pinned real List
 // mode action once, then require positive inverse Grid-view evidence.
 private static final class PickerProof{
  final Node node;final EpubImagePickerPolicy.Shape shape;final int hash;
  PickerProof(Node n){node=n;UiObject2 o=n.o;hash=o.hashCode();shape=new EpubImagePickerPolicy.Shape(n.pkg,n.clazz,n.res,n.desc,n.text,box(n.b),o.getDisplayId(),o.isEnabled(),o.isClickable(),o.isScrollable(),o.isSelected());}
 }
 private boolean samePicker(PickerProof a,PickerProof b){
  return a!=null&&b!=null&&a.node.o!=b.node.o&&a.hash==b.hash&&a.node.o.equals(b.node.o)&&EpubImagePickerPolicy.sameShape(a.shape,b.shape,true);
 }
 private PickerProof pickerAnyProof(List<UiObject2> ns,String pkg,Rect scope){
  Node n=unique(ns,scope,false);return n==null||!pkg.equals(n.pkg)?null:new PickerProof(n);
 }
 private PickerProof pickerProof(List<UiObject2> ns,String pkg,Rect scope){
  PickerProof p=pickerAnyProof(ns,pkg,scope);return p!=null&&p.shape.enabled()?p:null;
 }
 private List<UiObject2> pickerResources(UiObject2 inside,String id){
  ArrayList<UiObject2> out=new ArrayList<>();for(String ns:PICKERS){
   BySelector selector=By.res(ns,id);out.addAll(inside==null?device.findObjects(selector):inside.findObjects(selector));
  }return out;
 }
 private PickerProof pickerExactResource(String pkg,String id,PickerProof owner){
  PickerProof global=pickerProof(pickerResources(null,id),pkg,screen());if(global==null)return null;
  if(owner==null)return global;
  PickerProof local=pickerProof(pickerResources(owner.node.o,id),pkg,owner.node.b);return samePicker(global,local)?local:null;
 }
 private PickerProof pickerScopedToolbarTitle(String pkg,PickerProof bar,PickerSelection selected){
  // AOSP15 root.title also appears in horizontal_breadcrumb. Never
  // use global raw root text as identity; bind the exact toolbar scope
  // and its one direct title to the prior selected actual toolbar node.
  List<UiObject2> scoped=bar.node.o.findObjects(By.text(TITLE));
  PickerProof title=pickerProof(scoped,pkg,bar.node.b);
  if(title==null||!EpubImagePickerPolicy.toolbarTitle(pkg,bar.shape,title.shape,selected.selected.title.text,scoped.size(),
        same(selected.title,title.node),pickerImmediate(pkg,bar,title)))return null;
  return title;
 }
 private PickerProof pickerExactFileTitle(String pkg,PickerProof scope,String value){
  BySelector selector=By.res("android:id/title").text(value);
  List<UiObject2> global=device.findObjects(selector),scoped=scope.node.o.findObjects(selector),
          text=device.findObjects(By.text(value));
  if(!EpubImagePickerPolicy.fileTitleCounts(global.size(),scoped.size(),text.size()))return null;
  PickerProof g=pickerProof(global,pkg,screen()),l=pickerProof(scoped,pkg,scope.node.b),plain=pickerProof(text,pkg,screen());
  return samePicker(g,l)&&samePicker(l,plain)?l:null;
 }
 private boolean pickerImmediate(String pkg,PickerProof owner,PickerProof child){
  if(owner==null||child==null||owner.shape.display()!=child.shape.display()||!owner.node.b.contains(child.node.b)||owner.node.o.equals(child.node.o))return false;
  UiObject2 parent=child.node.o.getParent();if(parent==null||!samePicker(owner,pickerProof(List.of(parent),pkg,screen())))return false;
  List<UiObject2> children=owner.node.o.getChildren();if(children.size()>64)return false;
  int count=0;for(UiObject2 c:children)if(c.equals(child.node.o)){
   if(!samePicker(child,pickerProof(List.of(c),pkg,owner.node.b)))return false;count++;
  }return count==1;
 }
 private PickerProof pickerWindowRoot(String pkg,PickerProof from){
  PickerProof current=from;
  for(int depth=0;depth<32;depth++){
   UiObject2 parent=current.node.o.getParent();if(parent==null)return current;
   PickerProof p=pickerProof(List.of(parent),pkg,screen());
   if(p==null||p.shape.display()!=from.shape.display()||!p.node.b.contains(current.node.b)||p.node.o.equals(current.node.o))return null;
   current=p;
  }return null;
 }
 private boolean pickerOwned(String pkg,PickerProof owner,PickerProof child){
  if(owner==null||child==null||owner.shape.display()!=child.shape.display()||!owner.node.b.contains(child.node.b))return false;
  PickerProof at=child;
  for(int depth=0;depth<16;depth++){
   UiObject2 parent=at.node.o.getParent();if(parent==null)return false;
   PickerProof p=pickerAnyProof(List.of(parent),pkg,screen());if(p==null||p.shape.display()!=owner.shape.display()||!p.node.b.contains(at.node.b))return false;
   if(p.node.o.equals(owner.node.o))return samePicker(owner,p);
   at=p;
  }return false;
 }
 private List<PickerProof> pickerAppBarPath(String pkg,PickerProof appbar,PickerProof child,boolean header){
  List<PickerProof> wrappers=new ArrayList<>();PickerProof at=child;
  for(int i=0;i<(header?3:2);i++){
   UiObject2 parent=at.node.o.getParent();if(parent==null)return null;
   PickerProof p=pickerProof(List.of(parent),pkg,appbar.node.b);if(p==null||!pickerImmediate(pkg,p,at))return null;
   if(p.node.o.equals(appbar.node.o)){
    if(!samePicker(appbar,p)||!EpubImagePickerPolicy.appBarPath(wrappers.stream().map(w->w.shape).toList(),header))return null;
    return List.copyOf(wrappers);
   }
   wrappers.add(p);at=p;
  }return null;
 }
 private boolean samePickerPath(List<PickerProof> a,List<PickerProof> b){
  if(a==null||b==null||a.size()!=b.size())return false;
  for(int i=0;i<a.size();i++)if(!samePicker(a.get(i),b.get(i)))return false;
  return true;
 }
 private static final class PickerDirectory{
  final PickerSelection selected;final PickerProof window,toolbar,title,list,appbar,header,container,menu;final List<PickerProof> toolbarPath,headerPath;
  PickerDirectory(PickerSelection s,PickerProof w,PickerProof t,PickerProof title,PickerProof l,PickerProof a,PickerProof h,PickerProof c,PickerProof m,List<PickerProof> tp,List<PickerProof> hp){
   selected=s;window=w;toolbar=t;this.title=title;list=l;appbar=a;header=h;container=c;menu=m;toolbarPath=List.copyOf(tp);headerPath=List.copyOf(hp);
  }
 }
 private PickerDirectory currentPickerDirectory(String pkg,PickerSelection selected){
  if(selected==null||!PICKERS.contains(pkg)||!pkg.equals(device.getCurrentPackageName())||!TITLE.equals(selected.selected.title.text)||
    !pkg.equals(selected.selected.title.pkg)||!"android:id/title".equals(selected.selected.title.res))return null;
  PickerProof bar=pickerExactResource(pkg,"toolbar",null),list=pickerExactResource(pkg,"dir_list",null),appbar=pickerExactResource(pkg,"app_bar",null);
  if(bar==null||list==null||appbar==null||!"androidx.recyclerview.widget.RecyclerView".equals(list.node.clazz))return null;
  PickerProof title=pickerScopedToolbarTitle(pkg,bar,selected),header=pickerExactResource(pkg,"directory_header",appbar);
  if(title==null||header==null)return null;
  PickerProof container=pickerExactResource(pkg,"header_container",header);
  if(container==null)return null;
  PickerProof menu=pickerExactResource(pkg,"sub_menu",container),window=pickerWindowRoot(pkg,bar),listWindow=pickerWindowRoot(pkg,list);
  List<PickerProof> toolbarPath=pickerAppBarPath(pkg,appbar,bar,false),headerPath=pickerAppBarPath(pkg,appbar,header,true);
  if(menu==null||!EpubImagePickerPolicy.submenuClass(menu.shape)||window==null||!samePicker(window,listWindow)||toolbarPath==null||headerPath==null
    ||!pickerImmediate(pkg,header,container)||!pickerImmediate(pkg,container,menu)||!pickerImmediate(pkg,bar,title)||
    !"android.widget.LinearLayout".equals(header.node.clazz)||!"android.widget.LinearLayout".equals(container.node.clazz))return null;
  Set<Integer> ids=new HashSet<>();
  for(PickerProof p:List.of(window,bar,title,list,appbar,header,container,menu))if(!ids.add(p.hash)||p.shape.display()!=window.shape.display()||p.node.o.hashCode()!=p.hash)return null;
  if(!pkg.equals(device.getCurrentPackageName()))return null;
  return new PickerDirectory(selected,window,bar,title,list,appbar,header,container,menu,toolbarPath,headerPath);
 }
 private boolean sameDirectory(PickerDirectory a,PickerDirectory b,boolean allowListRecreation){
  if(a==null||b==null||a.selected!=b.selected||!samePicker(a.window,b.window)||!samePicker(a.toolbar,b.toolbar)||!samePicker(a.title,b.title)||
    !samePicker(a.appbar,b.appbar)||!samePicker(a.header,b.header)||!samePicker(a.container,b.container)||!samePicker(a.menu,b.menu)||!samePickerPath(a.toolbarPath,b.toolbarPath)||!samePickerPath(a.headerPath,b.headerPath))return false;
  return allowListRecreation?
    a.list.shape.display()==b.list.shape.display()&&Objects.equals(a.list.node.res,b.list.node.res)&&Objects.equals(a.list.node.pkg,b.list.node.pkg)&&
      Objects.equals(a.list.node.clazz,b.list.node.clazz)&&a.list.node.b.equals(b.list.node.b):
    samePicker(a.list,b.list);
 }
 private static final class PickerMode{
  final PickerDirectory directory;final PickerProof action;final EpubImagePickerPolicy.Mode mode;
  PickerMode(PickerDirectory d,PickerProof a,EpubImagePickerPolicy.Mode m){directory=d;action=a;mode=m;}
 }
 private PickerMode pickerMode(String pkg,PickerSelection selected){
  PickerDirectory directory=currentPickerDirectory(pkg,selected);if(directory==null)return null;
  List<UiObject2> gl=pickerResources(null,EpubImagePickerPolicy.LIST),gg=pickerResources(null,EpubImagePickerPolicy.GRID),
    sl=pickerResources(directory.menu.node.o,EpubImagePickerPolicy.LIST),sg=pickerResources(directory.menu.node.o,EpubImagePickerPolicy.GRID);
  if(gl.size()!=sl.size()||gg.size()!=sg.size()||gl.size()+gg.size()!=1)return null;
  PickerProof action=pickerProof(gl.isEmpty()?gg:gl,pkg,directory.menu.node.b),local=pickerProof(sl.isEmpty()?sg:sl,pkg,directory.menu.node.b);
  if(!samePicker(action,local)||!pickerImmediate(pkg,directory.menu,local)||!pickerOwned(pkg,directory.appbar,local))return null;
  EpubImagePickerPolicy.Mode mode=EpubImagePickerPolicy.mode(pkg,directory.menu.shape,local.shape,gl.size(),gg.size(),true,true);
  if(mode==null||!pkg.equals(device.getCurrentPackageName()))return null;
  return new PickerMode(directory,local,mode);
 }
 private boolean sameMode(PickerMode a,PickerMode b){return a!=null&&b!=null&&a.mode==b.mode&&sameDirectory(a.directory,b.directory,false)&&samePicker(a.action,b.action);}
 private PickerMode stablePickerMode(String pkg,PickerSelection selected,long end,PickerMode prior,boolean switched){
  PickerMode last=null;
  while(SystemClock.elapsedRealtime()<end){
   try{PickerMode current=pickerMode(pkg,selected);
    if(current!=null){
     if(prior==null){require(same(selected.title,current.directory.title.node)&&same(selected.list,current.directory.list.node));}
     else require(sameDirectory(prior.directory,current.directory,switched));
     if((!switched||current.mode==EpubImagePickerPolicy.Mode.LIST)&&sameMode(last,current))return current;
    }
    last=current;
   }catch(StaleObjectException stale){last=null;}
   SystemClock.sleep(150);
  }throw new AssertionError("EPUB_IMAGE_GATE");
 }
 private void pickerClick(String pkg,PickerProof owner,PickerProof hit,Rect scope,long end){
  require(pkg.equals(device.getCurrentPackageName())&&owner.node.o.isEnabled()&&owner.node.o.isClickable()&&hit.node.o.isEnabled()&&owner.shape.display()==hit.shape.display());
  EpubImagePickerPolicy.clickExactly(box(scope),owner.shape.box(),hit.shape.box(),()->{
   Point center=hit.node.o.getVisibleCenter();return new EpubImagePickerPolicy.Point(center.x,center.y);
  },()->box(hit.node.o.getVisibleBounds()),()->box(owner.node.o.getVisibleBounds()),center->{
   Point actual=new Point(center.x(),center.y());imageDeadline(end);owner.node.o.click(actual);
   return new EpubImagePickerPolicy.Point(actual.x,actual.y);
  });
 }
 private PickerMode ensurePickerList(String pkg,PickerSelection selected,long end){
  PickerMode stable=stablePickerMode(pkg,selected,end,null,false),fresh=pickerMode(pkg,selected);
  require(sameMode(stable,fresh));
  if(fresh.mode==EpubImagePickerPolicy.Mode.LIST)return fresh; // exact Grid-view inverse affordance
  pickerClick(pkg,fresh.action,fresh.action,fresh.directory.menu.node.b,end);
  // No repeated toggle or alternative picker. Await the actual inverse
  // action and freshly loaded exact directory list in the same root.
  return stablePickerMode(pkg,selected,end,fresh,true);
 }
 private static final class PickerFile{
  final PickerMode mode;final PickerProof row,title;final List<PickerProof> wrappers,excluded;
  PickerFile(PickerMode m,PickerProof r,PickerProof t,List<PickerProof> w,List<PickerProof> e){mode=m;row=r;title=t;wrappers=List.copyOf(w);excluded=List.copyOf(e);}
 }
 private PickerFile pickerFile(String pkg,PickerSelection selected,PickerMode mode,String id){
  PickerMode current=pickerMode(pkg,selected);if(!sameMode(mode,current))return null;
  PickerProof list=current.directory.list,title=pickerExactFileTitle(pkg,list,id);if(title==null)return null;
  PickerProof at=title,row=null;List<PickerProof> wrappers=new ArrayList<>();
  for(int depth=0;depth<4;depth++){
   UiObject2 parent=at.node.o.getParent();if(parent==null)return null;
   PickerProof next=pickerProof(List.of(parent),pkg,list.node.b);
   if(next==null||!pickerImmediate(pkg,next,at))return null;
   if(EpubImagePickerPolicy.res(next.shape,"item_root")){row=next;break;}
   if(!EpubImagePickerPolicy.LINEAR.equals(next.node.clazz)||next.node.res!=null&&!next.node.res.isEmpty()||next.shape.clickable()||next.shape.scrollable())return null;
   wrappers.add(next);at=next;
  }
  if(row==null||!pickerImmediate(pkg,list,row)||Rect.intersects(row.node.b,current.directory.appbar.node.b)||Rect.intersects(title.node.b,current.directory.appbar.node.b))return null;
  PickerProof rowProjection=pickerProof(row.node.o.findObjects(By.res("android:id/title")),pkg,row.node.b);
  if(!samePicker(title,rowProjection))return null;
  // Known preview and thumbnail siblings are not selection targets; if
  // any visible excluded branch overlaps the authorized title hit, refuse.
  EpubImagePickerPolicy.Point hit=EpubImagePickerPolicy.center(title.shape.box());List<PickerProof> excluded=new ArrayList<>();
  for(String key:List.of("icon","icon_mime","icon_thumb","icon_check","icon_profile_badge","preview_icon")){
   List<UiObject2> found=pickerResources(row.node.o,key);if(found.size()>1)return null;
   if(found.size()==1){
    PickerProof n=pickerAnyProof(found,pkg,row.node.b);if(n==null||n.node.b.contains(hit.x(),hit.y())||!pickerOwned(pkg,row,n))return null;excluded.add(n);
   }
  }
  List<UiObject2> androidIcon=row.node.o.findObjects(By.res("android:id/icon"));if(androidIcon.size()>1)return null;
  if(androidIcon.size()==1){PickerProof n=pickerAnyProof(androidIcon,pkg,row.node.b);if(n==null||n.node.b.contains(hit.x(),hit.y())||!pickerOwned(pkg,row,n))return null;excluded.add(n);}
  List<UiObject2> clickable=row.node.o.findObjects(By.clickable(true));if(clickable.size()>16)return null;
  int ownerCount=0;
  for(UiObject2 c:clickable){
   PickerProof candidate=pickerAnyProof(List.of(c),pkg,row.node.b);if(candidate==null)return null;
   if(c.equals(row.node.o)){if(!samePicker(row,candidate))return null;ownerCount++;continue;}
   int matches=0;for(PickerProof n:excluded)if(c.equals(n.node.o)&&samePicker(n,candidate))matches++;
   if(matches!=1||candidate.node.b.contains(hit.x(),hit.y()))return null; // no unreviewed clickable sibling
  }
  if(ownerCount!=1)return null;
  List<PickerProof> nodes=new ArrayList<>(List.of(row,title));nodes.addAll(wrappers);nodes.addAll(excluded);Set<Integer> hashes=new HashSet<>();
  for(PickerProof n:nodes)if(!hashes.add(n.hash)||n.shape.display()!=list.shape.display()||n.node.o.hashCode()!=n.hash)return null;
  if(!EpubImagePickerPolicy.row(pkg,id,list.shape,row.shape,title.shape,wrappers.stream().map(w->w.shape).toList(),true,true,true,true,true,current.mode==EpubImagePickerPolicy.Mode.LIST,true)
    ||!pkg.equals(device.getCurrentPackageName()))return null;
  return new PickerFile(current,row,title,wrappers,excluded);
 }
 private boolean samePickerFile(PickerFile a,PickerFile b){
  if(a==null||b==null||!sameMode(a.mode,b.mode)||!samePicker(a.row,b.row)||!samePicker(a.title,b.title)||a.wrappers.size()!=b.wrappers.size()||a.excluded.size()!=b.excluded.size())return false;
  for(int i=0;i<a.wrappers.size();i++)if(!samePicker(a.wrappers.get(i),b.wrappers.get(i)))return false;
  for(int i=0;i<a.excluded.size();i++)if(!samePicker(a.excluded.get(i),b.excluded.get(i)))return false;
  return true;
 }
 private void clickPickerFile(String pkg,PickerSelection selected,String id){
  require(EpubImagePickerPolicy.FILES.contains(id));long end=SystemClock.elapsedRealtime()+45000;
  PickerMode mode=ensurePickerList(pkg,selected,end);PickerFile last=null,stable=null;
  while(SystemClock.elapsedRealtime()<end){
   try{PickerFile at=pickerFile(pkg,selected,mode,id);if(samePickerFile(last,at)){stable=at;break;}last=at;}
   catch(StaleObjectException stale){last=null;}SystemClock.sleep(150);
  }
  require(stable!=null);PickerFile fresh=pickerFile(pkg,selected,mode,id);require(samePickerFile(stable,fresh));
  pickerClick(pkg,fresh.row,fresh.title,fresh.mode.directory.list.node.b,end);
 }
 private Node saveField(String pkg,String value){if(toolbarTitle(pkg)==null)return null;BySelector selector=By.pkg(pkg).res("android","title").clazz("android.widget.EditText");if(value!=null)selector.text(value);return unique(device.findObjects(selector),screen(),false);}
 private Node saveButton(String pkg){if(toolbarTitle(pkg)==null)return null;List<UiObject2> nodes=device.findObjects(By.pkg(pkg).res("android","button1"));Node n=unique(nodes,screen(),true);return n!=null&&("Save".equals(n.text)||"SAVE".equals(n.text))?n:null;}
 private EpubImageDelivery.ExpectedCounts expectedDelivery;
 private void checkDelivery(){require(expectedDelivery!=null&&expectedDelivery.exact(reads(VALID),reads(INVALID)));}
 private void choose(String id)throws Exception{trace.stage(PICKER_ACTION);noPngPregrant();require(expectedDelivery==null&&(VALID.equals(id)||INVALID.equals(id)));expectedDelivery=new EpubImageDelivery.ExpectedCounts(VALID.equals(id),reads(VALID),reads(INVALID));clickImageAction();trace.stage(PICKER_FOREGROUND);String pkg=pickerForeground();trace.stage(PICKER_ROOT);PickerSelection selected=rootPicker(pkg);trace.stage(PICKER_INPUT);clickPickerFile(pkg,selected,id);trace.stage(PICKER_READ_GRANT);long end=SystemClock.elapsedRealtime()+45000;boolean ready=false;while(SystemClock.elapsedRealtime()<end){long v=reads(VALID),w=reads(INVALID);require(expectedDelivery.possible(v,w));if(APP.equals(device.getCurrentPackageName())&&grant(id,Intent.FLAG_GRANT_READ_URI_PERMISSION)&&expectedDelivery.exact(v,w)){ready=true;break;}SystemClock.sleep(100);}require(ready); /* DocumentsUI may assign temporary write flags independently; provider source is read-only, no persistence requested. */String other=id.equals(VALID)?INVALID:VALID;require(!grant(other,Intent.FLAG_GRANT_READ_URI_PERMISSION));checkDelivery();require(app.getContentResolver().getPersistedUriPermissions().stream().noneMatch(p->uri(VALID).equals(p.getUri())||uri(INVALID).equals(p.getUri())));}
 private Node message(String expected){Node box=editor(By.res("editor_message"),false);if(box==null)return null;if(expected.equals(box.o.getText()))return box;return unique(box.o.findObjects(By.pkg(APP).text(expected)),box.b,false);}
 private void status(String expected,String state){await(()->message(expected),45000);await(()->editor(By.res("editor_save_state").text(state),false),45000);}
 private byte[] save(String filename,String expectedState)throws Exception{trace.stage(SAVE_ACTION);Set<String> before=outputs();clickOne(()->editor(By.res("editor_save_copy"),true));trace.stage(SAVE_PICKER);String pkg=pickerForeground();rootPicker(pkg);trace.stage(SAVE_FILENAME);Supplier<Node> field=()->saveField(pkg,null);Node f=await(field,15000),fresh=field.get();require(same(f,fresh)&&fresh.o.isEnabled());fresh.o.setText(filename);await(()->saveField(pkg,filename),10000);clickOne(()->saveField(pkg,filename)!=null?saveButton(pkg):null);trace.stage(SAVE_VERIFY);status(SAVED_MESSAGE,expectedState);Set<String> after=outputs();require(after.containsAll(before));after.removeAll(before);require(after.size()==1);String id=after.iterator().next();require(filename.equals(ctl("name",id).getString("name"))&&grant(id,Intent.FLAG_GRANT_READ_URI_PERMISSION)&&grant(id,Intent.FLAG_GRANT_WRITE_URI_PERMISSION));byte[] b=independent(id);require(Arrays.equals(b,direct(uri(id))));outputId=id;checkDelivery();return b;}
 private String outputId;
 static Map<String,byte[]> parts(byte[] b)throws IOException{Map<String,byte[]> m=new LinkedHashMap<>();int total=0;try(ZipInputStream z=new ZipInputStream(new ByteArrayInputStream(b))){for(ZipEntry e;(e=z.getNextEntry())!=null;){if(e.isDirectory()||m.size()>=16||m.containsKey(e.getName()))throw new IOException("ZIP_INVENTORY");ByteArrayOutputStream o=new ByteArrayOutputStream();byte[] buf=new byte[8192];for(int n;(n=z.read(buf))!=-1;){if(n<=0||n>CAP-total)throw new IOException("ZIP_BOUND");total+=n;o.write(buf,0,n);}m.put(e.getName(),o.toByteArray());}}return m;}
 private void verify(byte[] bytes)throws Exception{Map<String,byte[]> before=parts(original),after=parts(bytes);require(before.size()==8&&before.keySet().equals(after.keySet()));for(String name:before.keySet()){if("OEBPS/chart.png".equals(name))require(Arrays.equals(png,after.get(name)));else if(!"OEBPS/content.opf".equals(name))require(Arrays.equals(before.get(name),after.get(name)));}}
 private void sourceUnchanged()throws Exception{trace.stage(SOURCE_UNCHANGED);checkDelivery();require(Arrays.equals(original,independent(BOOK))&&Arrays.equals(original,independent(REFUSAL_BOOK))&&Arrays.equals(png,independent(VALID))&&Arrays.equals(wrong,independent(INVALID)));checkDelivery();}
 private void retain(String name,byte[] output)throws IOException{trace.stage(EVIDENCE);require(name.equals("epub-image-output.epub")||name.equals("epub-image-refusal-output.epub"));File root=app.getExternalFilesDir("qa-junit-results");require(root!=null&&(root.isDirectory()||root.mkdirs()));File f=new File(root,name);require(f.createNewFile());try(FileOutputStream s=new FileOutputStream(f)){s.write(output);s.getFD().sync();}}
 @Test public void actualPngReplaceSaveCopyReopen()throws Exception{try{identity();trace.stage(LAUNCH_ORIGINAL);launch(BOOK,original,BOOK);visibleOriginal();choose(VALID);trace.stage(APPLIED);status(APPLIED_MESSAGE,"Unsaved changes");trace.stage(EDITED_PIXELS);pixels(replacement,originalImage);byte[] output=save(OUTPUT,"Verified copy saved");trace.stage(OUTPUT_VERIFY);verify(output);trace.stage(REOPEN);launch(outputId,output,OUTPUT);trace.stage(REOPEN_PIXELS);reveal(()->editor(By.text("Fixture Book"),false));reveal(()->editor(By.text("OEBPS/one.xhtml"),false));reveal(()->editor(By.text("اللغة العربية — اختبار"),false));pixels(replacement,originalImage);sourceUnchanged();retain("epub-image-output.epub",output);checkDelivery();trace.stage(COMPLETE);}catch(Exception|AssertionError failure){throw new AssertionError("EPUB_IMAGE_GATE");}}
 @Test public void actualWrongDimensionsRefused()throws Exception{try{identity();trace.stage(LAUNCH_ORIGINAL);launch(REFUSAL_BOOK,original,REFUSAL_BOOK);visibleOriginal();Set<String> before=outputs();choose(INVALID);trace.stage(REFUSED);status(REFUSED_MESSAGE,"Original unchanged");trace.stage(UNCHANGED_PIXELS);pixels(originalImage,replacement);require(outputs().equals(before));byte[] noOp=save(REFUSAL_OUTPUT,"Original unchanged");trace.stage(OUTPUT_VERIFY);require(Arrays.equals(original,noOp));sourceUnchanged();retain("epub-image-refusal-output.epub",noOp);checkDelivery();trace.stage(COMPLETE);}catch(Exception|AssertionError failure){throw new AssertionError("EPUB_IMAGE_GATE");}}
}
