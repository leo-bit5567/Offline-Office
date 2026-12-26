package qa.officeshell.labqa;

import android.graphics.Rect;
import android.os.SystemClock;
import androidx.test.uiautomator.UiDevice;
import java.util.*;
import static qa.officeshell.labqa.QaTrace.Reason.*;

/** Exact native Compose controls and source-backed DocumentsUI root/filename/
 * confirmation IDs, exercised only through direct positive AX actions. */
final class QaSemanticNative {
    private final QaSemanticAx ax;private final UiDevice device;
    private static final String APP=QaSemanticAx.APP;
    QaSemanticNative(QaSemanticAx ax,UiDevice device){this.ax=ax;this.device=device;}
    private static QaSemanticAx.Choice no(QaTrace.Reason r){return QaSemanticAx.Choice.no(r);}
    private static QaSemanticAx.Node tagged(QaSemanticAx.Tree t,String id){return t.one(n->id.equals(n.id));}
    private static QaSemanticAx.Node exactLabel(QaSemanticAx.Tree t,QaSemanticAx.Node owner,String value){
        if(owner==null||!t.visible(owner))return null;
        if(value.equals(owner.text))return owner;
        return t.one(n->n.under(owner)&&t.visible(n)&&value.equals(n.text));
    }
    private static List<QaSemanticAx.Node> appBase(QaSemanticAx.Tree t,String name){
        QaSemanticAx.Node editor=tagged(t,"office_editor"),title=tagged(t,"document_name");
        if(!t.visible(editor)||!t.visible(title)||!title.under(editor)||
            !t.visible(t.web)||!t.web.under(editor)||!QaSemanticAx.inside(t.web.box,editor.box))return null;
        QaSemanticAx.Node label=exactLabel(t,title,name);if(label==null)return null;
        return new ArrayList<>(List.of(editor,title,label));
    }
    private static boolean appendTag(QaSemanticAx.Tree t,List<QaSemanticAx.Node> w,String id,String value){
        QaSemanticAx.Node n=tagged(t,id);
        if(!t.visible(n)||!n.under(w.get(0)))return false;
        QaSemanticAx.Node label=exactLabel(t,n,value);if(label==null)return false;
        w.add(n);w.add(label);return true;
    }
    private static boolean appendRecovery(QaSemanticAx.Tree t,List<QaSemanticAx.Node> w,String value){
        QaSemanticAx.Node n=t.one(x->x.under(w.get(0))&&value.equals(x.text));
        if(!t.visible(n))return false;w.add(n);return true;
    }
    private QaSemanticAx.Choice appObserve(QaSemanticAx.Tree t,String name,String tag,String value){
        List<QaSemanticAx.Node> witnesses=appBase(t,name);
        if(witnesses==null||!(tag==null?appendRecovery(t,witnesses,value):appendTag(t,witnesses,tag,value)))return no(CONTROL_LABEL);
        return QaSemanticAx.Choice.ok("native",witnesses,null);
    }
    void state(String name,String value){ax.run(APP,t->appObserve(t,name,"editor_save_state",value),false,null,CONTROL_LABEL);}
    void message(String name,String value,QaTrace.Reason missing){ax.run(APP,t->appObserve(t,name,"editor_message",value),false,null,missing);}
    void recovery(String name,String value){ax.run(APP,t->appObserve(t,name,null,value),false,null,CONTROL_LABEL);}
    void save(String name){
        ax.run(APP,t->{
            List<QaSemanticAx.Node> w=appBase(t,name);
            if(w==null||!appendTag(t,w,"editor_save_state","Unsaved changes")||
                !appendRecovery(t,w,"Private recovery verified")||!t.find(n->"editor_progress".equals(n.id)&&n.under(w.get(0))).isEmpty()||
                !appendTag(t,w,"editor_save_copy","Save copy"))return no(CONTROL_DISABLED);
            QaSemanticAx.Node n=tagged(t,"editor_save_copy");
            if(n==null||!n.actionable(false))return no(SEMANTIC_ACTION_UNAVAILABLE);
            return QaSemanticAx.Choice.ok("save",w,n);
        },true,null,CONTROL_DISABLED);
    }
    private static boolean pickerPackage(String p){return "com.android.documentsui".equals(p)||"com.google.android.documentsui".equals(p);}
    String pickerForeground(){
        long end=SystemClock.elapsedRealtime()+30000;String before=null;
        do{
            String pkg=device.getCurrentPackageName();
            if(pickerPackage(pkg)&&pkg.equals(before))return pkg;
            before=pkg;SystemClock.sleep(150);
        }while(SystemClock.elapsedRealtime()<end);
        QaTrace.require(false,PICKER_ROOT_MISSING);return null;
    }
    private static List<QaSemanticAx.Node> roots(QaSemanticAx.Tree t){return t.find(n->(t.pkg+":id/roots_list").equals(n.id));}
    private static QaSemanticAx.Choice pickerRoot(QaSemanticAx.Tree t,boolean allowDrawer){
        if(!pickerPackage(t.pkg))return no(PICKER_ROOT_MISSING);
        List<QaSemanticAx.Node> lists=roots(t);
        if(lists.isEmpty()&&allowDrawer){
            QaSemanticAx.Node n=t.one(x->"Open navigation drawer".equals(x.desc)||"Show roots".equals(x.desc));
            if(!t.visible(n)||!n.actionable(false))return no(PICKER_ROOT_MISSING);
            return QaSemanticAx.Choice.ok("drawer",List.of(n),n);
        }
        if(lists.size()!=1)return no(PICKER_ROOT_MISSING);
        QaSemanticAx.Node list=lists.get(0);
        QaSemanticAx.Node label=t.one(n->n.under(list)&&"android:id/title".equals(n.id)&&OutputProvider.TITLE.equals(n.text));
        if(!t.visible(list)||!t.visible(label)||!QaSemanticAx.inside(label.box,list.box))return no(PICKER_ROOT_MISSING);
        List<QaSemanticAx.Node> chain=new ArrayList<>(List.of(list,label));
        QaSemanticAx.Node n=label;
        for(int depth=0;n!=null&&depth<=3;depth++,n=n.parent){
            if(!t.visible(n)||!QaSemanticAx.inside(n.box,list.box)||!QaSemanticAx.inside(label.box,n.box)||n.ax.equals(list.ax)||n.box.equals(list.box))return no(PICKER_ROOT_MISSING);
            chain.add(n);
            if(!n.clickable)continue;
            if(!n.actionable(false))return no(SEMANTIC_ACTION_UNAVAILABLE);
            if(depth>0){
                QaSemanticAx.Node row=n;
                List<QaSemanticAx.Node> titles=t.find(x->x.under(row)&&"android:id/title".equals(x.id));
                if(titles.size()!=1||!titles.get(0).ax.equals(label.ax))return no(PICKER_ROOT_MISSING);
            }
            return QaSemanticAx.Choice.ok("root",chain,n);
        }
        return no(PICKER_ROOT_MISSING);
    }
    void selectRoot(String pkg){
        String kind=ax.run(pkg,t->pickerRoot(t,true),true,null,PICKER_ROOT_MISSING);
        if("drawer".equals(kind))ax.run(pkg,t->pickerRoot(t,false),true,null,PICKER_ROOT_MISSING);
        else QaTrace.require("root".equals(kind),PICKER_ROOT_MISSING);
    }
    private static QaSemanticAx.Node filename(QaSemanticAx.Tree t,String expected){
        if(!pickerPackage(t.pkg)||!roots(t).isEmpty())return null;
        QaSemanticAx.Node n=t.one(x->"android.widget.EditText".equals(x.cls));
        return t.visible(n)&&"android:id/title".equals(n.id)&&n.actionable(true)&&(expected==null||expected.equals(n.text))?n:null;
    }
    void setFilename(String pkg,String name){
        ax.run(pkg,t->{QaSemanticAx.Node n=filename(t,null);return n==null?no(CONTROL_MISSING):QaSemanticAx.Choice.ok("filename",List.of(n),n);},false,name,CONTROL_MISSING);
    }
    void checkFilename(String pkg,String name){
        ax.run(pkg,t->{QaSemanticAx.Node n=filename(t,name);return n==null?no(SEMANTIC_VALUE_MISMATCH):QaSemanticAx.Choice.ok("filename",List.of(n),null);},false,null,SEMANTIC_VALUE_MISMATCH);
    }
    void confirm(String pkg,String name){
        ax.run(pkg,t->{
            QaSemanticAx.Node field=filename(t,name),n=tagged(t,"android:id/button1");
            if(field==null||!t.visible(n)||!n.actionable(false)||!("Save".equals(n.text)||"SAVE".equals(n.text))||Rect.intersects(field.box,n.box))return no(CONTROL_MISSING);
            return QaSemanticAx.Choice.ok("confirm",List.of(field,n),n);
        },true,null,CONTROL_MISSING);
    }
}
