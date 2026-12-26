package qa.officeshell.labqa;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.UiAutomation;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import androidx.test.uiautomator.UiDevice;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.*;
import java.util.function.Function;
import java.util.function.Predicate;
import static qa.officeshell.labqa.QaTrace.Reason.*;

/** Separate semantic-only full active-root transactions. No DOM evaluation,
 * pointer gesture, coordinate injection, or retry after an action attempt. */
final class QaSemanticAx {
    static final String APP=DocxSmokeTest.APP;
    private static final String WEB="android.webkit.WebView";
    private static final long WAIT=30000;
    private final UiAutomation ui;private final UiDevice device;
    QaSemanticAx(UiAutomation ui,UiDevice device){this.ui=ui;this.device=device;}
    static String small(CharSequence value){return value!=null&&value.length()<=256?value.toString():null;}
    static Rect bounds(AccessibilityNodeInfo n){Rect r=new Rect();n.getBoundsInScreen(r);return r;}
    static boolean inside(Rect r,Rect outer){return r!=null&&outer!=null&&r.width()>0&&r.height()>0&&outer.contains(r);}
    private static final String OFFSCREEN="AccessibilityNodeInfo.offscreen";
    static QaSemanticPolicy.Offscreen offscreen(AccessibilityNodeInfo n){
        try{
            Bundle e=n.getExtras();boolean present=e!=null&&e.containsKey(OFFSCREEN);
            return QaSemanticPolicy.offscreen(present,present?e.get(OFFSCREEN):null);
        }catch(RuntimeException malformed){return QaSemanticPolicy.Offscreen.MALFORMED;}
    }
    static boolean supports(AccessibilityNodeInfo n,int id){for(AccessibilityNodeInfo.AccessibilityAction a:n.getActionList())if(a.getId()==id)return true;return false;}
    static final class Node {
        final AccessibilityNodeInfo ax;final Node parent;final String pkg,cls,id,text,desc,hint;
        final Rect box;final int window,children;final QaSemanticPolicy.Offscreen offscreen;
        final boolean visible,enabled,clickable,editable,scrollable,hintShown,click,set;
        Node(AccessibilityNodeInfo n,Node p){
            ax=n;parent=p;pkg=small(n.getPackageName());cls=small(n.getClassName());id=n.getViewIdResourceName();
            text=small(n.getText());desc=small(n.getContentDescription());hint=small(n.getHintText());
            box=bounds(n);window=n.getWindowId();children=n.getChildCount();visible=n.isVisibleToUser();enabled=n.isEnabled();offscreen=offscreen(n);
            clickable=n.isClickable();editable=n.isEditable();scrollable=n.isScrollable();hintShown=n.isShowingHintText();
            click=supports(n,AccessibilityNodeInfo.ACTION_CLICK);set=supports(n,AccessibilityNodeInfo.ACTION_SET_TEXT);
        }
        boolean same(Node b){
            return b!=null&&ax.equals(b.ax)&&window==b.window&&Objects.equals(pkg,b.pkg)&&Objects.equals(cls,b.cls)&&Objects.equals(id,b.id)&&
                Objects.equals(text,b.text)&&Objects.equals(desc,b.desc)&&Objects.equals(hint,b.hint)&&box.equals(b.box)&&children==b.children&&
                visible==b.visible&&offscreen==b.offscreen&&enabled==b.enabled&&clickable==b.clickable&&editable==b.editable&&scrollable==b.scrollable&&
                hintShown==b.hintShown&&click==b.click&&set==b.set&&
                (parent==null?b.parent==null:b.parent!=null&&parent.ax.equals(b.parent.ax));
        }
        boolean refreshSame(){
            if(!ax.refresh())return false;
            if(parent!=null){
                AccessibilityNodeInfo now=ax.getParent();
                try{if(now==null||!parent.ax.equals(now))return false;}finally{if(now!=null)now.recycle();}
            }
            return same(new Node(ax,parent));
        }
        boolean under(Node ancestor){for(Node n=parent;n!=null;n=n.parent)if(n.ax.equals(ancestor.ax))return true;return false;}
        boolean actionable(boolean input){return QaSemanticPolicy.visibleProjection(visible,offscreen)&&enabled&&(input?editable&&set:clickable&&click);}
        boolean leaf(){return children==0&&!editable&&!scrollable&&!clickable;}
    }
    static final class Tree implements AutoCloseable {
        final Rect screen;final String pkg;final List<AccessibilityNodeInfo> owned=new ArrayList<>();final List<Node> nodes=new ArrayList<>();
        Node root,web;boolean invalid;int webviews;
        Tree(Rect screen,String pkg){this.screen=screen;this.pkg=pkg;}
        List<Node> find(Predicate<Node> test){List<Node> found=new ArrayList<>();for(Node n:nodes)if(test.test(n))found.add(n);return found;}
        Node one(Predicate<Node> test){List<Node> found=find(test);return found.size()==1?found.get(0):null;}
        boolean visible(Node n){
            if(n==null||root==null||!inside(n.box,root.box)||!inside(n.box,screen))return false;
            // Chromium may report visibleToUser while positively offscreen.
            // Refuse true or malformed extras anywhere on this exact ancestor chain.
            for(Node a=n;a!=null;a=a.parent)
                if(!QaSemanticPolicy.visibleProjection(a.visible,a.offscreen)||!pkg.equals(a.pkg)||root.window!=a.window)return false;
            return true;
        }
        @Override public void close(){for(int i=owned.size()-1;i>=0;i--)owned.get(i).recycle();}
    }
    static final class Choice {
        final String kind;final List<Node> witnesses;final Node action;final QaTrace.Reason reason;
        private Choice(String k,List<Node> w,Node a,QaTrace.Reason reason){kind=k;witnesses=w;action=a;this.reason=reason;}
        static Choice ok(String kind,List<Node> witnesses,Node action){return new Choice(kind,new ArrayList<>(witnesses),action,NONE);}
        static Choice no(QaTrace.Reason reason){return new Choice(null,List.of(),null,reason);}
        boolean same(Choice b){
            if(b==null||reason!=NONE||b.reason!=NONE||!kind.equals(b.kind)||witnesses.size()!=b.witnesses.size())return false;
            for(int i=0;i<witnesses.size();i++)if(!witnesses.get(i).same(b.witnesses.get(i)))return false;
            return action==null?b.action==null:b.action!=null&&action.same(b.action);
        }
    }
    private void walk(AccessibilityNodeInfo ax,Node parent,Tree out,long deadline,int depth){
        out.owned.add(ax);
        if(out.owned.size()>2048||depth>48||SystemClock.elapsedRealtime()>=deadline){out.invalid=true;return;}
        Node n=new Node(ax,parent);
        if(!out.pkg.equals(n.pkg)){out.invalid=true;return;}
        if(parent==null)out.root=n;
        if(out.root==null||n.window!=out.root.window){out.invalid=true;return;}
        out.nodes.add(n);
        if(WEB.equals(n.cls)){
            if(++out.webviews!=1){out.invalid=true;return;}
            out.web=n;
        }
        int observed=0;
        for(int i=0;i<n.children&&!out.invalid;i++){
            if(SystemClock.elapsedRealtime()>=deadline){out.invalid=true;break;}
            AccessibilityNodeInfo c=ax.getChild(i);
            if(c==null){out.invalid=true;break;} // An advertised but unavailable child could conceal a duplicate.
            observed++;walk(c,n,out,deadline,depth+1);
        }
        if(!QaSemanticPolicy.completeChildren(n.children,observed))out.invalid=true;
    }
    private Tree scan(String pkg,long deadline){
        Tree t=new Tree(new Rect(0,0,device.getDisplayWidth(),device.getDisplayHeight()),pkg);
        try{
            if(!pkg.equals(device.getCurrentPackageName())){t.invalid=true;return t;}
            AccessibilityNodeInfo root=ui.getRootInActiveWindow();
            if(root==null){t.invalid=true;return t;}
            walk(root,null,t,deadline,0);
            if(t.root==null||!t.visible(t.root)||!pkg.equals(device.getCurrentPackageName())||
                APP.equals(pkg)&&(t.webviews!=1||!t.visible(t.web)))t.invalid=true;
        }catch(RuntimeException e){t.invalid=true;}
        return t;
    }
    /** Exact existing native proof, same main-thread method and strict profile.
     * Only a bounded read-only main-thread callback; never evaluate JavaScript. */
    private QaDomExactRange.NativeTarget nativeTarget(Rect viewport,long deadline){
        if(Looper.myLooper()==Looper.getMainLooper()||SystemClock.elapsedRealtime()>=deadline)return null;
        CountDownLatch done=new CountDownLatch(1);AtomicBoolean live=new AtomicBoolean(true);
        AtomicReference<QaDomExactRange.NativeTarget> result=new AtomicReference<>();
        Handler main=new Handler(Looper.getMainLooper());
        Runnable task=()->{
            try{if(live.get()&&SystemClock.elapsedRealtime()<deadline){
                QaDomExactRange.NativeTarget n=QaDomExactRange.target(viewport,new AtomicReference<>());
                if(live.get())result.set(n);
            }}catch(RuntimeException ignored){}finally{done.countDown();}
        };
        try{
            long remaining=Math.min(2500,deadline-SystemClock.elapsedRealtime());
            if(remaining<=0||!main.post(task)||!done.await(remaining,TimeUnit.MILLISECONDS)){
                live.set(false);main.removeCallbacks(task);return null;
            }
            return result.get();
        }catch(InterruptedException e){Thread.currentThread().interrupt();live.set(false);main.removeCallbacks(task);return null;}
    }
    private boolean current(Tree t){
        AccessibilityNodeInfo active=ui.getRootInActiveWindow();
        try{return active!=null&&t.root.ax.equals(active)&&t.root.window==active.getWindowId()&&
            t.pkg.equals(small(active.getPackageName()))&&QaSemanticPolicy.visibleProjection(active.isVisibleToUser(),offscreen(active))&&
            t.root.offscreen==offscreen(active)&&t.root.box.equals(bounds(active))&&t.pkg.equals(device.getCurrentPackageName());}
        finally{if(active!=null)active.recycle();}
    }
    private boolean clear(Tree t,Node n){
        if(!t.visible(n))return false;
        Rect r=n.box;return QaCharacterMarkerLocator.windowClear(ui,t.root.window,
            new QaExactMarkerGeometry.Box(r.left,r.top,r.right,r.bottom),0f,true);
    }
    private boolean refreshChain(Tree t,Node n){
        for(Node a=n;a!=null;a=a.parent)if(!a.refreshSame())return false;
        return t.visible(n);
    }
    private boolean refresh(Tree t,Choice choice){
        if(!current(t)||!refreshChain(t,t.root))return false;
        if(APP.equals(t.pkg)&&(!refreshChain(t,t.web)||!clear(t,t.web)))return false;
        for(Node n:choice.witnesses)if(!refreshChain(t,n)||!clear(t,n))return false;
        if(choice.action!=null&&(!refreshChain(t,choice.action)||!clear(t,choice.action)))return false;
        return current(t);
    }
    private boolean sameTrees(Tree a,Tree b){
        return !a.invalid&&!b.invalid&&a.root.same(b.root)&&a.screen.equals(b.screen)&&
            (!APP.equals(a.pkg)||a.web.same(b.web));
    }
    private String transaction(String pkg,Function<Tree,Choice> select,boolean click,String input,QaTrace.Reason missing){
        long deadline=SystemClock.elapsedRealtime()+WAIT;
        QaTrace.Reason last=missing;
        do{
            try(Tree seed=scan(pkg,deadline)){
                if(seed.invalid){last=SEMANTIC_AX_UNAVAILABLE;continue;}
                boolean app=APP.equals(pkg);
                QaDomExactRange.NativeTarget nativeBefore=app?nativeTarget(seed.web.box,deadline):null;
                if(app&&nativeBefore==null){last=SEMANTIC_NATIVE_TARGET;continue;}
                try(Tree a=scan(pkg,deadline);Tree b=scan(pkg,deadline)){
                    if(!sameTrees(seed,a)||!sameTrees(a,b)){last=SEMANTIC_IDENTITY_CHANGED;continue;}
                    Choice first=select.apply(a),second=select.apply(b);
                    if(first.reason!=NONE||second.reason!=NONE){last=second.reason!=NONE?second.reason:first.reason;continue;}
                    if(!first.same(second)){last=SEMANTIC_IDENTITY_CHANGED;continue;}
                    if(app&&!nativeBefore.same(nativeTarget(b.web.box,deadline))){last=SEMANTIC_NATIVE_TARGET;continue;}
                    if(!refresh(b,second)){last=SEMANTIC_IDENTITY_CHANGED;continue;}
                    boolean targetCurrent=!app||nativeBefore.same(nativeTarget(b.web.box,deadline));
                    if(!targetCurrent){last=SEMANTIC_NATIVE_TARGET;continue;}
                    boolean refreshed=refresh(b,second),inTime=SystemClock.elapsedRealtime()<deadline;
                    if(!refreshed||!inTime){last=SEMANTIC_IDENTITY_CHANGED;continue;}
                    if(click||input!=null){
                        Node action=second.action;
                        boolean available=action!=null&&action.actionable(input!=null);
                        QaTrace.require(available,SEMANTIC_ACTION_UNAVAILABLE);
                        // These are actual node identities, not matching metadata.
                        // Recheck the action immediately, including its direct action bit.
                        boolean sameIdentity=first.same(second)&&sameTrees(a,b);
                        boolean freshAction=refreshChain(b,action)&&clear(b,action);
                        boolean active=current(b);
                        QaSemanticPolicy.Attempt attempted=QaSemanticPolicy.attempt(sameIdentity,active,targetCurrent,
                            refreshed&&freshAction,SystemClock.elapsedRealtime()<deadline,available,()->{
                                if(click)return action.ax.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                                Bundle args=new Bundle();args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,input);
                                return action.ax.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args);
                            });
                        QaTrace.require(attempted!=QaSemanticPolicy.Attempt.REFUSED,SEMANTIC_IDENTITY_CHANGED);
                        QaTrace.require(attempted==QaSemanticPolicy.Attempt.ACCEPTED,SEMANTIC_ACTION_REJECTED);
                    }
                    return second.kind;
                }
            }finally{SystemClock.sleep(100);}
        }while(SystemClock.elapsedRealtime()<deadline);
        QaTrace.require(false,last);return null;
    }
    String run(String pkg,Function<Tree,Choice> select,boolean click,String input,QaTrace.Reason missing){
        AccessibilityServiceInfo info;
        try{info=ui.getServiceInfo();}catch(RuntimeException e){QaTrace.require(false,SEMANTIC_MODE_UNAVAILABLE);return null;}
        QaTrace.require(info!=null,SEMANTIC_MODE_UNAVAILABLE);int old=info.flags;
        int flags=AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS|AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        try{
            info.flags=old|flags;ui.setServiceInfo(info);AccessibilityServiceInfo check=ui.getServiceInfo();
            QaTrace.require(check!=null&&(check.flags&flags)==flags,SEMANTIC_MODE_UNAVAILABLE);
            return transaction(pkg,select,click,input,missing);
        }finally{
            boolean restored=false;
            try{
                AccessibilityServiceInfo restore=ui.getServiceInfo();
                if(restore!=null){restore.flags=old;ui.setServiceInfo(restore);AccessibilityServiceInfo check=ui.getServiceInfo();restored=check!=null&&check.flags==old;}
            }catch(RuntimeException ignored){}
            QaTrace.require(restored,SEMANTIC_MODE_RESTORE);
        }
    }
}
