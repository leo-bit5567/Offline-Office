package qa.officeshell.labqa;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.view.accessibility.*;
import android.webkit.WebView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;
import androidx.test.uiautomator.*;
import org.junit.*;
import org.junit.runner.RunWith;
import java.io.FileInputStream;
import java.util.*;
import java.util.concurrent.*;
import static qa.officeshell.labqa.XlsxHostControlTrace.Stage.*;

/** Uses only the exact QA synthetic activity and prior actual workbook's native provider identity.
 * No product DOM/data reads, no guessed coordinates, no synthetic workbook pass. */
@RunWith(AndroidJUnit4.class)
public final class XlsxHostControlTest {
    private static final String APP=ControlProvider.CANDIDATE,QA="qa.officeshell.labqa.junit",WEB="android.webkit.WebView";
    private Instrumentation instr;private UiAutomation automation;private UiDevice device;private Context target;
    @Rule public final XlsxHostControlTrace trace=new XlsxHostControlTrace();
    private static void require(boolean value){if(!value)throw new AssertionError("XLSX_HOST_CONTROL_REFUSED");}
    private static boolean eq(CharSequence s,String wanted){return s!=null&&s.length()<=256&&wanted.contentEquals(s);}
    private Rect screen(){return new Rect(0,0,device.getDisplayWidth(),device.getDisplayHeight());}
    private static Rect bounds(AccessibilityNodeInfo n){Rect b=new Rect();n.getBoundsInScreen(b);return b;}
    private static boolean inside(Rect inner,Rect outer){return inner!=null&&outer!=null&&!inner.isEmpty()&&outer.contains(inner);}
    private static boolean supports(AccessibilityNodeInfo n,int action){for(AccessibilityNodeInfo.AccessibilityAction a:n.getActionList())if(a.getId()==action)return true;return false;}
    private void exactTarget()throws Exception{
        PackageManager pm=target.getPackageManager();
        PackageInfo p=pm.getPackageInfo(APP,PackageManager.GET_PERMISSIONS|PackageManager.GET_SIGNING_CERTIFICATES);
        require(APP.equals(target.getPackageName())&&APP.equals(p.packageName)&&p.getLongVersionCode()==9L);
        List<String> permissions=Arrays.asList(p.requestedPermissions==null?new String[0]:p.requestedPermissions);
        require(!permissions.contains("android.permission.INTERNET")&&!permissions.contains("android.permission.ACCESS_NETWORK_STATE"));
        String sha=InstrumentationRegistry.getArguments().getString("expectedSha"),sig=InstrumentationRegistry.getArguments().getString("expectedSignerSha");
        require(sha!=null&&sha.matches("[a-f0-9]{64}")&&sig!=null&&sig.matches("[a-f0-9]{64}"));
        try(FileInputStream f=new FileInputStream(p.applicationInfo.sourceDir)){require(sha.equals(DocxSmokeTest.sha(DocxIndependent.read(f,64*1024*1024))));}
        require(p.signingInfo!=null&&p.signingInfo.getApkContentsSigners().length==1&&sig.equals(DocxSmokeTest.sha(p.signingInfo.getApkContentsSigners()[0].toByteArray())));
        PackageInfo q=instr.getContext().getPackageManager().getPackageInfo(QA,PackageManager.GET_PERMISSIONS);
        List<String> qaPermissions=Arrays.asList(q.requestedPermissions==null?new String[0]:q.requestedPermissions);
        require(!qaPermissions.contains("android.permission.INTERNET")&&!qaPermissions.contains("android.permission.ACCESS_NETWORK_STATE"));
    }
    private static boolean syntheticXlsx(Intent i){
        if(i==null||!Intent.ACTION_VIEW.equals(i.getAction())||!XlsxQaProvider.MIME.equals(i.getType())||i.getData()==null)return false;
        Uri u=i.getData();List<String> p=u.getPathSegments();
        return p.size()==2&&"document".equals(p.get(0))&&QaLaunchProtocol.validXlsxId(p.get(1))&&u.equals(XlsxQaProvider.uri(p.get(1)))&&(i.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0;
    }
    private static void webViews(View view,ArrayList<WebView> out,int[] count,int depth){
        require(view!=null&&depth<=40&&++count[0]<=1024);
        if(view instanceof WebView){out.add((WebView)view);return;}
        if(view instanceof ViewGroup){ViewGroup g=(ViewGroup)view;for(int i=0;i<g.getChildCount();i++)webViews(g.getChildAt(i),out,count,depth+1);}
    }
    /** The original XLSX case must actually have created a native WebView in this target process.
     * A selected but not loaded system provider is not accepted as same-provider proof. */
    private String targetProvider()throws Exception{
        require(APP.equals(device.getCurrentPackageName()));
        FutureTask<String> result=new FutureTask<>(()->{
            ArrayList<Activity> own=new ArrayList<>();
            for(Activity a:ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED))
                if(APP.equals(a.getPackageName())&&"org.example.officeshell.MainActivity".equals(a.getClass().getName()))own.add(a);
            if(own.size()!=1)return null;Activity a=own.get(0);
            Intent intent=a.getIntent();
            if(!a.hasWindowFocus()||!syntheticXlsx(intent))return null;
            if(!XlsxHostControlIdentity.readGrant((intent.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0,
                    a.checkUriPermission(intent.getData(),android.os.Process.myPid(),android.os.Process.myUid(),Intent.FLAG_GRANT_READ_URI_PERMISSION)))return null;
            ArrayList<WebView> views=new ArrayList<>();webViews(a.getWindow().getDecorView(),views,new int[]{0},0);
            if(views.size()!=1)return null;WebView w=views.get(0);
            if(!w.isAttachedToWindow()||!APP.equals(w.getContext().getPackageName()))return null;
            return XlsxHostControlIdentity.tag(WebView.getCurrentWebViewPackage());
        });
        require(new Handler(Looper.getMainLooper()).post(result));
        String provider;
        try{provider=result.get(5,TimeUnit.SECONDS);}finally{result.cancel(false);}
        require(APP.equals(device.getCurrentPackageName())&&provider!=null);return provider;
    }
    private static final String OFFSCREEN="AccessibilityNodeInfo.offscreen";
    private static XlsxHostControlIdentity.Offscreen offscreen(AccessibilityNodeInfo n){
        try{
            Bundle e=n.getExtras();boolean present=e!=null&&e.containsKey(OFFSCREEN);
            return XlsxHostControlIdentity.offscreen(present,present?e.get(OFFSCREEN):null);
        }catch(RuntimeException malformed){return XlsxHostControlIdentity.Offscreen.MALFORMED;}
    }
    private enum Kind { STATUS, BUTTON, MARKER, CELL, ZERO_MARKER, ZERO_CELL }
    private static final class Node {
        final AccessibilityNodeInfo n;final Rect box,web;final int window;final List<XlsxHostControlIdentity.Offscreen> projectionPath;
        Node(AccessibilityNodeInfo n,Rect web,List<XlsxHostControlIdentity.Offscreen> projectionPath){this.n=n;box=bounds(n);this.web=web==null?null:new Rect(web);window=n.getWindowId();this.projectionPath=List.copyOf(projectionPath);}
        boolean same(Node other){return other!=null&&window==other.window&&n.equals(other.n)&&box.equals(other.box)&&Objects.equals(web,other.web)&&projectionPath.equals(other.projectionPath);}
        boolean visibleNow(){
            XlsxHostControlIdentity.Offscreen projection=offscreen(n);
            return XlsxHostControlIdentity.visibleProjection(n.isVisibleToUser(),projection)&&projectionPath.get(projectionPath.size()-1)==projection&&window==n.getWindowId()&&box.equals(bounds(n));
        }
    }
    private static final class Scan {int count,webs;boolean invalid,webFocused;final List<Node> matches=new ArrayList<>();}
    private void scan(AccessibilityNodeInfo n,int window,Rect outer,Rect web,Kind kind,String expected,Boolean focused,Scan scan,int depth,boolean ancestorVisible,List<XlsxHostControlIdentity.Offscreen> ancestorProjection){
        if(n==null||depth>32||++scan.count>512){scan.invalid=true;return;}
        if(n.getWindowId()!=window||!eq(n.getPackageName(),QA)){scan.invalid=true;return;}
        Rect box=bounds(n);Rect here=web;
        XlsxHostControlIdentity.Offscreen projection=offscreen(n);
        boolean visible=ancestorVisible&&XlsxHostControlIdentity.visibleProjection(n.isVisibleToUser(),projection);
        List<XlsxHostControlIdentity.Offscreen> path=new ArrayList<>(ancestorProjection);path.add(projection);
        if(eq(n.getClassName(),WEB)){if(here!=null){scan.invalid=true;return;}scan.webs++;here=box;}
        boolean inWeb=here!=null;
        if(inWeb&&(n.isFocused()||n.isAccessibilityFocused()))scan.webFocused=true;
        boolean match=switch(kind){
            case STATUS->!inWeb&&eq(n.getClassName(),"android.widget.TextView")&&eq(n.getContentDescription(),expected);
            case BUTTON->!inWeb&&eq(n.getClassName(),"android.widget.Button")&&eq(n.getText(),expected)&&n.isEnabled()&&n.isClickable()&&supports(n,AccessibilityNodeInfo.ACTION_CLICK);
            case MARKER->inWeb&&!n.isEditable()&&!eq(n.getClassName(),WEB)&&(eq(n.getText(),expected)||eq(n.getContentDescription(),expected));
            case ZERO_MARKER->eq(n.getText(),XlsxHostControlActivity.MARKER)||eq(n.getContentDescription(),XlsxHostControlActivity.MARKER);
            case ZERO_CELL->eq(n.getText(),XlsxHostControlActivity.CELL)||eq(n.getContentDescription(),XlsxHostControlActivity.CELL)||eq(n.getHintText(),XlsxHostControlActivity.CELL);
            case CELL->inWeb&&eq(n.getClassName(),"android.widget.EditText")&&n.isEditable()&&n.isEnabled()&&
                    (eq(n.getContentDescription(),XlsxHostControlActivity.CELL)||eq(n.getHintText(),XlsxHostControlActivity.CELL))&&eq(n.getText(),expected)&&(focused==null||n.isFocused()==focused);
        };
        if(match){if(!visible||!inside(box,outer)||(inWeb&&(!inside(here,outer)||!inside(box,here)))){scan.invalid=true;return;}scan.matches.add(new Node(n,here,path));}
        int children=n.getChildCount();if(children<0||children>512-scan.count){scan.invalid=true;return;}
        for(int i=0;i<children;i++){scan(n.getChild(i),window,outer,here,kind,expected,focused,scan,depth+1,visible,path);if(scan.invalid)return;}
        if(n.getChildCount()!=children)scan.invalid=true;
    }
    private Node read(Kind kind,String expected,Boolean focused){
        if(!QA.equals(device.getCurrentPackageName()))return null;
        AccessibilityNodeInfo root=automation.getRootInActiveWindow();if(root==null||!eq(root.getPackageName(),QA))return null;
        Rect b=bounds(root);if(!inside(b,screen()))return null;
        Scan s=new Scan();scan(root,root.getWindowId(),b,null,kind,expected,focused,s,0,true,List.of());
        if(s.invalid||s.matches.size()!=1||((kind==Kind.MARKER||kind==Kind.CELL)&&s.webs!=1)||!QA.equals(device.getCurrentPackageName()))return null;
        Node result=s.matches.get(0);return result.visibleNow()?result:null;
    }
    private boolean emptyLockedWeb(String receipt){
        if(!QA.equals(device.getCurrentPackageName()))return false;
        Node before=read(Kind.STATUS,receipt,null);if(before==null)return false;
        AccessibilityNodeInfo root=automation.getRootInActiveWindow();if(root==null||!eq(root.getPackageName(),QA)||root.getWindowId()!=before.window)return false;
        Rect b=bounds(root);if(!inside(b,screen()))return false;
        Scan marker=new Scan(),cell=new Scan();
        scan(root,root.getWindowId(),b,null,Kind.ZERO_MARKER,null,null,marker,0,true,List.of());
        scan(root,root.getWindowId(),b,null,Kind.ZERO_CELL,null,null,cell,0,true,List.of());
        Node after=read(Kind.STATUS,receipt,null);
        return !marker.invalid&&!cell.invalid&&marker.matches.isEmpty()&&cell.matches.isEmpty()&&marker.webs==0&&cell.webs==0&&
                !marker.webFocused&&!cell.webFocused&&before.same(after)&&QA.equals(device.getCurrentPackageName());
    }
    private Node await(Kind kind,String expected,Boolean focused,long wait){
        long end=SystemClock.uptimeMillis()+wait;
        do{try{Node a=read(kind,expected,focused),b=read(kind,expected,focused);if(a!=null&&a.same(b)&&b.visibleNow()&&SystemClock.uptimeMillis()<end)return b;}catch(RuntimeException stale){/* reads only */}
            SystemClock.sleep(100);
        }while(SystemClock.uptimeMillis()<end);
        require(false);return null;
    }
    private void action(Kind kind,String expected,Boolean focused,int action,Bundle args){
        Node before=await(kind,expected,focused,4000);
        require(before.n.refresh()&&before.visibleNow()&&QA.equals(device.getCurrentPackageName()));
        Node fresh=read(kind,expected,focused);
        require(before.same(fresh)&&fresh.n.refresh()&&fresh.visibleNow()&&fresh.same(read(kind,expected,focused))&&fresh.n.isEnabled()&&supports(fresh.n,action));
        require(QA.equals(device.getCurrentPackageName())&&fresh.visibleNow()&&fresh.n.performAction(action,args));
    }
    private void visibleRaster(String marker){
        Node before=await(Kind.MARKER,marker,null,6000);
        require(before.n.refresh()&&before.visibleNow()&&before.same(read(Kind.MARKER,marker,null)));
        Bitmap shot=automation.takeScreenshot();
        require(shot!=null);
        try{
            Rect b=before.box;require(shot.getWidth()==device.getDisplayWidth()&&shot.getHeight()==device.getDisplayHeight()&&inside(b,screen())&&inside(b,before.web)&&((long)b.width()*b.height())<=250000L);
            int blue=0;for(int y=b.top;y<b.bottom;y++)for(int x=b.left;x<b.right;x++){
                int p=shot.getPixel(x,y),r=Color.red(p),g=Color.green(p),bl=Color.blue(p);
                if(bl>=110&&bl>r+40&&bl>g+35)blue++;
            }
            require(blue>=8);
            Node after=read(Kind.MARKER,marker,null);require(before.same(after)&&after.visibleNow()&&QA.equals(device.getCurrentPackageName()));
        }finally{shot.recycle();}
    }
    @Test public void actualSameProviderNativeZeroPositiveControl()throws Exception{
        instr=InstrumentationRegistry.getInstrumentation();target=instr.getTargetContext();device=UiDevice.getInstance(instr);automation=instr.getUiAutomation();
        trace.stage(TARGET_PROVIDER);exactTarget();String provider=targetProvider();require(provider.equals(targetProvider()));
        String nonce=UUID.randomUUID().toString().replace("-","");
        trace.stage(CONTROL_LAUNCH);XlsxHostControlLaunch.run(automation,nonce);
        try{
            trace.stage(ZERO_SLOT);String zero=XlsxHostControlIdentity.receipt(nonce,provider,"ZERO");await(Kind.STATUS,zero,null,8000);
            require(emptyLockedWeb(zero));
            trace.stage(EXPAND);action(Kind.BUTTON,XlsxHostControlActivity.EXPAND,null,AccessibilityNodeInfo.ACTION_CLICK,null);
            trace.stage(CONTROL_READY);await(Kind.STATUS,XlsxHostControlIdentity.receipt(nonce,provider,"READY"),null,30000);
            trace.stage(VISIBLE_TEXT);visibleRaster(XlsxHostControlActivity.MARKER);await(Kind.CELL,"1",null,6000);
            trace.stage(INPUT_ACTION);action(Kind.CELL,"1",null,AccessibilityNodeInfo.ACTION_CLICK,null);
            await(Kind.CELL,"1",true,6000);
            Bundle args=new Bundle();args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"10");
            action(Kind.CELL,"1",true,AccessibilityNodeInfo.ACTION_SET_TEXT,args);
            await(Kind.CELL,"10",true,6000);
            trace.stage(INPUT_VERIFIED);action(Kind.BUTTON,XlsxHostControlActivity.VERIFY,null,AccessibilityNodeInfo.ACTION_CLICK,null);
            await(Kind.STATUS,XlsxHostControlIdentity.receipt(nonce,provider,"VERIFIED"),null,8000);
            await(Kind.CELL,"10",null,6000);visibleRaster(XlsxHostControlActivity.MARKER);
            trace.stage(COMPLETE);
        }finally{
            if(QA.equals(device.getCurrentPackageName())){
                try{boolean owned=false;for(String phase:List.of("ZERO","READY","VERIFIED"))if(read(Kind.STATUS,XlsxHostControlIdentity.receipt(nonce,provider,phase),null)!=null)owned=true;
                    if(owned&&QA.equals(device.getCurrentPackageName()))device.pressBack();
                }catch(RuntimeException ignored){/* exact synthetic owned runner handles cleanup */}
            }
        }
    }
}
