package org.example.officeshell.uiqa;
import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import android.app.UiAutomation;
import java.util.ArrayDeque;
import java.util.concurrent.TimeUnit;

/** Internal real Android semantic smoke, no host screenshots or simulated results. */
public final class OfficeUiInstrumentation extends Instrumentation {
    private static final String PKG="org.example.officeshell.office.qa";
    private UiAutomation ui;
    private final StringBuilder log=new StringBuilder();
    @Override public void onCreate(Bundle args) {super.onCreate(args);start();}
    @Override public void onStart(){
        try{
            ui=getUiAutomation();
            Intent start=new Intent().setClassName(PKG,"org.example.officeshell.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK);
            Activity activity=startActivitySync(start);
            check(activity!=null,"target Activity launched");
            int width=activity.getResources().getConfiguration().screenWidthDp;
            float scale=activity.getResources().getConfiguration().fontScale;
            int dir=activity.getResources().getConfiguration().getLayoutDirection();
            log.append("screenWidthDp=").append(width).append(" fontScale=").append(scale).append(" direction=").append(dir).append('\n');
            boolean expanded=width>=720&&(scale<1.30f||width>=900);
            requireTag(expanded?"expanded_navigation_rail":"compact_navigation_bar");
            requireTag("nav_home");requireTag("nav_files");requireTag("open_document");requireTag("new_text");
            check(!existsTag(expanded?"compact_navigation_bar":"expanded_navigation_rail"),"only one navigation mode");
            click("nav_files");
            requireText("Your files");
            requireText("Recent files");
            requireTag("files_open_document");
            click("nav_home");requireTag("open_document");
            click("new_text");requireTag("office_editor");requireTag("document_name");requireTag("editor_save_copy");
            requireText("Original unchanged");
            AccessibilityNodeInfo edit=waitEditable();
            Bundle text=new Bundle();text.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"مرحبا / native test");
            check(edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,text),"native text input action");
            requireText("Unsaved changes");
            requireText("Undo");
            clickText("Undo");requireText("Unsaved changes"); // revision remains edited, original safe
            log.append("PASS semantic smoke (no export/real file modification)\n");
            Bundle result=new Bundle();result.putString("stream",log.toString());finish(Activity.RESULT_OK,result);
        }catch(Throwable failure){
            log.append("FAIL: ").append(failure.getMessage()).append('\n');
            Bundle result=new Bundle();result.putString("stream",log.toString());finish(Activity.RESULT_CANCELED,result);
        }
    }
    private void check(boolean okay,String what){if(!okay)throw new AssertionError(what);log.append("PASS ").append(what).append('\n');}
    private AccessibilityNodeInfo find(String value,boolean tag,boolean editable){
        AccessibilityNodeInfo root=ui.getRootInActiveWindow();if(root==null)return null;
        ArrayDeque<AccessibilityNodeInfo> q=new ArrayDeque<>();q.add(root);
        while(!q.isEmpty()){
            AccessibilityNodeInfo n=q.removeFirst();
            String id=n.getViewIdResourceName();
            if(editable&&n.isEditable())return n;
            if(tag&&id!=null&&(id.equals(value)||id.endsWith("/"+value)))return n;
            if(!tag&&n.getText()!=null&&value.contentEquals(n.getText()))return n;
            for(int i=0;i<n.getChildCount();i++){AccessibilityNodeInfo child=n.getChild(i);if(child!=null)q.add(child);}
        }return null;
    }
    private AccessibilityNodeInfo waitNode(String value,boolean tag,boolean editable){
        long end=SystemClock.uptimeMillis()+TimeUnit.SECONDS.toMillis(40);
        do{AccessibilityNodeInfo n=find(value,tag,editable);if(n!=null)return n;SystemClock.sleep(250);}while(SystemClock.uptimeMillis()<end);
        throw new AssertionError("Missing accessibility node: "+value);
    }
    private boolean existsTag(String tag){return find(tag,true,false)!=null;}
    private void requireTag(String tag){waitNode(tag,true,false);log.append("PASS tag ").append(tag).append('\n');}
    private void requireText(String text){waitNode(text,false,false);log.append("PASS visible text ").append(text).append('\n');}
    private AccessibilityNodeInfo waitEditable(){return waitNode("editable text field",false,true);}
    private void click(String tag){clickNode(waitNode(tag,true,false));}
    private void clickText(String text){clickNode(waitNode(text,false,false));}
    private void clickNode(AccessibilityNodeInfo node){
        for(int i=0;node!=null&&i<6;i++,node=node.getParent())if(node.isClickable()&&node.performAction(AccessibilityNodeInfo.ACTION_CLICK))return;
        throw new AssertionError("Node has no clickable ancestor");
    }
}
