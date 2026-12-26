package qa.officeshell.labqa;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.*;
import java.io.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import static qa.officeshell.labqa.QaTrace.Stage.*;

/** Five exact private supported-subset Android runtime cases. No read-only fallback for editable PDF. */
@RunWith(AndroidJUnit4.class)
public final class EpubPdfUiTest {
    private static final String APP=ControlProvider.CANDIDATE,TEST="qa.officeshell.labqa.junit";
    private static final long WAIT=45000;
    private static final String PDF_UNSUPPORTED="Read-only: this PDF has unsupported or unverified content.";
    private Context app;private UiDevice device;private File evidence;private QaNativeLaunch nativeLaunch;
    @Rule public final QaTrace trace=new QaTrace(QaTrace.Group.FORMAT);
    static final class Export {final String id,name;final byte[] bytes;Export(String i,String n,byte[] b){id=i;name=n;bytes=b;}}
    // Actual independently verified generated PDF identity retained across
    // JUnit instances only after an exact granted reopen. Never infer a
    // predecessor from a random filename prefix or the later Activity Intent.
    private static final class RefusalSurface {
        final String id,name,digest;final Set<String> outputsBefore;
        RefusalSurface(String i,String n,String d,Set<String> before){id=i;name=n;digest=d;outputsBefore=before;}
        boolean retained(){return id!=null;}
    }
    private static volatile RefusalSurface verifiedPdfOutput;

    @Before public void setup()throws Exception{
        DocxSmokeTest identity=new DocxSmokeTest();identity.setup(trace);identity.identity(trace);nativeLaunch=new QaNativeLaunch(identity);
        app=InstrumentationRegistry.getInstrumentation().getTargetContext();device=UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
        evidence=app.getExternalFilesDir("qa-junit-results");assertNotNull(evidence);assertTrue(evidence.isDirectory()||evidence.mkdirs());
    }
    private void launch(String id)throws Exception{nativeLaunch.format(id,null);}
    private void reopen(Export out)throws Exception{nativeLaunch.format(out.id,out.bytes);}
    private UiObject2 visible(BySelector selector,long timeout){
        UiObject2 object=device.wait(Until.findObject(selector),timeout);assertNotNull("Required visible UI element absent",object);
        assertTrue(object.getVisibleBounds().width()>0&&object.getVisibleBounds().height()>0);return object;
    }
    private UiObject2 text(String label){return visible(By.pkg(APP).text(label),WAIT);}
    private UiObject2 contains(String label){return visible(By.pkg(APP).textContains(label),WAIT);}
    private UiObject2 scrollable(){
        List<UiObject2> options=device.findObjects(By.pkg(APP).scrollable(true));UiObject2 best=null;int height=0;
        for(UiObject2 o:options){int h=o.getVisibleBounds().height();if(h>height&&o.getVisibleBounds().width()>device.getDisplayWidth()/2){best=o;height=h;}}
        assertNotNull("Expected actual scrollable document panel",best);assertTrue(height>=100);return best;
    }
    private UiObject2 findPanel(BySelector selector){
        UiObject2 node=device.findObject(selector);if(node!=null&&node.getVisibleBounds().width()>0&&node.getVisibleBounds().height()>0)return node;
        for(Direction dir:new Direction[]{Direction.DOWN,Direction.UP})for(int i=0;i<8;i++){
            boolean more=scrollable().scroll(dir,.75f);SystemClock.sleep(150);
            node=device.findObject(selector);if(node!=null&&node.getVisibleBounds().width()>0&&node.getVisibleBounds().height()>0)return node;
            if(!more)break;
        }
        throw new AssertionError("Expected visible document panel element");
    }
    private UiObject2 panel(String label){return findPanel(By.pkg(APP).text(label));}
    private UiObject2 panelDesc(String label){return findPanel(By.pkg(APP).desc(label));}
    private void clickEnabled(UiObject2 o){assertTrue("Expected enabled UI action",o.isEnabled());o.click();}
    private void waitAction(String label){
        long end=SystemClock.uptimeMillis()+WAIT;
        do{UiObject2 o=device.findObject(By.pkg(APP).text(label));if(o!=null&&o.isEnabled()&&o.getVisibleBounds().width()>0){o.click();return;}SystemClock.sleep(200);}while(SystemClock.uptimeMillis()<end);
        throw new AssertionError("Required enabled action unavailable");
    }
    private void field(int index,int expected,String value){
        List<UiObject2> fields=device.findObjects(By.pkg(APP).clazz("android.widget.EditText"));
        assertEquals("Unexpected visible editable field count",expected,fields.size());
        UiObject2 f=fields.get(index);assertTrue(f.isEnabled());f.setText(value);
        visible(By.pkg(APP).textContains(value),WAIT);
    }
    private Bundle control(String method,String arg){
        Bundle b=app.getContentResolver().call(ControlProvider.BASE,method,arg,null);assertNotNull(b);return b;
    }
    private Set<String> outputs(){
        ArrayList<String> ids=control("list-format-outputs",null).getStringArrayList("ids");assertNotNull(ids);return new HashSet<>(ids);
    }
    private byte[] bytes(String kind,String id)throws Exception{
        Uri uri=Uri.withAppendedPath(Uri.withAppendedPath(ControlProvider.BASE,kind),id);
        try(InputStream in=app.getContentResolver().openInputStream(uri)){assertNotNull(in);return FormatIndependent.read(in,16*1024*1024);}
    }
    private String picker(){
        Set<String> allowed=new HashSet<>(Arrays.asList("com.android.documentsui","com.google.android.documentsui"));
        long end=SystemClock.uptimeMillis()+WAIT;
        do {
            String pkg=device.getCurrentPackageName();
            if(allowed.contains(pkg)){
                UiObject2 root=device.wait(Until.findObject(By.pkg(pkg).text(FormatQaProvider.TITLE)),3000);
                if(root==null){
                    UiObject2 drawer=device.wait(Until.findObject(By.pkg(pkg).desc("Open navigation drawer")),3000);
                    if(drawer==null)drawer=visible(By.pkg(pkg).desc("Show roots"),5000);
                    drawer.click();root=visible(By.pkg(pkg).text(FormatQaProvider.TITLE),WAIT);
                }root.click();return pkg;
            }SystemClock.sleep(200);
        }while(SystemClock.uptimeMillis()<end);
        throw new AssertionError("Actual system DocumentsUI not foreground");
    }
    private Export save(String suffix)throws Exception{
        Set<String> before=outputs();waitAction("Save copy");String pkg=picker();
        List<UiObject2> fields=device.findObjects(By.pkg(pkg).clazz("android.widget.EditText"));
        assertEquals("Expected system filename field",1,fields.size());
        String requested="qa-format-"+UUID.randomUUID().toString().substring(0,8)+suffix;fields.get(0).setText(requested);
        UiObject2 save=device.wait(Until.findObject(By.pkg(pkg).text("Save")),5000);
        if(save==null)save=visible(By.pkg(pkg).text("SAVE"),WAIT);
        clickEnabled(save);contains("Saved copy verified byte-for-byte");
        Set<String> added=outputs();assertTrue(added.containsAll(before));added.removeAll(before);assertEquals("Exactly one newly created SAF output",1,added.size());
        String id=added.iterator().next();String actual=control("format-output-name",id).getString("name");
        assertEquals(requested,actual);Uri u=FormatQaProvider.uri(id);assertTrue(nativeLaunch.grant(u,Intent.FLAG_GRANT_READ_URI_PERMISSION)&&nativeLaunch.grant(u,Intent.FLAG_GRANT_WRITE_URI_PERMISSION));byte[] exported=bytes("format-output",id);assertArrayEquals(exported,nativeLaunch.read(u));return new Export(id,actual,exported);
    }
    private void retain(String fixed,byte[] content)throws IOException{
        // Only fixed project synthetic output names; private host verification required separately.
        assertTrue(fixed.equals("epub-output.epub")||fixed.equals("pdf-output.pdf"));
        File f=new File(evidence,fixed);assertTrue(f.createNewFile());
        try(FileOutputStream s=new FileOutputStream(f)){s.write(content);s.getFD().sync();}
    }
    private void noSave(){
        for(UiObject2 save:device.findObjects(By.pkg(APP).text("Save copy")))assertFalse("Unsupported document must not expose enabled Save copy",save.isEnabled());
    }

    // EPUB-specific observations never infer a field from its index or use
    // the first/largest node globally. Reacquire on read-only stale lookup;
    // never catch and retry an attempted scroll, tap, or text input.
    private static final String EPUB_EDITOR="office_editor",EPUB_HOME="office_home";
    private static final String EPUB_FIELD="android.widget.EditText";
    private static final class EpubNode {
        final UiObject2 object;final android.graphics.Rect bounds;final boolean ambiguous,disabled;
        EpubNode(UiObject2 o,android.graphics.Rect b,boolean a,boolean d){object=o;bounds=b;ambiguous=a;disabled=d;}
        static EpubNode missing(){return new EpubNode(null,null,false,false);}
    }
    private android.graphics.Rect epubScreen(){return new android.graphics.Rect(0,0,device.getDisplayWidth(),device.getDisplayHeight());}
    private static boolean epubInside(android.graphics.Rect b,android.graphics.Rect viewport){
        return b!=null&&viewport!=null&&b.width()>0&&b.height()>0&&viewport.contains(b);
    }
    private EpubNode epubNode(List<UiObject2> matches,boolean action,android.graphics.Rect viewport){
        if(matches.size()>1)return new EpubNode(null,null,true,false);
        if(matches.isEmpty())return EpubNode.missing();
        UiObject2 o=matches.get(0);android.graphics.Rect b=o.getVisibleBounds();
        if(!APP.equals(o.getApplicationPackage())||!epubInside(b,viewport))return EpubNode.missing();
        if(action&&(!o.isEnabled()||!o.isClickable()))return new EpubNode(null,null,false,true);
        return new EpubNode(o,new android.graphics.Rect(b),false,false);
    }
    private EpubNode epubRoot(String tag){
        return epubNode(device.findObjects(By.pkg(APP).res(tag)),false,epubScreen());
    }
    // A Material chip/button/menu label may be a passive Text child of the
    // real accessibility action. Text itself need not report enabled or
    // clickable. Never use a coordinate fallback or act on an unrelated row.
    private EpubNode epubAction(EpubNode label,android.graphics.Rect viewport,String stopTag){
        if(label.object==null)return label;
        UiObject2 node=label.object;
        for(int depth=0;node!=null&&depth<=3;depth++,node=node.getParent()){
            if(!APP.equals(node.getApplicationPackage())||stopTag.equals(node.getResourceName()))return EpubNode.missing();
            android.graphics.Rect bounds=node.getVisibleBounds();
            if(!epubInside(bounds,viewport)||!epubInside(label.bounds,bounds))return EpubNode.missing();
            if(node.isClickable()){
                if(!node.isEnabled())return new EpubNode(null,null,false,true);
                return new EpubNode(node,new android.graphics.Rect(bounds),false,false);
            }
        }
        return new EpubNode(null,null,false,true);
    }
    private EpubNode epubLabel(String label,boolean action,boolean inEditor){
        if(!APP.equals(device.getCurrentPackageName()))return EpubNode.missing();
        EpubNode root=inEditor?epubRoot(EPUB_EDITOR):null;
        if(inEditor&&root.object==null)return root;
        List<UiObject2> matches=(inEditor?root.object.findObjects(By.pkg(APP).text(label)):device.findObjects(By.pkg(APP).text(label)));
        EpubNode n=epubNode(matches,false,inEditor?root.bounds:epubScreen());
        if(n.object==null||!label.equals(n.object.getText())||!APP.equals(device.getCurrentPackageName()))return n.object==null?n:EpubNode.missing();
        if(!action)return n;
        if(inEditor)return epubAction(n,root.bounds,EPUB_EDITOR);
        // DropdownMenu is a separate Compose popup. Only the exact other
        // chapter can be selected, with both chapter labels in a common
        // bounded popup ancestor and no editor root in that ancestor.
        String other="OEBPS/one.xhtml".equals(label)?"OEBPS/two.xhtml":"OEBPS/two.xhtml".equals(label)?"OEBPS/one.xhtml":null;
        if(other==null)return EpubNode.missing();
        EpubNode editor=epubRoot(EPUB_EDITOR);
        if(editor.object!=null&&!editor.object.findObjects(By.pkg(APP).text(label)).isEmpty())return EpubNode.missing();
        UiObject2 parent=n.object.getParent();
        for(int depth=0;parent!=null&&depth<5;depth++,parent=parent.getParent()){
            if(!APP.equals(parent.getApplicationPackage())||EPUB_EDITOR.equals(parent.getResourceName())||!parent.findObjects(By.pkg(APP).res(EPUB_EDITOR)).isEmpty())break;
            android.graphics.Rect bounds=parent.getVisibleBounds();
            if(!epubInside(bounds,epubScreen())||!epubInside(n.bounds,bounds))break;
            EpubNode selected=epubNode(parent.findObjects(By.pkg(APP).text(label)),false,bounds);
            EpubNode companion=epubNode(parent.findObjects(By.pkg(APP).text(other)),false,bounds);
            if(selected.object!=null&&selected.bounds.equals(n.bounds)&&companion.object!=null&&!android.graphics.Rect.intersects(n.bounds,companion.bounds)){
                EpubNode result=epubAction(n,bounds,EPUB_EDITOR);
                if(result.object!=null&&android.graphics.Rect.intersects(result.bounds,companion.bounds))return EpubNode.missing();
                return result;
            }
        }
        return EpubNode.missing();
    }
    private EpubNode epubScrollPane(String rootTag){
        EpubNode root=epubRoot(rootTag);
        if(root.object==null)return root;
        List<UiObject2> top=new ArrayList<>();
        for(UiObject2 node:root.object.findObjects(By.pkg(APP).scrollable(true))){
            android.graphics.Rect b=node.getVisibleBounds();
            if(!epubInside(b,root.bounds)||b.width()<=root.bounds.width()/2||b.height()<100)continue;
            // A nested scrollable field is not the document viewport. Only
            // an actual nonnested scrollable descendant of this exact root.
            boolean nested=false;UiObject2 parent=node.getParent();boolean reachesRoot=false;
            for(int depth=0;parent!=null&&depth<32;depth++,parent=parent.getParent()){
                if(rootTag.equals(parent.getResourceName())){reachesRoot=true;break;}
                if(parent.isScrollable())nested=true;
            }
            if(reachesRoot&&!nested)top.add(node);
        }
        EpubNode n=epubNode(top,false,root.bounds);
        if(n.object!=null&&(!n.object.isEnabled()||!n.object.isScrollable()))return new EpubNode(null,null,false,true);
        return n;
    }
    private EpubNode awaitEpubNode(java.util.function.Supplier<EpubNode> lookup,String scrollRoot,boolean action){
        long end=SystemClock.uptimeMillis()+WAIT;int down=0,up=0;boolean reverse=false;
        QaTrace.Reason last=QaTrace.Reason.CONTROL_MISSING;
        while(SystemClock.uptimeMillis()<end){
            EpubNode first;
            EpubNode scroll=null;
            try{
                first=lookup.get();
                if(first.object!=null){
                    EpubNode fresh=lookup.get();
                    if(fresh.object!=null&&first.bounds.equals(fresh.bounds)&&APP.equals(device.getCurrentPackageName()))return fresh;
                }else if(first.ambiguous)last=QaTrace.Reason.CONTROL_LABEL;
                else if(first.disabled)last=QaTrace.Reason.CONTROL_DISABLED;
                else if(scrollRoot!=null&&((!reverse&&down<8)||(reverse&&up<8))){
                    EpubNode candidate=epubScrollPane(scrollRoot),fresh=epubScrollPane(scrollRoot);
                    if(candidate.object!=null&&fresh.object!=null&&candidate.bounds.equals(fresh.bounds))scroll=fresh;
                }
            }catch(StaleObjectException stale){last=QaTrace.Reason.UI_NODE_STALE;scroll=null;}
            if(scroll!=null){
                // Fresh, bounded direction search of the exact document
                // viewport only. A stale/failed attempted gesture is fatal.
                QaTrace.require(APP.equals(device.getCurrentPackageName())&&
                        scroll.object.isScrollable()&&scroll.bounds.equals(scroll.object.getVisibleBounds()),QaTrace.Reason.CONTROL_LABEL);
                boolean more=scroll.object.scroll(reverse?Direction.UP:Direction.DOWN,.75f);
                if(reverse)up++;else down++;
                if(!reverse&&(!more||down>=8))reverse=true;
                else if(reverse&&!more)up=8;
            }
            SystemClock.sleep(150);
        }
        QaTrace.require(false,last);return EpubNode.missing();
    }
    private void epubRead(String label,boolean inEditor,boolean scroll){
        awaitEpubNode(()->epubLabel(label,false,inEditor),scroll?EPUB_EDITOR:null,false);
    }
    private void epubDocumentName(String name){
        awaitEpubNode(()->{
            EpubNode root=epubRoot(EPUB_EDITOR);if(root.object==null)return root;
            EpubNode n=epubNode(root.object.findObjects(By.pkg(APP).res("document_name")),false,root.bounds);
            if(n.object!=null&&(!"document_name".equals(n.object.getResourceName())||!name.equals(n.object.getText())))return EpubNode.missing();
            return n;
        },null,false);
    }
    private void epubTap(String label,boolean inEditor,boolean scroll){
        EpubNode n=awaitEpubNode(()->epubLabel(label,true,inEditor),scroll?EPUB_EDITOR:null,true);
        try{
            EpubNode fresh=epubLabel(label,true,inEditor);
            QaTrace.require(fresh.object!=null&&fresh.bounds.equals(n.bounds)&&APP.equals(device.getCurrentPackageName())&&
                    APP.equals(fresh.object.getApplicationPackage())&&fresh.object.isEnabled()&&fresh.object.isClickable()&&fresh.bounds.equals(fresh.object.getVisibleBounds()),QaTrace.Reason.CONTROL_LABEL);
            fresh.object.click(); // exactly one attempted input; no retry
        }catch(StaleObjectException stale){QaTrace.require(false,QaTrace.Reason.UI_NODE_STALE);}
    }
    // The product has two exact nonmerging tagged owners, each with an
    // always-visible caption sibling of its exact real tagged EditText.
    // Do not infer replacement from index, order, or its empty value.
    private boolean epubPairWitnessed,epubOldVerified;
    private EpubInputPair epubVerifiedPair;
    private static final String EPUB_OLD_LABEL=EpubReplaceFieldPolicy.EXISTING_LABEL,EPUB_NEW_LABEL=EpubReplaceFieldPolicy.REPLACEMENT_LABEL;
    private static final int EPUB_HIERARCHY_FLAG=android.accessibilityservice.AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
    private static EpubReplaceFieldPolicy.Box epubBox(android.graphics.Rect b){
        return new EpubReplaceFieldPolicy.Box(b.left,b.top,b.right,b.bottom);
    }
    private int epubHierarchyFlags(){
        // Pinned UiAutomator 2.3.0 defaults mCompressed=false and sets
        // INCLUDE_NOT_IMPORTANT_VIEWS on its UiAutomation. Do not mutate
        // service flags or global compressed-layout configuration.
        android.accessibilityservice.AccessibilityServiceInfo info=InstrumentationRegistry.getInstrumentation()
                .getUiAutomation(Configurator.getInstance().getUiAutomationFlags()).getServiceInfo();
        return info==null?0:info.flags;
    }
    private static final class EpubProof{
        final EpubNode node;final EpubReplaceFieldPolicy.Shape shape;final int hash;
        EpubProof(EpubNode n){
            node=n;UiObject2 o=n.object;hash=o.hashCode();
            shape=new EpubReplaceFieldPolicy.Shape(o.getApplicationPackage(),o.getClassName(),o.getResourceName(),o.getContentDescription(),o.getText(),
                    epubBox(n.bounds),o.getDisplayId(),o.isEnabled(),o.isClickable(),o.isScrollable());
        }
    }
    private boolean epubProofSame(EpubProof a,EpubProof b,boolean bounds,boolean value){
        return a!=null&&b!=null&&a.node.object!=b.node.object&&a.hash==b.hash&&a.node.object.equals(b.node.object)
                &&EpubReplaceFieldPolicy.sameShape(a.shape,b.shape,bounds,value);
    }
    private boolean epubSameField(EpubNode a,EpubNode b){
        return a.object!=null&&b.object!=null&&a.bounds.equals(b.bounds)&&a.object.equals(b.object);
    }
    private EpubProof epubGlobalScope(EpubNode scope,BySelector selector){
        List<UiObject2> all=device.findObjects(selector),local=scope.object.findObjects(selector);
        if(all.size()!=1||local.size()!=1)return null;
        EpubNode g=epubNode(all,false,scope.bounds),l=epubNode(local,false,scope.bounds);
        if(g.object==null||l.object==null)return null;
        EpubProof gp=new EpubProof(g),lp=new EpubProof(l);
        return epubProofSame(gp,lp,true,true)?lp:null;
    }
    private boolean epubOwned(EpubProof parent,EpubProof child){
        if(parent==null||child==null||parent.shape.display()!=child.shape.display()||!epubInside(child.node.bounds,parent.node.bounds)
                ||parent.node.object.equals(child.node.object))return false;
        int depth=0;
        for(UiObject2 p=child.node.object.getParent();p!=null&&depth++<32;p=p.getParent()){
            if(!APP.equals(p.getApplicationPackage())||p.getDisplayId()!=parent.shape.display())return false;
            if(parent.node.object.equals(p))return true;
            if(p.isScrollable())return false;
        }
        return false;
    }
    private boolean epubImmediate(EpubProof owner,EpubProof child){
        UiObject2 parent=child.node.object.getParent();if(parent==null)return false;
        EpubNode n=epubNode(List.of(parent),false,owner.node.bounds);
        if(n.object==null||!epubProofSame(owner,new EpubProof(n),true,true))return false;
        List<UiObject2> children=owner.node.object.getChildren();if(children.size()>16)return false;
        int matches=0;
        for(UiObject2 c:children)if(c.equals(child.node.object)){
            EpubNode current=epubNode(List.of(c),false,owner.node.bounds);
            if(current.object==null||!epubProofSame(child,new EpubProof(current),true,true))return false;
            matches++;
        }
        return matches==1;
    }
    private static final class EpubSpoken{
        final EpubProof node;final boolean direct;
        EpubSpoken(EpubProof n,boolean d){node=n;direct=d;}
    }
    private EpubSpoken epubDescription(EpubProof pane,EpubProof field,String label){
        // CoreTextField merges descendants: Compose 1.9.4 may expose the
        // relevant spoken description on a fake immediate leaf rather than
        // the real tagged EditText. Bind the projection, never act on it.
        EpubProof spoken=epubGlobalScope(pane.node,By.desc(label));
        if(spoken==null)return null;
        List<UiObject2> own=field.node.object.findObjects(By.desc(label));if(own.size()!=1)return null;
        EpubNode n=epubNode(own,false,field.node.bounds);
        if(n.object==null||!epubProofSame(spoken,new EpubProof(n),true,true))return null;
        boolean direct=field.node.object.equals(spoken.node.object),immediate=!direct&&epubImmediate(field,spoken),
                leaf=!direct&&spoken.node.object.getChildCount()==0;
        if(direct&&!epubProofSame(field,spoken,true,true)||!direct&&field.hash==spoken.hash||
                !EpubReplaceFieldPolicy.description(field.shape,spoken.shape,label,true,direct,immediate,leaf))return null;
        return new EpubSpoken(spoken,direct);
    }
    private static final class EpubGroup{
        final EpubProof owner,label,field;final EpubSpoken spoken;
        EpubGroup(EpubProof o,EpubProof l,EpubProof f,EpubSpoken s){owner=o;label=l;field=f;spoken=s;}
        EpubReplaceFieldPolicy.Group policy(){return new EpubReplaceFieldPolicy.Group(owner.shape,label.shape,field.shape,spoken.node.shape,
                true,true,true,true,true,true,true,true,spoken.direct,!spoken.direct,!spoken.direct);}
    }
    private EpubGroup epubFieldGroup(EpubProof pane,boolean replacement){
        String group=replacement?EpubReplaceFieldPolicy.REPLACEMENT_GROUP:EpubReplaceFieldPolicy.EXISTING_GROUP;
        String field=replacement?EpubReplaceFieldPolicy.REPLACEMENT_FIELD:EpubReplaceFieldPolicy.EXISTING_FIELD;
        String label=replacement?EPUB_NEW_LABEL:EPUB_OLD_LABEL;
        EpubProof o=epubGlobalScope(pane.node,By.res(group)),f=epubGlobalScope(pane.node,By.res(field)),l=epubGlobalScope(pane.node,By.text(label));
        if(o==null||f==null||l==null||!epubOwned(pane,o)||!epubOwned(pane,f)||!epubOwned(pane,l))return null;
        // All three independently scoped identities: the owner has exactly
        // one literal visible caption and one real editable field, and
        // the reciprocal live parent/child paths identify these siblings.
        List<UiObject2> ownFields=o.node.object.findObjects(By.clazz(EPUB_FIELD)),ownLabels=o.node.object.findObjects(By.text(label));
        if(ownFields.size()!=1||ownLabels.size()!=1||!epubImmediate(o,f)||!epubImmediate(o,l))return null;
        EpubNode actual=epubNode(ownFields,true,o.node.bounds),caption=epubNode(ownLabels,false,o.node.bounds);
        if(actual.object==null||caption.object==null||!epubProofSame(f,new EpubProof(actual),true,true)||!epubProofSame(l,new EpubProof(caption),true,true)
                ||o.hash==f.hash||o.hash==l.hash||f.hash==l.hash)return null;
        EpubSpoken spoken=epubDescription(pane,f,label);
        if(spoken==null||!spoken.direct&&(spoken.node.hash==o.hash||spoken.node.hash==l.hash))return null;
        return new EpubGroup(o,l,f,spoken);
    }
    private static final class EpubInputPair{
        final EpubNode target;final EpubProof root,name,pane,mode;final EpubGroup old,replacement;final int flags;
        final QaTrace.Reason reason;final boolean mayScroll;
        EpubInputPair(EpubNode t,EpubProof r,EpubProof n,EpubProof p,EpubProof m,EpubGroup o,EpubGroup replacement,int flags,QaTrace.Reason why,boolean scroll){
            target=t;root=r;name=n;pane=p;mode=m;old=o;this.replacement=replacement;this.flags=flags;reason=why;mayScroll=scroll;
        }
        static EpubInputPair reject(QaTrace.Reason why,boolean scroll){return new EpubInputPair(EpubNode.missing(),null,null,null,null,null,null,0,why,scroll);}
    }
    private EpubNode epubNonScrollingPairPane(EpubNode editor,EpubNode mode,List<UiObject2> fields){
        if(editor.object==null||mode.object==null||fields.size()!=2)return EpubNode.missing();
        UiObject2 parent=fields.get(0).getParent();
        for(int depth=0;parent!=null&&depth<32;depth++,parent=parent.getParent()){
            if(parent.equals(editor.object)||EPUB_EDITOR.equals(parent.getResourceName()))break;
            android.graphics.Rect b=parent.getVisibleBounds();
            if(!APP.equals(parent.getApplicationPackage())||!epubInside(b,editor.bounds))return EpubNode.missing();
            if(b.width()<=editor.bounds.width()/2||b.height()<100||!epubInside(mode.bounds,b))continue;
            List<UiObject2> children=parent.findObjects(By.pkg(APP).clazz(EPUB_FIELD));
            if(children.size()>2)return EpubNode.missing();
            if(children.size()!=2||!children.containsAll(fields))continue;
            EpubNode candidateMode=epubNode(parent.findObjects(By.pkg(APP).text("Replace text")),false,b);
            if(!epubSameField(mode,candidateMode))continue;
            // A scrollable candidate could not be authorized by the
            // earlier unique-pane lookup; do not use a second route.
            if(parent.isScrollable()||!parent.isEnabled())return EpubNode.missing();
            return new EpubNode(parent,new android.graphics.Rect(b),false,false);
        }
        return EpubNode.missing();
    }
    private EpubInputPair epubInputPair(EpubReplaceFieldPolicy.Phase phase){
        if(!APP.equals(device.getCurrentPackageName()))return EpubInputPair.reject(QaTrace.Reason.EPUB_FIELD_FOREGROUND,false);
        EpubNode editor=epubRoot(EPUB_EDITOR);
        if(editor.object==null)return EpubInputPair.reject(editor.ambiguous?QaTrace.Reason.EPUB_FIELD_ROOT_AMBIGUOUS:QaTrace.Reason.EPUB_FIELD_ROOT_MISSING,false);
        int flags=epubHierarchyFlags();
        if(!EpubReplaceFieldPolicy.flagsPreserved(flags,flags,EPUB_HIERARCHY_FLAG))return EpubInputPair.reject(QaTrace.Reason.EPUB_FIELD_PAIR_LABELS,false);
        EpubProof root=new EpubProof(editor),globalRoot=epubGlobalScope(editor,By.res(EPUB_EDITOR));
        EpubProof name=epubGlobalScope(editor,By.res("document_name"));
        if(!epubProofSame(root,globalRoot,true,true)||name==null||!"book.epub".equals(name.shape.text())||!epubOwned(root,name))
            return EpubInputPair.reject(QaTrace.Reason.EPUB_FIELD_EDITOR_IDENTITY,false);
        EpubNode pane=epubScrollPane(EPUB_EDITOR);
        if(pane.ambiguous||pane.disabled)return EpubInputPair.reject(pane.ambiguous?QaTrace.Reason.EPUB_FIELD_PANE_AMBIGUOUS:QaTrace.Reason.EPUB_FIELD_PANE_DISABLED,false);
        List<UiObject2> fields=editor.object.findObjects(By.pkg(APP).clazz(EPUB_FIELD));
        List<UiObject2> globalFields=device.findObjects(By.pkg(APP).clazz(EPUB_FIELD));
        if(fields.size()!=2||globalFields.size()!=2)return EpubInputPair.reject(fields.size()>2||globalFields.size()>2?QaTrace.Reason.EPUB_FIELD_PAIR_EXTRA:QaTrace.Reason.EPUB_FIELD_PAIR_COUNT,
                fields.size()<2&&globalFields.size()==fields.size()&&pane.object!=null);
        EpubNode mode=epubNode(editor.object.findObjects(By.pkg(APP).text("Replace text")),false,editor.bounds);
        if(mode.object==null)return EpubInputPair.reject(mode.ambiguous?QaTrace.Reason.EPUB_FIELD_MODE_AMBIGUOUS:QaTrace.Reason.EPUB_FIELD_MODE_MISSING,!mode.ambiguous&&pane.object!=null);
        if(pane.object==null)pane=epubNonScrollingPairPane(editor,mode,fields);
        if(pane.object==null)return EpubInputPair.reject(QaTrace.Reason.EPUB_FIELD_PANE_MISSING,false);
        EpubProof p=new EpubProof(pane),m=epubGlobalScope(pane,By.text("Replace text"));
        if(!epubOwned(root,p)||m==null||!epubProofSame(new EpubProof(mode),m,true,true)||!epubOwned(p,m))
            return EpubInputPair.reject(QaTrace.Reason.EPUB_FIELD_MODE_GEOMETRY,false);
        List<UiObject2> panelFields=pane.object.findObjects(By.pkg(APP).clazz(EPUB_FIELD));
        if(panelFields.size()!=2)return EpubInputPair.reject(QaTrace.Reason.EPUB_FIELD_PAIR_COUNT,panelFields.size()<2&&pane.object.isScrollable());
        EpubGroup old=epubFieldGroup(p,false),replacement=epubFieldGroup(p,true);
        if(old==null||replacement==null){
            // Only a positively identified exact owner/field with an absent
            // caption at a viewport edge may authorize navigation. A missing
            // owner/field tag, duplicate, foreign or wrongly owned caption is
            // not a scroll witness when the two actual EditTexts are present.
            boolean edgeMissing=false,validNavigation=true;String oldValue=null,newValue=null;
            for(boolean next:new boolean[]{false,true}){
                String groupTag=next?EpubReplaceFieldPolicy.REPLACEMENT_GROUP:EpubReplaceFieldPolicy.EXISTING_GROUP;
                String fieldTag=next?EpubReplaceFieldPolicy.REPLACEMENT_FIELD:EpubReplaceFieldPolicy.EXISTING_FIELD;
                String label=next?EPUB_NEW_LABEL:EPUB_OLD_LABEL;
                EpubProof o=epubGlobalScope(pane,By.res(groupTag)),f=epubGlobalScope(pane,By.res(fieldTag));
                if(o==null||f==null||!epubOwned(p,o)||!epubOwned(p,f)||!epubImmediate(o,f)||!f.shape.enabled()||!f.shape.clickable()||
                        !EPUB_FIELD.equals(f.shape.clazz())||!fieldTag.equals(f.shape.res())||
                        !groupTag.equals(o.shape.res())||o.shape.clickable()||o.shape.scrollable()||o.hash==f.hash){
                    validNavigation=false;break;
                }
                EpubSpoken spoken=epubDescription(p,f,label);
                if(spoken==null){validNavigation=false;break;}
                if(next)newValue=f.shape.text();else oldValue=f.shape.text();
                List<UiObject2> all=device.findObjects(By.text(label)),local=pane.object.findObjects(By.text(label));
                if(all.isEmpty()&&local.isEmpty()){
                    if(!EpubReplaceFieldPolicy.missingCaptionEdge(epubBox(pane.bounds),p.shape.display(),next,o.shape,f.shape,true,true,true,true,true)){validNavigation=false;break;}
                    edgeMissing=true;
                }else if((next?replacement:old)==null){validNavigation=false;break;}
            }
            return EpubInputPair.reject(QaTrace.Reason.EPUB_FIELD_PAIR_LABELS,edgeMissing&&validNavigation&&pane.object.isScrollable()&&
                    EpubReplaceFieldPolicy.values(phase,oldValue,newValue,FormatIndependent.OLD_EPUB,FormatIndependent.NEW_EPUB));
        }
        List<EpubProof> nodes=new ArrayList<>(List.of(root,name,p,m,old.owner,old.label,old.field,replacement.owner,replacement.label,replacement.field));
        if(!old.spoken.direct)nodes.add(old.spoken.node);
        if(!replacement.spoken.direct)nodes.add(replacement.spoken.node);
        Set<Integer> unique=new HashSet<>();for(EpubProof n:nodes)if(!unique.add(n.hash)||n.shape.display()!=root.shape.display()||n.node.object.hashCode()!=n.hash)
            return EpubInputPair.reject(QaTrace.Reason.EPUB_FIELD_PAIR_GEOMETRY,false);
        for(List<UiObject2> set:List.of(fields,globalFields,panelFields)){
            int oldCount=0,newCount=0;
            for(UiObject2 f:set){EpubNode n=epubNode(List.of(f),true,pane.bounds);
                if(n.object==null)return EpubInputPair.reject(QaTrace.Reason.EPUB_FIELD_PAIR_DISABLED,false);
                EpubProof exact=new EpubProof(n);
                if(epubProofSame(old.field,exact,true,true))oldCount++;
                if(epubProofSame(replacement.field,exact,true,true))newCount++;
            }
            if(oldCount!=1||newCount!=1)return EpubInputPair.reject(QaTrace.Reason.EPUB_FIELD_PAIR_LABELS,false);
        }
        if(!EpubReplaceFieldPolicy.values(phase,old.field.shape.text(),replacement.field.shape.text(),FormatIndependent.OLD_EPUB,FormatIndependent.NEW_EPUB))
            return EpubInputPair.reject(QaTrace.Reason.EPUB_FIELD_PAIR_VALUE,false);
        if(!EpubReplaceFieldPolicy.pair(epubBox(pane.bounds),root.shape.display(),old.policy(),replacement.policy(),phase,FormatIndependent.OLD_EPUB,FormatIndependent.NEW_EPUB,true,true))
            return EpubInputPair.reject(QaTrace.Reason.EPUB_FIELD_PAIR_GEOMETRY,pane.object.isScrollable()&&
                    EpubReplaceFieldPolicy.pairStructure(epubBox(pane.bounds),root.shape.display(),old.policy(),replacement.policy(),phase,FormatIndependent.OLD_EPUB,FormatIndependent.NEW_EPUB,true,true)&&
                    (old.owner.node.bounds.top==pane.bounds.top||replacement.owner.node.bounds.bottom==pane.bounds.bottom));
        if(!APP.equals(device.getCurrentPackageName())||!EpubReplaceFieldPolicy.flagsPreserved(flags,epubHierarchyFlags(),EPUB_HIERARCHY_FLAG))
            return EpubInputPair.reject(QaTrace.Reason.EPUB_FIELD_FOREGROUND,false);
        return new EpubInputPair(phase==EpubReplaceFieldPolicy.Phase.EMPTY?old.field.node:replacement.field.node,root,name,p,m,old,replacement,flags,QaTrace.Reason.NONE,false);
    }
    private boolean epubGroupSame(EpubGroup a,EpubGroup b,boolean bounds,boolean value){
        return a!=null&&b!=null&&a.spoken.direct==b.spoken.direct&&epubProofSame(a.owner,b.owner,bounds,true)&&epubProofSame(a.label,b.label,bounds,true)
                &&epubProofSame(a.field,b.field,bounds,value)&&epubProofSame(a.spoken.node,b.spoken.node,bounds,value);
    }
    private boolean epubPairSame(EpubInputPair a,EpubInputPair b,boolean bounds,boolean values){
        return a!=null&&b!=null&&a.target.object!=null&&b.target.object!=null&&a.flags==b.flags
                &&epubProofSame(a.root,b.root,bounds,true)&&epubProofSame(a.name,b.name,bounds,true)&&epubProofSame(a.pane,b.pane,bounds,true)
                &&epubProofSame(a.mode,b.mode,bounds,true)&&epubGroupSame(a.old,b.old,bounds,values)&&epubGroupSame(a.replacement,b.replacement,bounds,values)
                &&APP.equals(device.getCurrentPackageName());
    }
    private EpubInputPair awaitEpubInput(boolean replacement,long end){
        EpubReplaceFieldPolicy.Phase phase=replacement?EpubReplaceFieldPolicy.Phase.OLD:EpubReplaceFieldPolicy.Phase.EMPTY;
        int down=0,up=0;boolean reverse=false;
        QaTrace.Reason last=QaTrace.Reason.EPUB_FIELD_PAIR_COUNT;
        while(SystemClock.uptimeMillis()<end){
            EpubNode scroll=null;
            try{
                EpubInputPair first=epubInputPair(phase);
                if(first.target.object!=null){
                    SystemClock.sleep(200);
                    EpubInputPair fresh=epubInputPair(phase);
                    if(epubPairSame(first,fresh,true,true)&&(!replacement||epubPairSame(epubVerifiedPair,fresh,false,true))&&APP.equals(fresh.target.object.getApplicationPackage())&&
                            EPUB_FIELD.equals(fresh.target.object.getClassName())&&fresh.target.object.isEnabled()&&
                            fresh.target.object.isClickable()&&fresh.target.bounds.equals(fresh.target.object.getVisibleBounds())&&
                            SystemClock.uptimeMillis()<end)return fresh;
                    last=fresh.reason==QaTrace.Reason.NONE?QaTrace.Reason.EPUB_FIELD_PAIR_UNSTABLE:fresh.reason;
                }else{
                    last=first.reason;
                    SystemClock.sleep(200);
                    EpubInputPair next=epubInputPair(phase);
                    if(next.target.object==null)last=next.reason;
                    if(first.mayScroll&&next.mayScroll&&first.reason==next.reason&&
                            ((!reverse&&down<8)||(reverse&&up<8))){
                        int scrollFlags=epubHierarchyFlags();
                        EpubNode rootA=epubRoot(EPUB_EDITOR),a=epubScrollPane(EPUB_EDITOR);
                        EpubNode rootB=epubRoot(EPUB_EDITOR),b=epubScrollPane(EPUB_EDITOR);
                        if(rootA.object!=null&&rootB.object!=null&&epubSameField(rootA,rootB)&&
                                epubSameField(epubTagged(rootA,"document_name","book.epub"),epubTagged(rootB,"document_name","book.epub"))&&
                                a.object!=null&&b.object!=null&&epubSameField(a,b)&&APP.equals(device.getCurrentPackageName())&&
                                b.object.isEnabled()&&b.object.isScrollable()&&b.bounds.equals(b.object.getVisibleBounds())&&EpubReplaceFieldPolicy.flagsPreserved(scrollFlags,epubHierarchyFlags(),EPUB_HIERARCHY_FLAG))scroll=b;
                        else last=QaTrace.Reason.EPUB_FIELD_SCROLL_PREACTION_UNSTABLE;
                    }
                }
            }catch(StaleObjectException stale){
                last=QaTrace.Reason.EPUB_FIELD_PREINPUT_STALE;scroll=null;
            }
            if(scroll!=null&&SystemClock.uptimeMillis()<end){
                // Small bounded searches allow both adjacent fields + mode
                // to be visible together, without guessing individual coordinates.
                final boolean more;
                try{more=scroll.object.scroll(reverse?Direction.UP:Direction.DOWN,.25f);}
                catch(StaleObjectException stale){QaTrace.require(false,QaTrace.Reason.EPUB_FIELD_SCROLL_ATTEMPT_STALE);return EpubInputPair.reject(QaTrace.Reason.EPUB_FIELD_SCROLL_ATTEMPT_STALE,false);}
                if(reverse)up++;else down++;
                if(!reverse&&(!more||down>=8))reverse=true;
                else if(reverse&&!more)up=8;
            }
            SystemClock.sleep(150);
        }
        QaTrace.require(false,last);return EpubInputPair.reject(last,false);
    }
    private void epubField(String label,String value){
        boolean replacement=EPUB_NEW_LABEL.equals(label);
        QaTrace.require(replacement?FormatIndependent.NEW_EPUB.equals(value):
                EPUB_OLD_LABEL.equals(label)&&FormatIndependent.OLD_EPUB.equals(value),QaTrace.Reason.EPUB_FIELD_PAIR_VALUE);
        if(replacement)QaTrace.require(epubPairWitnessed&&epubOldVerified&&epubVerifiedPair!=null,QaTrace.Reason.EPUB_FIELD_PAIR_NOT_WITNESSED);
        long inputDeadline=SystemClock.uptimeMillis()+WAIT;EpubInputPair before=awaitEpubInput(replacement,inputDeadline);
        EpubReplaceFieldPolicy.Phase pre=replacement?EpubReplaceFieldPolicy.Phase.OLD:EpubReplaceFieldPolicy.Phase.EMPTY,
                post=replacement?EpubReplaceFieldPolicy.Phase.BOTH:EpubReplaceFieldPolicy.Phase.OLD;
        final EpubInputPair[] acted={null};
        // Final full source+geometry+value rebind, then only one setText on
        // the exact actual tagged EditText. Never retry an uncertain action.
        try{
            EpubReplaceFieldPolicy.once(before,()->epubInputPair(pre),(a,b)->epubPairSame(a,b,true,true),at->{
                QaTrace.require(APP.equals(device.getCurrentPackageName())&&at.target.object.isEnabled()&&at.target.object.isClickable()&&
                        at.target.bounds.equals(at.target.object.getVisibleBounds())&&EpubReplaceFieldPolicy.flagsPreserved(at.flags,epubHierarchyFlags(),EPUB_HIERARCHY_FLAG)&&SystemClock.uptimeMillis()<inputDeadline,
                        QaTrace.Reason.EPUB_FIELD_PAIR_UNSTABLE);
                acted[0]=at;at.target.object.setText(value);
            });
        }catch(StaleObjectException stale){QaTrace.require(false,QaTrace.Reason.EPUB_FIELD_INPUT_ATTEMPT_STALE);return;}
        catch(AssertionError refusal){QaTrace.require(false,QaTrace.Reason.EPUB_FIELD_PAIR_UNSTABLE);return;}
        if(!replacement)epubPairWitnessed=true;
        long end=SystemClock.uptimeMillis()+WAIT;
        QaTrace.Reason last=QaTrace.Reason.EPUB_FIELD_POST_VALUE_MISSING;
        while(SystemClock.uptimeMillis()<end){
            try{
                EpubInputPair first=epubInputPair(post);SystemClock.sleep(150);EpubInputPair fresh=epubInputPair(post);
                if(epubPairSame(first,fresh,true,true)&&epubPairSame(acted[0],fresh,false,false)&&SystemClock.uptimeMillis()<end){
                    epubVerifiedPair=fresh;if(!replacement)epubOldVerified=true;return;
                }
                last=fresh.target.object!=null?QaTrace.Reason.EPUB_FIELD_POST_VALUE_UNSTABLE:fresh.reason;
            }catch(StaleObjectException stale){last=QaTrace.Reason.EPUB_FIELD_VALUE_STALE;}
            SystemClock.sleep(150);
        }
        QaTrace.require(false,last);
    }
    private EpubNode epubTagged(EpubNode root,String tag,String label){
        if(root.object==null)return root;
        EpubNode node=epubNode(root.object.findObjects(By.pkg(APP).res(tag)),false,root.bounds);
        if(node.object==null)return node;
        if(!tag.equals(node.object.getResourceName()))return EpubNode.missing();
        if(label!=null&&!label.equals(node.object.getText())){
            EpubNode child=epubNode(node.object.findObjects(By.pkg(APP).text(label)),false,node.bounds);
            if(child.object==null)return child;
        }
        return node;
    }
    // EPUB Apply and Save Copy are separate from the already successful
    // field, PDF and notebook paths. All preflight retries below are
    // observations only; an attempted UI action is never replayed.
    private static final String EPUB_APPLIED_MESSAGE="Edit applied in private session. Save copy to keep it.";
    private static final String EPUB_SAVED_MESSAGE="Saved copy verified byte-for-byte. The original source was not modified.";
    private boolean epubEditValuesVerified;
    private static final class EpubApplyWitness {
        final EpubNode control;final android.graphics.Rect editor,pane,mode,label,oldValue,newValue;final EpubInputPair pair;
        final QaTrace.Reason reason;final boolean mayScroll;
        EpubApplyWitness(EpubNode c,android.graphics.Rect e,android.graphics.Rect p,android.graphics.Rect m,android.graphics.Rect l,
                         android.graphics.Rect old,android.graphics.Rect replacement,EpubInputPair pair,QaTrace.Reason r,boolean scroll){
            control=c;editor=e;pane=p;mode=m;label=l;oldValue=old;newValue=replacement;this.pair=pair;reason=r;mayScroll=scroll;
        }
        static EpubApplyWitness fail(QaTrace.Reason r,boolean scroll){
            return new EpubApplyWitness(EpubNode.missing(),null,null,null,null,null,null,null,r,scroll);
        }
        boolean same(EpubApplyWitness b){
            return control.object!=null&&b.control.object!=null&&control.object.equals(b.control.object)&&control.bounds.equals(b.control.bounds)&&editor.equals(b.editor)&&
                    pane.equals(b.pane)&&mode.equals(b.mode)&&label.equals(b.label)&&oldValue.equals(b.oldValue)&&newValue.equals(b.newValue);
        }
    }
    private EpubApplyWitness epubApplyObserve(){
        if(!APP.equals(device.getCurrentPackageName()))return EpubApplyWitness.fail(QaTrace.Reason.EPUB_APPLY_FOREGROUND,false);
        EpubNode editor=epubRoot(EPUB_EDITOR);
        if(editor.object==null||epubTagged(editor,"document_name","book.epub").object==null||
                !editor.object.findObjects(By.pkg(APP).text("OEBPS/two.xhtml")).isEmpty())
            return EpubApplyWitness.fail(QaTrace.Reason.EPUB_APPLY_EDITOR_IDENTITY,false);
        if(!epubPairWitnessed||!epubOldVerified||!epubEditValuesVerified||
                epubTagged(editor,"editor_save_state","Original unchanged").object==null||
                !editor.object.findObjects(By.pkg(APP).res("editor_progress")).isEmpty())
            return EpubApplyWitness.fail(QaTrace.Reason.EPUB_APPLY_EDITOR_STATE,false);
        // Only the already verified authoring chapter/title/mode: the sole
        // intervening actions were the two actual field inputs. Neither
        // field changes the chapter/title/mode in EpubPanel.
        EpubNode pane=epubScrollPane(EPUB_EDITOR);
        if(pane.ambiguous||pane.disabled)return EpubApplyWitness.fail(QaTrace.Reason.EPUB_APPLY_PANE,false);
        EpubNode mode=epubNode(editor.object.findObjects(By.pkg(APP).text("Replace text")),false,editor.bounds);
        if(mode.object==null)return EpubApplyWitness.fail(QaTrace.Reason.EPUB_APPLY_MODE,!mode.ambiguous&&pane.object!=null);
        List<UiObject2> all=editor.object.findObjects(By.pkg(APP).clazz(EPUB_FIELD));
        if(all.size()!=2)return EpubApplyWitness.fail(QaTrace.Reason.EPUB_APPLY_VALUES,all.size()<2&&pane.object!=null);
        // Exact field proof is already mandatory before this stage.
        // Reobserve both actual values; a clipped/missing/contradictory
        // witness authorizes at most bounded actual scrolling, not Apply.
        int old=0,replacement=0;android.graphics.Rect oldBounds=null,newBounds=null;
        for(UiObject2 f:all){
            if(!APP.equals(f.getApplicationPackage())||!f.isEnabled()||!epubInside(f.getVisibleBounds(),editor.bounds))
                return EpubApplyWitness.fail(QaTrace.Reason.EPUB_APPLY_VALUES,false);
            if(FormatIndependent.OLD_EPUB.equals(f.getText())){old++;oldBounds=new android.graphics.Rect(f.getVisibleBounds());}
            else if(FormatIndependent.NEW_EPUB.equals(f.getText())){replacement++;newBounds=new android.graphics.Rect(f.getVisibleBounds());}
            else return EpubApplyWitness.fail(QaTrace.Reason.EPUB_APPLY_VALUES,false);
        }
        if(old!=1||replacement!=1)return EpubApplyWitness.fail(QaTrace.Reason.EPUB_APPLY_VALUES,false);
        if(pane.object==null)pane=epubNonScrollingPairPane(editor,mode,all);
        if(pane.object==null)return EpubApplyWitness.fail(QaTrace.Reason.EPUB_APPLY_PANE,false);
        List<UiObject2> paneFields=pane.object.findObjects(By.pkg(APP).clazz(EPUB_FIELD));
        if(paneFields.size()!=2||!paneFields.containsAll(all)||
                !epubInside(all.get(0).getVisibleBounds(),pane.bounds)||!epubInside(all.get(1).getVisibleBounds(),pane.bounds)||
                android.graphics.Rect.intersects(all.get(0).getVisibleBounds(),all.get(1).getVisibleBounds()))
            return EpubApplyWitness.fail(QaTrace.Reason.EPUB_APPLY_VALUES,paneFields.size()<2&&pane.object.isScrollable());
        if(!epubInside(mode.bounds,pane.bounds))return EpubApplyWitness.fail(QaTrace.Reason.EPUB_APPLY_MODE,pane.object.isScrollable());
        EpubNode label=epubNode(pane.object.findObjects(By.pkg(APP).text("Apply edit")),false,pane.bounds);
        if(label.object==null)return EpubApplyWitness.fail(label.ambiguous?QaTrace.Reason.EPUB_APPLY_LABEL_AMBIGUOUS:QaTrace.Reason.EPUB_APPLY_LABEL_MISSING,!label.ambiguous&&pane.object.isScrollable());
        List<UiObject2> global=device.findObjects(By.pkg(APP).text("Apply edit"));
        if(global.size()!=1||!global.get(0).equals(label.object))return EpubApplyWitness.fail(QaTrace.Reason.EPUB_APPLY_LABEL_AMBIGUOUS,false);
        EpubNode action=epubAction(label,pane.bounds,EPUB_EDITOR);
        if(action.object==null||action.bounds.equals(pane.bounds)||!action.object.isEnabled()||!action.object.isClickable())
            return EpubApplyWitness.fail(QaTrace.Reason.EPUB_APPLY_CONTROL_DISABLED,false);
        if(android.graphics.Rect.intersects(action.bounds,oldBounds)||android.graphics.Rect.intersects(action.bounds,newBounds)||
                android.graphics.Rect.intersects(action.bounds,mode.bounds))
            return EpubApplyWitness.fail(QaTrace.Reason.EPUB_APPLY_CONTROL_GEOMETRY,false);
        EpubInputPair paired=epubInputPair(EpubReplaceFieldPolicy.Phase.BOTH);
        if(paired.target.object==null)return EpubApplyWitness.fail(QaTrace.Reason.EPUB_APPLY_VALUES,paired.mayScroll&&pane.object.isScrollable());
        if(!epubPairSame(epubVerifiedPair,paired,false,true)||!epubSameField(editor,paired.root.node)||!epubSameField(pane,paired.pane.node)||
                !epubSameField(mode,paired.mode.node)||!oldBounds.equals(paired.old.field.node.bounds)||!newBounds.equals(paired.replacement.field.node.bounds))
            return EpubApplyWitness.fail(QaTrace.Reason.EPUB_APPLY_VALUES,false);
        if(!APP.equals(device.getCurrentPackageName()))return EpubApplyWitness.fail(QaTrace.Reason.EPUB_APPLY_FOREGROUND,false);
        return new EpubApplyWitness(action,editor.bounds,pane.bounds,mode.bounds,label.bounds,oldBounds,newBounds,paired,QaTrace.Reason.NONE,false);
    }
    private void epubApply(){
        long end=SystemClock.uptimeMillis()+WAIT;int down=0,up=0;boolean reverse=false;
        QaTrace.Reason last=QaTrace.Reason.EPUB_APPLY_LABEL_MISSING;
        while(SystemClock.uptimeMillis()<end){
            EpubNode scroll=null,action=null;
            try{
                EpubApplyWitness first=epubApplyObserve();last=first.reason;
                SystemClock.sleep(200);
                EpubApplyWitness fresh=epubApplyObserve();
                if(first.same(fresh)&&epubPairSame(first.pair,fresh.pair,true,true)&&APP.equals(fresh.control.object.getApplicationPackage())&&
                        APP.equals(device.getCurrentPackageName())&&fresh.control.object.isEnabled()&&fresh.control.object.isClickable()&&
                        fresh.control.bounds.equals(fresh.control.object.getVisibleBounds())&&SystemClock.uptimeMillis()<end)action=fresh.control;
                else if(fresh.control.object!=null)last=QaTrace.Reason.EPUB_APPLY_FRESH_CHANGED;
                else{
                    last=fresh.reason;
                    if(first.mayScroll&&fresh.mayScroll&&first.reason==fresh.reason&&
                            ((!reverse&&down<8)||(reverse&&up<8))){
                        EpubNode rootA=epubRoot(EPUB_EDITOR),a=epubScrollPane(EPUB_EDITOR);
                        EpubNode rootB=epubRoot(EPUB_EDITOR),b=epubScrollPane(EPUB_EDITOR);
                        if(rootA.object!=null&&rootB.object!=null&&rootA.bounds.equals(rootB.bounds)&&
                                epubTagged(rootA,"document_name","book.epub").object!=null&&epubTagged(rootB,"document_name","book.epub").object!=null&&
                                a.object!=null&&b.object!=null&&a.bounds.equals(b.bounds)&&APP.equals(device.getCurrentPackageName())&&
                                b.object.isEnabled()&&b.object.isScrollable()&&b.bounds.equals(b.object.getVisibleBounds()))scroll=b;
                        else last=QaTrace.Reason.EPUB_APPLY_SCROLL_PREACTION;
                    }
                }
            }catch(StaleObjectException stale){last=QaTrace.Reason.EPUB_APPLY_PREINPUT_STALE;scroll=null;action=null;}
            if(action!=null&&SystemClock.uptimeMillis()<end){
                try{action.object.click();}
                catch(StaleObjectException stale){QaTrace.require(false,QaTrace.Reason.EPUB_APPLY_ACTION_STALE);}
                return;
            }
            if(scroll!=null&&SystemClock.uptimeMillis()<end){
                final boolean more;
                try{more=scroll.object.scroll(reverse?Direction.UP:Direction.DOWN,.25f);}
                catch(StaleObjectException stale){QaTrace.require(false,QaTrace.Reason.EPUB_APPLY_SCROLL_STALE);return;}
                if(reverse)up++;else down++;
                if(!reverse&&(!more||down>=8))reverse=true;else if(reverse&&!more)up=8;
            }
            SystemClock.sleep(150);
        }
        QaTrace.require(false,last);
    }
    // The successful PDF path's exact DocumentsUI read-only observations
    // already prove Android's actual roots_list/title, filename and button1
    // identity. EPUB reuses those observations, never PDF's action routine,
    // and translates only fixed enumerated failure classes.
    private static PdfSaveWitness epubPickerObservation(PdfSaveWitness observed){
        if(observed.node!=null)return observed;
        String kind=observed.reason.name();
        QaTrace.require(kind.startsWith("PDF_SAVE_"),QaTrace.Reason.EPUB_SAVE_CONTROL_IDENTITY);
        return PdfSaveWitness.fail(QaTrace.Reason.valueOf("EPUB_SAVE_"+kind.substring("PDF_SAVE_".length())));
    }
    private PdfSaveWitness epubSaveApp(boolean saved){
        if(!APP.equals(device.getCurrentPackageName()))return PdfSaveWitness.fail(QaTrace.Reason.EPUB_SAVE_FOREGROUND);
        EpubNode editor=epubRoot(EPUB_EDITOR);if(editor.object==null)return PdfSaveWitness.fail(QaTrace.Reason.EPUB_SAVE_EDITOR_ROOT);
        // Read-only exact tag helper also refuses a duplicate in the
        // foreground app outside this authenticated editor.
        if(pdfSaveTag(editor.object,"document_name","book.epub")==null)return PdfSaveWitness.fail(QaTrace.Reason.EPUB_SAVE_EDITOR_IDENTITY);
        if(!editor.object.findObjects(By.pkg(APP).res("editor_progress")).isEmpty())return PdfSaveWitness.fail(QaTrace.Reason.EPUB_SAVE_EDITOR_BUSY);
        UiObject2 state=pdfSaveTag(editor.object,"editor_save_state",saved?"Verified copy saved":"Unsaved changes");
        if(state==null)return PdfSaveWitness.fail(QaTrace.Reason.EPUB_SAVE_EDITOR_STATE);
        UiObject2 message=pdfSaveTag(editor.object,"editor_message",saved?EPUB_SAVED_MESSAGE:EPUB_APPLIED_MESSAGE);
        if(message==null)return PdfSaveWitness.fail(QaTrace.Reason.EPUB_SAVE_EDITOR_MESSAGE);
        UiObject2 target=saved?message:pdfSaveTag(editor.object,"editor_save_copy","Save copy");
        if(target==null)return PdfSaveWitness.fail(QaTrace.Reason.EPUB_SAVE_CONTROL_IDENTITY);
        if(!saved&&(!target.isEnabled()||!target.isClickable()))return PdfSaveWitness.fail(QaTrace.Reason.EPUB_SAVE_CONTROL_DISABLED);
        return epubPickerObservation(pdfSaveFound(target,editor.bounds,target.getVisibleBounds(),saved?PdfSaveKind.STATUS:PdfSaveKind.APP_SAVE,APP));
    }
    private PdfSaveWitness epubSaveRead(java.util.function.Supplier<PdfSaveWitness> lookup){
        try{return lookup.get();}catch(StaleObjectException stale){return PdfSaveWitness.fail(QaTrace.Reason.EPUB_SAVE_PREINPUT_STALE);}
    }
    private PdfSaveWitness epubSaveAwait(java.util.function.Supplier<PdfSaveWitness> lookup,long end){
        QaTrace.Reason last=QaTrace.Reason.EPUB_SAVE_PREINPUT_STALE;
        do{
            PdfSaveWitness a=epubSaveRead(lookup);last=a.reason;
            if(a.node!=null){
                PdfSaveWitness b=epubSaveRead(lookup);
                if(a.same(b)&&b.pkg.equals(device.getCurrentPackageName())&&SystemClock.uptimeMillis()<end)return b;
                last=b.reason==QaTrace.Reason.NONE?QaTrace.Reason.EPUB_SAVE_FRESH_CHANGED:b.reason;
            }
            SystemClock.sleep(150);
        }while(SystemClock.uptimeMillis()<end);
        QaTrace.require(false,last);return PdfSaveWitness.fail(last);
    }
    private PdfSaveWitness epubSaveAwait(java.util.function.Supplier<PdfSaveWitness> lookup){
        return epubSaveAwait(lookup,SystemClock.uptimeMillis()+WAIT);
    }
    private void epubSaveAction(java.util.function.Supplier<PdfSaveWitness> lookup,PdfSaveKind kind,String input,QaTrace.Reason attemptedStale){
        long end=SystemClock.uptimeMillis()+WAIT;
        QaTrace.Reason last=QaTrace.Reason.EPUB_SAVE_PREINPUT_STALE;
        do{
            PdfSaveWitness observed=epubSaveAwait(lookup,end),fresh=epubSaveRead(lookup);
            if(fresh.node==null){last=fresh.reason;SystemClock.sleep(150);continue;}
            boolean ready;
            try{ready=observed.same(fresh)&&fresh.kind==kind&&fresh.pkg.equals(device.getCurrentPackageName())&&
                    fresh.pkg.equals(fresh.node.getApplicationPackage())&&fresh.node.isEnabled()&&fresh.bounds.equals(fresh.node.getVisibleBounds())&&
                    (input!=null?EPUB_FIELD.equals(fresh.node.getClassName()):fresh.node.isClickable());}
            catch(StaleObjectException stale){last=QaTrace.Reason.EPUB_SAVE_PREINPUT_STALE;SystemClock.sleep(150);continue;}
            if(!ready){last=QaTrace.Reason.EPUB_SAVE_FRESH_CHANGED;SystemClock.sleep(150);continue;}
            if(SystemClock.uptimeMillis()>=end)break;
            try{if(input==null)fresh.node.click();else fresh.node.setText(input);}
            catch(StaleObjectException stale){QaTrace.require(false,attemptedStale);}
            return;
        }while(SystemClock.uptimeMillis()<end);
        QaTrace.require(false,last);
    }
    // One Save Copy action already occurred. A still-foreground editor
    // does NOT prove that the click was ignored or that a picker was
    // never dispatched. Observe only fixed source-owned classifications,
    // never replay a click or emit a raw message/exception/document value.
    enum EpubPickerState { WORKING, DIRTY, ORIGINAL, SAVED, UNKNOWN }
    enum EpubPickerMessage { APPLIED, FLUSH_FAILED, EXPORT_REJECTED, DOCUMENT_CHANGED, NO_EXPORT, PROVIDER_FAILED, SAF_NOT_VERIFIED, SAF_REFUSED, SAVED, SAVED_EARLIER, OTHER }
    enum EpubPickerRecovery { PENDING, CHECKPOINTING, VERIFIED, FAILED, RETAINED, READY, EARLIER, UNKNOWN, AMBIGUOUS }
    static EpubPickerState epubPickerState(String text){
        if("Working…".equals(text))return EpubPickerState.WORKING;
        if("Unsaved changes".equals(text))return EpubPickerState.DIRTY;
        if("Original unchanged".equals(text))return EpubPickerState.ORIGINAL;
        if("Verified copy saved".equals(text))return EpubPickerState.SAVED;
        return EpubPickerState.UNKNOWN;
    }
    static EpubPickerMessage epubPickerMessage(String text){
        if(EPUB_APPLIED_MESSAGE.equals(text))return EpubPickerMessage.APPLIED;
        if("Private recovery could not be verified. Retry Save copy; original unchanged.".equals(text))return EpubPickerMessage.FLUSH_FAILED;
        if(text!=null&&text.startsWith("EPUB export rejected: "))return EpubPickerMessage.EXPORT_REJECTED;
        if("Document changed; choose Save copy again.".equals(text))return EpubPickerMessage.DOCUMENT_CHANGED;
        if("No verified export for this editor.".equals(text))return EpubPickerMessage.NO_EXPORT;
        if("Save not verified: provider operation failed. Destination may be partial; original unchanged; working copy retained.".equals(text))return EpubPickerMessage.PROVIDER_FAILED;
        if("Choose a new file, not the original source.".equals(text)||
                "Save copy exceeds the supported size limit. Original unchanged; working copy retained.".equals(text)||
                "Invalid save destination; choose a local document provider.".equals(text))return EpubPickerMessage.SAF_REFUSED;
        // SafCopyGate.failureMessage builds these finite source-owned EPUB
        // status combinations; don't classify unknown exception text.
        for(String detail:new String[]{"Document permission denied or lost; choose a new destination","Destination write failed","Destination readback did not match or could not be completed"})
            for(String partial:new String[]{"Destination may be partial; ","No write attempted; "})
                if(("Save not verified: "+detail+". "+partial+"private stage retained for retry until close.").equals(text))return EpubPickerMessage.SAF_NOT_VERIFIED;
        if(EPUB_SAVED_MESSAGE.equals(text))return EpubPickerMessage.SAVED;
        if("Saved an earlier verified copy. Newer edits remain in the editor.".equals(text))return EpubPickerMessage.SAVED_EARLIER;
        return EpubPickerMessage.OTHER;
    }
    static QaTrace.Reason epubPickerAppClassification(EpubPickerState state,EpubPickerMessage message,EpubPickerRecovery recovery,boolean progress,boolean saveEnabled){
        // Exact visible failure is stronger than any inferred state of the
        // coordinator. All branches remain FAIL reasons, never picker PASS.
        switch(message){
            case FLUSH_FAILED:return QaTrace.Reason.EPUB_SAVE_PICKER_APP_RECOVERY_FLUSH_FAILED;
            case EXPORT_REJECTED:return QaTrace.Reason.EPUB_SAVE_PICKER_APP_EXPORT_REJECTED;
            case DOCUMENT_CHANGED:return QaTrace.Reason.EPUB_SAVE_PICKER_APP_DOCUMENT_CHANGED;
            case NO_EXPORT:return QaTrace.Reason.EPUB_SAVE_PICKER_APP_NO_EXPORT;
            case PROVIDER_FAILED:return QaTrace.Reason.EPUB_SAVE_PICKER_APP_PROVIDER_FAILED;
            case SAF_NOT_VERIFIED:return QaTrace.Reason.EPUB_SAVE_PICKER_APP_SAF_NOT_VERIFIED;
            case SAF_REFUSED:return QaTrace.Reason.EPUB_SAVE_PICKER_APP_SAF_REFUSED;
            case SAVED:return QaTrace.Reason.EPUB_SAVE_PICKER_APP_SAVED_WITHOUT_PICKER;
            case SAVED_EARLIER:return QaTrace.Reason.EPUB_SAVE_PICKER_APP_SAVED_EARLIER;
            case OTHER:return QaTrace.Reason.EPUB_SAVE_PICKER_APP_OTHER_MESSAGE;
            default:break;
        }
        if(state==EpubPickerState.UNKNOWN)return QaTrace.Reason.EPUB_SAVE_PICKER_APP_STATE_UNKNOWN;
        if(state==EpubPickerState.WORKING){
            if(saveEnabled)return QaTrace.Reason.EPUB_SAVE_PICKER_APP_INCONSISTENT;
            if(progress)return recovery==EpubPickerRecovery.CHECKPOINTING?
                    QaTrace.Reason.EPUB_SAVE_PICKER_APP_WORKING_CHECKPOINT:QaTrace.Reason.EPUB_SAVE_PICKER_APP_WORKING_PROGRESS;
            // Source pending state includes saveSnapshot; the label alone
            // does not identify which pending operation kept it working.
            return QaTrace.Reason.EPUB_SAVE_PICKER_APP_WORKING_NO_PROGRESS;
        }
        if(progress)return QaTrace.Reason.EPUB_SAVE_PICKER_APP_INCONSISTENT;
        if(state==EpubPickerState.DIRTY){
            if(!saveEnabled)return QaTrace.Reason.EPUB_SAVE_PICKER_APP_DIRTY_SAVE_DISABLED;
            switch(recovery){
                case VERIFIED:return QaTrace.Reason.EPUB_SAVE_PICKER_APP_DIRTY_RECOVERY_VERIFIED;
                case FAILED:return QaTrace.Reason.EPUB_SAVE_PICKER_APP_DIRTY_RECOVERY_FAILED;
                case PENDING:return QaTrace.Reason.EPUB_SAVE_PICKER_APP_DIRTY_RECOVERY_PENDING;
                case CHECKPOINTING:return QaTrace.Reason.EPUB_SAVE_PICKER_APP_DIRTY_RECOVERY_CHECKPOINT;
                default:return QaTrace.Reason.EPUB_SAVE_PICKER_APP_DIRTY_APPLIED;
            }
        }
        return QaTrace.Reason.EPUB_SAVE_PICKER_APP_APPLIED_CLEAN;
    }
    private static final class EpubPickerAppSample {
        final QaTrace.Reason reason;
        final EpubPickerState state;final EpubPickerMessage message;final EpubPickerRecovery recovery;
        final boolean progress,saveEnabled;
        final List<android.graphics.Rect> bounds;
        EpubPickerAppSample(QaTrace.Reason r,EpubPickerState st,EpubPickerMessage msg,EpubPickerRecovery rec,boolean p,boolean enabled,List<android.graphics.Rect> b){
            reason=r;state=st;message=msg;recovery=rec;progress=p;saveEnabled=enabled;bounds=b;
        }
        static EpubPickerAppSample fail(QaTrace.Reason r){return new EpubPickerAppSample(r,null,null,null,false,false,List.of());}
        boolean same(EpubPickerAppSample other){
            return reason==other.reason&&state==other.state&&message==other.message&&recovery==other.recovery&&progress==other.progress&&saveEnabled==other.saveEnabled&&bounds.equals(other.bounds);
        }
    }
    // An exact source-owned OfficeWorkspace tag, positively unique in the
    // real editor and foreground app, independently of its current text.
    private EpubNode epubPickerTag(EpubNode editor,String tag){
        if(editor.object==null)return editor;
        List<UiObject2> all=device.findObjects(By.pkg(APP).res(tag));
        List<UiObject2> own=editor.object.findObjects(By.pkg(APP).res(tag));
        if(all.size()!=1||own.size()!=1||!all.get(0).equals(own.get(0)))
            return new EpubNode(null,null,all.size()>1||own.size()>1,false);
        return epubNode(own,false,editor.bounds);
    }
    private String epubPickerTagText(EpubNode node){
        if(node.object==null)return null;
        // OfficeWorkspace state is one Text; OfficeMessage is a Surface
        // containing one Text. A duplicate/missing/outside label is not
        // evidence. No arbitrary text leaves this private classifier.
        String own=node.object.getText();List<String> children=new ArrayList<>();
        for(UiObject2 child:node.object.findObjects(By.pkg(APP).clazz("android.widget.TextView"))){
            if(!epubInside(child.getVisibleBounds(),node.bounds))continue;
            String text=child.getText();if(text!=null&&!text.isEmpty())children.add(text);
        }
        if(children.size()>1)return null;
        if(own!=null&&!own.isEmpty())return children.isEmpty()||own.equals(children.get(0))?own:null;
        return children.size()==1?children.get(0):null;
    }
    private static final String[] EPUB_RECOVERY_LABELS={"Private recovery pending","Saving private recovery…","Private recovery verified",
            "Recovery failed; editing remains open. Save a copy or retry.","Private recovery retained",
            "Private recovery ready","Recovered an earlier valid generation"};
    private static final EpubPickerRecovery[] EPUB_RECOVERY_VALUES={EpubPickerRecovery.PENDING,EpubPickerRecovery.CHECKPOINTING,EpubPickerRecovery.VERIFIED,
            EpubPickerRecovery.FAILED,EpubPickerRecovery.RETAINED,EpubPickerRecovery.READY,EpubPickerRecovery.EARLIER};
    private static final java.util.regex.Pattern EPUB_RECOVERY_PATTERN=java.util.regex.Pattern.compile(
            Arrays.stream(EPUB_RECOVERY_LABELS).map(java.util.regex.Pattern::quote).collect(java.util.stream.Collectors.joining("|","^(?:",")$")));
    private EpubPickerRecovery epubPickerRecovery(EpubNode editor){
        // One exact finite selector reduces delay before the next real
        // foreground observation; no broad hierarchy dump or raw export.
        EpubNode n=epubNode(editor.object.findObjects(By.pkg(APP).text(EPUB_RECOVERY_PATTERN)),false,editor.bounds);
        if(n.ambiguous)return EpubPickerRecovery.AMBIGUOUS;
        if(n.object==null)return EpubPickerRecovery.UNKNOWN;
        String text=n.object.getText();
        for(int i=0;i<EPUB_RECOVERY_LABELS.length;i++)if(EPUB_RECOVERY_LABELS[i].equals(text))return EPUB_RECOVERY_VALUES[i];
        return EpubPickerRecovery.UNKNOWN;
    }
    private EpubPickerAppSample epubPickerAppObserve(){
        if(!APP.equals(device.getCurrentPackageName()))return EpubPickerAppSample.fail(QaTrace.Reason.EPUB_SAVE_PICKER_APP_FOREGROUND_CHANGED);
        EpubNode editor=epubRoot(EPUB_EDITOR);
        if(editor.object==null){
            if(editor.ambiguous)return EpubPickerAppSample.fail(QaTrace.Reason.EPUB_SAVE_PICKER_APP_ROOT_AMBIGUOUS);
            if(epubRoot(EPUB_HOME).object!=null)return EpubPickerAppSample.fail(QaTrace.Reason.EPUB_SAVE_PICKER_APP_HOME_SURFACE);
            return EpubPickerAppSample.fail(QaTrace.Reason.EPUB_SAVE_PICKER_APP_ROOT_MISSING);
        }
        EpubNode title=epubPickerTag(editor,"document_name");
        if(title.object==null||!"book.epub".equals(epubPickerTagText(title)))return EpubPickerAppSample.fail(QaTrace.Reason.EPUB_SAVE_PICKER_APP_DOCUMENT_IDENTITY);
        EpubNode stateTag=epubPickerTag(editor,"editor_save_state");
        EpubNode messageTag=epubPickerTag(editor,"editor_message");
        String stateText=epubPickerTagText(stateTag),messageText=epubPickerTagText(messageTag);
        if(stateText==null)return EpubPickerAppSample.fail(QaTrace.Reason.EPUB_SAVE_PICKER_APP_STATE_UNAVAILABLE);
        if(messageText==null)return EpubPickerAppSample.fail(QaTrace.Reason.EPUB_SAVE_PICKER_APP_MESSAGE_UNAVAILABLE);
        EpubPickerState state=epubPickerState(stateText);
        EpubPickerMessage message=epubPickerMessage(messageText);
        UiObject2 save=pdfSaveTag(editor.object,"editor_save_copy","Save copy");
        if(save==null)return EpubPickerAppSample.fail(QaTrace.Reason.EPUB_SAVE_PICKER_APP_SAVE_CONTROL);
        boolean saveEnabled=save.isEnabled();
        if(saveEnabled&&!save.isClickable())return EpubPickerAppSample.fail(QaTrace.Reason.EPUB_SAVE_PICKER_APP_SAVE_CONTROL);
        List<UiObject2> progressNodes=device.findObjects(By.pkg(APP).res("editor_progress"));
        boolean progress=!progressNodes.isEmpty();EpubNode progressTag=progress?epubPickerTag(editor,"editor_progress"):EpubNode.missing();
        if(progress&&progressTag.object==null)return EpubPickerAppSample.fail(QaTrace.Reason.EPUB_SAVE_PICKER_APP_PROGRESS_UNAVAILABLE);
        EpubPickerRecovery recovery=epubPickerRecovery(editor);
        if(recovery==EpubPickerRecovery.AMBIGUOUS)return EpubPickerAppSample.fail(QaTrace.Reason.EPUB_SAVE_PICKER_APP_RECOVERY_AMBIGUOUS);
        if(!APP.equals(device.getCurrentPackageName()))return EpubPickerAppSample.fail(QaTrace.Reason.EPUB_SAVE_PICKER_APP_FOREGROUND_CHANGED);
        List<android.graphics.Rect> bounds=new ArrayList<>(List.of(editor.bounds,title.bounds,stateTag.bounds,messageTag.bounds,new android.graphics.Rect(save.getVisibleBounds())));
        if(progress)bounds.add(progressTag.bounds);
        return new EpubPickerAppSample(epubPickerAppClassification(state,message,recovery,progress,saveEnabled),state,message,recovery,progress,saveEnabled,bounds);
    }
    private EpubPickerAppSample epubPickerAppRead(){
        try{return epubPickerAppObserve();}
        catch(StaleObjectException stale){return EpubPickerAppSample.fail(QaTrace.Reason.EPUB_SAVE_PICKER_APP_OBSERVATION_STALE);}
    }
    private String epubSavePickerForeground(){
        long start=SystemClock.uptimeMillis(),end=start+WAIT;QaTrace.Reason last=QaTrace.Reason.EPUB_SAVE_PICKER_FOREIGN;
        do{
            String pkg=device.getCurrentPackageName();
            if(SystemClock.uptimeMillis()<end&&pkg!=null&&PDF_PICKER_PACKAGES.contains(pkg))return pkg;
            if(APP.equals(pkg)){
                // Give the normal picker transition the original lightweight
                // foreground polling path first; only investigate a remaining
                // app after 1.5 seconds, inside the SAME absolute timeout.
                if(SystemClock.uptimeMillis()-start<1500){last=QaTrace.Reason.EPUB_SAVE_PICKER_APP;SystemClock.sleep(150);continue;}
                last=QaTrace.Reason.EPUB_SAVE_PICKER_APP_OBSERVATION_CHANGED;
                EpubPickerAppSample first=epubPickerAppRead();
                if(SystemClock.uptimeMillis()<end){
                    SystemClock.sleep(150);
                    String freshPkg=device.getCurrentPackageName();
                    if(SystemClock.uptimeMillis()<end&&freshPkg!=null&&PDF_PICKER_PACKAGES.contains(freshPkg))return freshPkg;
                    if(APP.equals(freshPkg)){
                        EpubPickerAppSample fresh=epubPickerAppRead();
                        last=first.same(fresh)&&APP.equals(device.getCurrentPackageName())?
                                fresh.reason:QaTrace.Reason.EPUB_SAVE_PICKER_APP_OBSERVATION_CHANGED;
                    }else last=QaTrace.Reason.EPUB_SAVE_PICKER_APP_FOREGROUND_CHANGED;
                }
            }else last=QaTrace.Reason.EPUB_SAVE_PICKER_FOREIGN;
            SystemClock.sleep(150);
        }while(SystemClock.uptimeMillis()<end);
        QaTrace.require(false,last);return null;
    }
    private Export epubSave()throws Exception{
        Set<String> before=outputs();
        trace.stage(EPUB_SAVE_READY);epubSaveAction(()->epubSaveApp(false),PdfSaveKind.APP_SAVE,null,QaTrace.Reason.EPUB_SAVE_ACTION_STALE);
        trace.stage(EPUB_SAVE_PICKER_FOREGROUND);String pkg=epubSavePickerForeground();
        trace.stage(EPUB_SAVE_PICKER_ROOT);PdfSaveWitness choice=epubSaveAwait(()->epubPickerObservation(pdfSavePicker(pkg,false)));
        boolean drawerUsed=choice.kind==PdfSaveKind.DRAWER;
        if(drawerUsed)epubSaveAction(()->epubPickerObservation(pdfSaveMatchingPicker(pkg,false,PdfSaveKind.DRAWER)),PdfSaveKind.DRAWER,null,QaTrace.Reason.EPUB_SAVE_DRAWER_TAP_STALE);
        epubSaveAction(()->epubPickerObservation(pdfSaveMatchingPicker(pkg,drawerUsed,PdfSaveKind.ROOT)),PdfSaveKind.ROOT,null,QaTrace.Reason.EPUB_SAVE_ROOT_TAP_STALE);
        String requested="qa-format-"+UUID.randomUUID().toString().substring(0,8)+".epub";
        trace.stage(EPUB_SAVE_FILENAME);epubSaveAction(()->epubPickerObservation(pdfSaveFilename(pkg,null)),PdfSaveKind.FILENAME,requested,QaTrace.Reason.EPUB_SAVE_ACTION_STALE);
        trace.stage(EPUB_SAVE_FILENAME_VALUE);epubSaveAwait(()->epubPickerObservation(pdfSaveFilename(pkg,requested)));
        trace.stage(EPUB_SAVE_PICKER_CONFIRM);epubSaveAction(()->epubPickerObservation(pdfSaveConfirm(pkg,requested)),PdfSaveKind.CONFIRM,null,QaTrace.Reason.EPUB_SAVE_ACTION_STALE);
        trace.stage(EPUB_SAVE_STATUS);epubSaveAwait(()->epubSaveApp(true));
        trace.stage(EPUB_SAVE_OUTPUT);Set<String> added=outputs();assertTrue(added.containsAll(before));added.removeAll(before);assertEquals("Exactly one newly created SAF output",1,added.size());
        String id=added.iterator().next(),actual=control("format-output-name",id).getString("name");assertEquals(requested,actual);assertEquals(FormatQaProvider.EPUB,FormatQaProvider.mime(id));Uri u=FormatQaProvider.uri(id);
        trace.stage(EPUB_SAVE_GRANTS);assertTrue(nativeLaunch.grant(u,Intent.FLAG_GRANT_READ_URI_PERMISSION)&&nativeLaunch.grant(u,Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
        trace.stage(EPUB_SAVE_READ);byte[] exported=bytes("format-output",id);assertArrayEquals(exported,nativeLaunch.read(u));return new Export(id,actual,exported);
    }
    private EpubNode epubReopenLabel(String name,String label){
        if(!APP.equals(device.getCurrentPackageName()))return EpubNode.missing();
        EpubNode editor=epubRoot(EPUB_EDITOR);
        if(editor.object==null||epubTagged(editor,"document_name",name).object==null)return EpubNode.missing();
        return epubNode(editor.object.findObjects(By.pkg(APP).text(label)),false,editor.bounds);
    }
    private void epubReopenRead(String name,String label){
        long end=SystemClock.uptimeMillis()+WAIT;int down=0,up=0;boolean reverse=false;
        QaTrace.Reason last=QaTrace.Reason.EPUB_REOPEN_LABEL_MISSING;
        while(SystemClock.uptimeMillis()<end){
            EpubNode scroll=null;
            try{
                EpubNode a=epubReopenLabel(name,label),b=epubReopenLabel(name,label);
                if(a.object!=null&&b.object!=null&&a.bounds.equals(b.bounds)&&APP.equals(device.getCurrentPackageName())&&SystemClock.uptimeMillis()<end)return;
                last=a.ambiguous||b.ambiguous?QaTrace.Reason.EPUB_REOPEN_LABEL_AMBIGUOUS:QaTrace.Reason.EPUB_REOPEN_LABEL_MISSING;
                if(a.object==null&&b.object==null&&!a.ambiguous&&!b.ambiguous&&((!reverse&&down<8)||(reverse&&up<8))){
                    EpubNode rootA=epubRoot(EPUB_EDITOR),p=epubScrollPane(EPUB_EDITOR);
                    EpubNode rootB=epubRoot(EPUB_EDITOR),q=epubScrollPane(EPUB_EDITOR);
                    if(rootA.object!=null&&rootB.object!=null&&rootA.bounds.equals(rootB.bounds)&&
                            epubTagged(rootA,"document_name",name).object!=null&&epubTagged(rootB,"document_name",name).object!=null&&
                            p.object!=null&&q.object!=null&&p.bounds.equals(q.bounds)&&APP.equals(device.getCurrentPackageName())&&
                            q.object.isEnabled()&&q.object.isScrollable()&&q.bounds.equals(q.object.getVisibleBounds()))scroll=q;
                    else last=QaTrace.Reason.EPUB_REOPEN_SCROLL_PREACTION;
                }
            }catch(StaleObjectException stale){last=QaTrace.Reason.EPUB_REOPEN_OBSERVATION_STALE;scroll=null;}
            if(scroll!=null&&SystemClock.uptimeMillis()<end){
                final boolean more;
                try{more=scroll.object.scroll(reverse?Direction.UP:Direction.DOWN,.75f);}
                catch(StaleObjectException stale){QaTrace.require(false,QaTrace.Reason.EPUB_REOPEN_SCROLL_STALE);return;}
                if(reverse)up++;else down++;
                if(!reverse&&(!more||down>=8))reverse=true;else if(reverse&&!more)up=8;
            }
            SystemClock.sleep(150);
        }
        QaTrace.require(false,last);
    }
    private boolean epubRetainedState(EpubNode editor,String name){
        if(!APP.equals(device.getCurrentPackageName())||editor.object==null||
                !device.findObjects(By.pkg(APP).res(EPUB_HOME)).isEmpty())return false;
        EpubNode title=epubTagged(editor,"document_name",name);
        EpubNode state=epubTagged(editor,"editor_save_state","Original unchanged");
        EpubNode save=epubTagged(editor,"editor_save_copy","Save copy");
        return title.object!=null&&state.object!=null&&save.object!=null&&!save.object.isEnabled()&&
                editor.object.findObjects(By.pkg(APP).res("editor_progress")).isEmpty()&&APP.equals(device.getCurrentPackageName());
    }
    private RefusalSurface epubKnownPrior(String name)throws Exception{
        if("read-only-rotated.pdf".equals(name))
            return new RefusalSurface(name,name,FormatQaProvider.SHA.get(name),null);
        RefusalSurface recorded=verifiedPdfOutput;
        return recorded!=null&&recorded.name.equals(name)&&FormatQaProvider.output(recorded.id)&&recorded.id.endsWith(".pdf")?recorded:null;
    }
    private void epubPriorIdentity(RefusalSurface surface,boolean before)throws Exception{
        if(!surface.retained())return;
        final boolean source=FormatQaProvider.source(surface.id);
        QaTrace.require(source?"read-only-rotated.pdf".equals(surface.id):FormatQaProvider.output(surface.id)&&surface.id.endsWith(".pdf"),
                QaTrace.Reason.CONTENT_REJECTED);
        if(!source){
            Set<String> inventory=outputs();
            QaTrace.require(inventory.size()<=100&&inventory.contains(surface.id),QaTrace.Reason.OUTPUT_COUNT);
            int matches=0;
            for(String id:inventory)if(surface.name.equals(control("format-output-name",id).getString("name"))){
                QaTrace.require(id.equals(surface.id),QaTrace.Reason.OUTPUT_NAME_INVALID);matches++;
            }
            QaTrace.require(matches==1,QaTrace.Reason.OUTPUT_NAME_INVALID);
        }
        byte[] controlled=bytes(source?"format-source":"format-output",surface.id);
        QaTrace.require(surface.digest.equals(DocxSmokeTest.sha(controlled)),QaTrace.Reason.ORIGINAL_CHANGED);
        if(before){
            Uri uri=FormatQaProvider.uri(surface.id);
            QaTrace.require(nativeLaunch.grant(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION),QaTrace.Reason.LAUNCH_SOURCE_GRANT_MISSING);
            QaTrace.require(Arrays.equals(controlled,nativeLaunch.read(uri)),QaTrace.Reason.LAUNCH_SOURCE_BYTES_MISMATCH);
        }
    }
    private RefusalSurface captureEpubRefusalSurface()throws Exception{
        long end=SystemClock.uptimeMillis()+WAIT;
        // A first case may start outside the app. It can only pass the
        // actual Home refusal route after its real granted launch.
        if(!APP.equals(device.getCurrentPackageName()))return new RefusalSurface(null,null,null,null);
        while(SystemClock.uptimeMillis()<end){
            RefusalSurface candidate=null;
            try{
                if(APP.equals(device.getCurrentPackageName())){
                    EpubNode home=epubRoot(EPUB_HOME);
                    if(home.object!=null&&device.findObjects(By.pkg(APP).res(EPUB_EDITOR)).isEmpty())
                        return new RefusalSurface(null,null,null,null);
                    EpubNode editor=epubRoot(EPUB_EDITOR);
                    EpubNode title=epubTagged(editor,"document_name",null);
                    if(title.object!=null){
                        candidate=epubKnownPrior(title.object.getText());
                        if(candidate!=null&&!epubRetainedState(editor,candidate.name))candidate=null;
                    }
                }
            }catch(StaleObjectException stale){candidate=null;/* read-only observation */}
            if(candidate!=null){
                // Positive provider identity and same pre-existing clean,
                // read-only native workspace before any invalid launch.
                epubPriorIdentity(candidate,true);
                try{
                    EpubNode fresh=epubRoot(EPUB_EDITOR);
                    if(epubRetainedState(fresh,candidate.name))
                        return new RefusalSurface(candidate.id,candidate.name,candidate.digest,outputs());
                }catch(StaleObjectException stale){/* read-only; verify another witness before any launch */}
            }
            SystemClock.sleep(150);
        }
        QaTrace.require(false,QaTrace.Reason.CONTENT_REJECTED);return null;
    }
    private static final String[] REFUSAL_TEXT={"Could not open file: EPUB3 only","Could not open file: DRM/scripts/unsupported"};
    private static final class RefusalObservation {
        final EpubNode banner;final QaTrace.Reason reason;
        RefusalObservation(EpubNode b,QaTrace.Reason r){banner=b;reason=r;}
        static RefusalObservation reject(QaTrace.Reason r){return new RefusalObservation(EpubNode.missing(),r);}
    }
    private EpubNode epubVisibleNodes(List<UiObject2> nodes,android.graphics.Rect bounds){
        List<UiObject2> visible=new ArrayList<>();
        for(UiObject2 n:nodes)if(APP.equals(n.getApplicationPackage())&&epubInside(n.getVisibleBounds(),bounds))visible.add(n);
        return epubNode(visible,false,bounds);
    }
    private RefusalObservation epubRefusalBanner(RefusalSurface surface,String exact){
        if(!APP.equals(device.getCurrentPackageName()))return RefusalObservation.reject(QaTrace.Reason.EPUB_REFUSAL_FOREGROUND);
        EpubNode root=epubRoot(surface.retained()?EPUB_EDITOR:EPUB_HOME);
        if(root.object==null)return RefusalObservation.reject(surface.retained()?QaTrace.Reason.EPUB_REFUSAL_RETAINED_ROOT:QaTrace.Reason.EPUB_REFUSAL_HOME_ROOT);
        if(!device.findObjects(By.pkg(APP).res(surface.retained()?EPUB_HOME:EPUB_EDITOR)).isEmpty())return RefusalObservation.reject(QaTrace.Reason.EPUB_REFUSAL_WRONG_SURFACE);
        EpubNode scope=root;
        if(surface.retained()){
            if(epubTagged(root,"document_name",surface.name).object==null)return RefusalObservation.reject(QaTrace.Reason.EPUB_REFUSAL_RETAINED_TITLE);
            EpubNode state=epubTagged(root,"editor_save_state","Original unchanged");
            if(state.object==null||!root.object.findObjects(By.pkg(APP).res("editor_progress")).isEmpty())return RefusalObservation.reject(QaTrace.Reason.EPUB_REFUSAL_RETAINED_BUSY_OR_STATE);
            EpubNode save=epubTagged(root,"editor_save_copy","Save copy");
            if(save.object==null||save.object.isEnabled())return RefusalObservation.reject(QaTrace.Reason.EPUB_REFUSAL_RETAINED_SAVE);
            scope=epubTagged(root,"editor_message",null);
            if(scope.object==null)return RefusalObservation.reject(QaTrace.Reason.EPUB_REFUSAL_RETAINED_MESSAGE);
        }else{
            // Home publishes the error in its actual home_content list.
            // The source Home route exposes an enabled tagged Open file
            // (busy disables it), or enabled Files route All filter.
            scope=epubTagged(root,"home_content",null);
            if(scope.object==null)return RefusalObservation.reject(QaTrace.Reason.EPUB_REFUSAL_HOME_CONTENT);
            EpubNode control=epubTagged(scope,"open_document","Open file");
            EpubNode files=epubTagged(scope,"filter_all","All");
            if((control.object==null||!control.object.isEnabled())&&(files.object==null||!files.object.isEnabled()))
                return RefusalObservation.reject(QaTrace.Reason.EPUB_REFUSAL_HOME_NOT_READY);
        }
        EpubNode banner;
        if(surface.retained()&&exact.equals(scope.object.getText()))banner=scope;
        else banner=epubVisibleNodes(scope.object.findObjects(By.pkg(APP).text(exact)),scope.bounds);
        // The earlier EPUB2 banner must be absent from the *visible* current
        // app surface. A stale inaccessible old node does not prove a refusal.
        if(REFUSAL_TEXT[1].equals(exact)){
            EpubNode old=epubVisibleNodes(device.findObjects(By.pkg(APP).text(REFUSAL_TEXT[0])),epubScreen());
            if(old.object!=null||old.ambiguous)return RefusalObservation.reject(QaTrace.Reason.EPUB_REFUSAL_EARLIER_BANNER);
        }
        if(banner.ambiguous)return RefusalObservation.reject(QaTrace.Reason.EPUB_REFUSAL_BANNER_AMBIGUOUS);
        if(banner.object==null){
            String own=surface.retained()?scope.object.getText():null;
            EpubNode other=epubVisibleNodes(scope.object.findObjects(By.pkg(APP).textStartsWith("Could not open file:")),scope.bounds);
            if(other.ambiguous)return RefusalObservation.reject(QaTrace.Reason.EPUB_REFUSAL_BANNER_AMBIGUOUS);
            String observed=own!=null&&own.startsWith("Could not open file:")?own:other.object!=null?other.object.getText():null;
            if(observed!=null)return RefusalObservation.reject(epubOtherRefusal(observed,exact));
            return RefusalObservation.reject(QaTrace.Reason.EPUB_REFUSAL_BANNER_MISSING);
        }
        if(!APP.equals(device.getCurrentPackageName()))return RefusalObservation.reject(QaTrace.Reason.EPUB_REFUSAL_FOREGROUND);
        return new RefusalObservation(banner,QaTrace.Reason.NONE);
    }
    // Fixed source-owned diagnostic buckets only. No document text,
    // exception payload, filename, URI, or other banner is ever emitted.
    // These are failure classifications, NOT alternative successful refusals.
    private static QaTrace.Reason epubOtherRefusal(String observed,String exact){
        if(observed.equals(exact)||observed.contains(exact))return QaTrace.Reason.EPUB_REFUSAL_EXPECTED_PROJECTION;
        if(observed.equals("Could not open file: ")||observed.equals("Could not open file:"))return QaTrace.Reason.EPUB_REFUSAL_EMPTY_ERROR;
        if(observed.equals("Could not open file: EPUB3 only"))return QaTrace.Reason.EPUB_REFUSAL_EARLIER_BANNER;
        if(observed.equals("Could not open file: DRM/scripts/unsupported"))return QaTrace.Reason.EPUB_REFUSAL_OTHER_BANNER;
        // Distinguish exact source-owned recovery errors. A generic recovery
        // failure is never the expected EPUB2/DRM refusal. Do not report the
        // observed string: only the fixed error identity can leave the device.
        if(observed.equals("Could not open file: Another tab operation is pending"))
            return QaTrace.Reason.EPUB_REFUSAL_RECOVERY_TAB_PENDING;
        if(observed.equals("Could not open file: Tab checkpoint failed; current editor kept open"))
            return QaTrace.Reason.EPUB_REFUSAL_RECOVERY_TAB_CHECKPOINT;
        if(observed.equals("Could not open file: Private tabs unavailable; cannot safely open editable Office documents."))
            return QaTrace.Reason.EPUB_REFUSAL_RECOVERY_TABS_UNAVAILABLE;
        if(observed.equals("Could not open file: 20 private documents maximum. Discard confirmed old recovery or keep it and cancel."))
            return QaTrace.Reason.EPUB_REFUSAL_RECOVERY_TAB_LIMIT;
        if(observed.equals("Could not open file: Recovery session limit (20) reached; close/clean old private sessions after verified export"))
            return QaTrace.Reason.EPUB_REFUSAL_RECOVERY_SESSION_LIMIT;
        if(observed.equals("Could not open file: Recovery index already in use"))
            return QaTrace.Reason.EPUB_REFUSAL_RECOVERY_INDEX_IN_USE;
        if(observed.equals("Could not open file: Recovery session already open"))
            return QaTrace.Reason.EPUB_REFUSAL_RECOVERY_SESSION_OPEN;
        if(observed.equals("Could not open file: Cannot read selected document; grant may have expired")||
                observed.equals("Could not open file: Document read stalled")||
                observed.equals("Could not open file: Read failed")||
                observed.equals("Could not open file: Provider and supplied file types disagree")||
                observed.equals("Could not open file: File name and MIME type disagree")||
                observed.equals("Could not open file: File exceeds 4 MiB limit")||
                observed.equals("Could not open file: Document exceeds the supported size limit"))
            return QaTrace.Reason.EPUB_REFUSAL_SOURCE_ERROR;
        if(observed.equals("Could not open file: Unsafe ZIP")||
                observed.equals("Could not open file: Compressed cap")||
                observed.equals("Could not open file: Expanded entry cap")||
                observed.equals("Could not open file: mimetype first/stored")||
                observed.equals("Could not open file: ZIP expansion cap")||
                observed.equals("Could not open file: EPUB compressed limit 4 MiB"))
            return QaTrace.Reason.EPUB_REFUSAL_ZIP_ERROR;
        return QaTrace.Reason.EPUB_REFUSAL_OTHER_BANNER;
    }
    private void epubRefusal(RefusalSurface surface,String reason){
        final String exact="Could not open file: "+reason;
        long end=SystemClock.uptimeMillis()+WAIT;
        QaTrace.Reason last=QaTrace.Reason.EPUB_REFUSAL_BANNER_MISSING;
        while(SystemClock.uptimeMillis()<end){
            try{
                RefusalObservation first=epubRefusalBanner(surface,exact);last=first.reason;
                if(first.banner.object!=null){
                    // Two separated actual coherent observations of the exact
                    // current settled surface, not the incoming Intent alone.
                    SystemClock.sleep(200);
                    RefusalObservation fresh=epubRefusalBanner(surface,exact);last=fresh.reason;
                    if(fresh.banner.object!=null&&first.banner.bounds.equals(fresh.banner.bounds))return;
                    if(last==QaTrace.Reason.NONE)last=QaTrace.Reason.EPUB_REFUSAL_BANNER_CHANGED;
                }
            }catch(StaleObjectException stale){last=QaTrace.Reason.UI_NODE_STALE;}
            SystemClock.sleep(150);
        }
        QaTrace.require(false,last);
    }
    private void epubNoSave(RefusalSurface surface,String reason)throws Exception{
        final String exact="Could not open file: "+reason;
        long end=SystemClock.uptimeMillis()+WAIT;
        QaTrace.Reason last=QaTrace.Reason.EPUB_REFUSAL_BANNER_MISSING;
        while(SystemClock.uptimeMillis()<end){
            boolean ready=false;
            try{
                RefusalObservation observation=epubRefusalBanner(surface,exact);last=observation.reason;
                if(observation.banner.object!=null){
                    boolean enabled=false;
                    for(UiObject2 save:device.findObjects(By.pkg(APP).text("Save copy")))if(save.isEnabled()){enabled=true;break;}
                    ready=!enabled&&APP.equals(device.getCurrentPackageName());
                    if(!ready)last=QaTrace.Reason.EPUB_REFUSAL_ENABLED_SAVE;
                }
            }catch(StaleObjectException stale){last=QaTrace.Reason.UI_NODE_STALE;}
            if(ready){epubPriorIdentity(surface,false);return;}
            SystemClock.sleep(150);
        }
        QaTrace.require(false,last);
    }

    @Test public void actualEpub3RtlReadEditSaveCopyReopen()throws Exception{
        trace.stage(FORMAT_LAUNCH);launch("book.epub");byte[] source=bytes("format-source","book.epub");
        trace.stage(FORMAT_VISIBLE);epubDocumentName("book.epub");
        trace.stage(EPUB_VISIBLE_TITLE);epubRead("Fixture Book",true,true);
        trace.stage(EPUB_VISIBLE_OLD);epubRead(FormatIndependent.OLD_EPUB,true,true);
        trace.stage(EPUB_VISIBLE_RTL);epubRead(FormatIndependent.ARABIC,true,true);
        // Actual chapter picker and second chapter content, not a title-only opening.
        trace.stage(EPUB_CHAPTER_ONE_MENU);epubTap("OEBPS/one.xhtml",true,true);
        trace.stage(EPUB_CHAPTER_TWO_SELECT);epubTap("OEBPS/two.xhtml",false,false);
        trace.stage(EPUB_CHAPTER_TWO_VISIBLE);epubRead(FormatIndependent.KEEP_CHAPTER,true,true);
        trace.stage(EPUB_CHAPTER_TWO_MENU);epubTap("OEBPS/two.xhtml",true,true);
        trace.stage(EPUB_CHAPTER_ONE_SELECT);epubTap("OEBPS/one.xhtml",false,false);
        trace.stage(EPUB_CHAPTER_ONE_VISIBLE);epubRead(FormatIndependent.OLD_EPUB,true,true);
        trace.stage(FORMAT_EDIT);
        trace.stage(EPUB_EDIT_MODE);epubTap("Edit book",true,true);
        epubDocumentName("book.epub");epubRead("Fixture Book",true,true);epubRead("OEBPS/one.xhtml",true,true);
        epubRead("Replace text",true,true);epubRead("Exact existing text",true,true);
        trace.stage(EPUB_EDIT_OLD);epubField("Exact existing text",FormatIndependent.OLD_EPUB);
        trace.stage(EPUB_EDIT_REPLACEMENT);epubField("Replacement",FormatIndependent.NEW_EPUB);epubEditValuesVerified=true;
        trace.stage(EPUB_EDIT_APPLY);epubApply();
        trace.stage(EPUB_EDIT_VERIFIED);epubSaveAwait(()->epubSaveApp(false));
        trace.stage(FORMAT_SAVE);Export out=epubSave();
        trace.stage(FORMAT_SOURCE_UNCHANGED);assertArrayEquals("Original EPUB source changed",source,bytes("format-source","book.epub"));
        trace.stage(FORMAT_VERIFY);FormatIndependent.verifyEpub(source,out.bytes);
        trace.stage(FORMAT_REOPEN);reopen(out);
        trace.stage(EPUB_REOPEN_VISIBLE);epubDocumentName(out.name);epubReopenRead(out.name,"Fixture Book");epubReopenRead(out.name,FormatIndependent.NEW_EPUB);epubReopenRead(out.name,FormatIndependent.ARABIC);
        trace.stage(FORMAT_EVIDENCE);retain("epub-output.epub",out.bytes);trace.stage(COMPLETE);
    }

    @Test public void actualEpub2AndDrmRefused()throws Exception{
        trace.stage(EPUB_REFUSAL_PREPARE_SURFACE);RefusalSurface prior=captureEpubRefusalSurface();
        trace.stage(FORMAT_LAUNCH);launch("epub2.epub");byte[] a=bytes("format-source","epub2.epub"),b=bytes("format-source","drm.epub");
        Set<String> before=outputs();if(prior.retained())assertEquals(prior.outputsBefore,before);
        trace.stage(FORMAT_REFUSAL_ONE);
        trace.stage(EPUB_REFUSAL_ONE_VISIBLE);epubRefusal(prior,"EPUB3 only");
        trace.stage(EPUB_REFUSAL_ONE_NOSAVE);epubNoSave(prior,"EPUB3 only");
        // Preserve an independent first-case integrity gate even when the
        // distinct second invalid package never displays its expected result.
        assertArrayEquals(a,bytes("format-source","epub2.epub"));
        assertArrayEquals(b,bytes("format-source","drm.epub"));assertEquals(before,outputs());
        trace.stage(FORMAT_REFUSAL_TWO);launch("drm.epub");
        trace.stage(EPUB_REFUSAL_TWO_VISIBLE);epubRefusal(prior,"DRM/scripts/unsupported");
        trace.stage(EPUB_REFUSAL_TWO_NOSAVE);epubNoSave(prior,"DRM/scripts/unsupported");
        trace.stage(FORMAT_SOURCE_UNCHANGED);assertArrayEquals(a,bytes("format-source","epub2.epub"));assertArrayEquals(b,bytes("format-source","drm.epub"));assertEquals(before,outputs());trace.stage(COMPLETE);
    }

    // PDF-only read-side locator: the exact OfficeWorkspace root contains
    // the tagged header and the actual PDF LazyColumn, not the outer tabs.
    private static boolean pdfInside(android.graphics.Rect b,android.graphics.Rect within){
        return b!=null&&within!=null&&b.width()>0&&b.height()>0
                &&b.left>=within.left&&b.top>=within.top&&b.right<=within.right&&b.bottom<=within.bottom;
    }
    private UiObject2 pdfEditor(){
        if(!APP.equals(device.getCurrentPackageName()))return null;
        List<UiObject2> roots=device.findObjects(By.pkg(APP).res("office_editor"));
        if(roots.size()!=1)return null;
        UiObject2 root=roots.get(0);android.graphics.Rect b=root.getVisibleBounds();
        return APP.equals(root.getApplicationPackage())&&pdfInside(b,new android.graphics.Rect(0,0,device.getDisplayWidth(),device.getDisplayHeight()))?root:null;
    }
    private UiObject2 pdfObserve(BySelector selector,boolean duplicateLabelsAllowed){
        // Call only from bounded observation loops. Never retry an action.
        try{
            UiObject2 editor=pdfEditor();if(editor==null)return null;
            android.graphics.Rect bounds=editor.getVisibleBounds();
            List<UiObject2> visible=new ArrayList<>();
            for(UiObject2 node:editor.findObjects(selector))
                if(APP.equals(node.getApplicationPackage())&&pdfInside(node.getVisibleBounds(),bounds))visible.add(node);
            if(!APP.equals(device.getCurrentPackageName())||visible.isEmpty()
                    ||(!duplicateLabelsAllowed&&visible.size()!=1))return null;
            return visible.get(0);
        }catch(StaleObjectException stale){return null;}
    }
    private UiObject2 pdfWaitVisible(BySelector selector,long timeout){
        long end=SystemClock.uptimeMillis()+timeout;
        do{UiObject2 node=pdfObserve(selector,false);if(node!=null)return node;SystemClock.sleep(150);}while(SystemClock.uptimeMillis()<end);
        throw new AssertionError("Required visible PDF element absent");
    }
    private UiObject2 pdfScrollPanel(long end){
        do{
            try{
                UiObject2 editor=pdfEditor();if(editor!=null){
                    android.graphics.Rect bounds=editor.getVisibleBounds();List<UiObject2> panels=new ArrayList<>();
                    for(UiObject2 node:editor.findObjects(By.pkg(APP).scrollable(true))){
                        android.graphics.Rect b=node.getVisibleBounds();
                        if(APP.equals(node.getApplicationPackage())&&pdfInside(b,bounds)
                                &&b.height()>=100&&b.width()>device.getDisplayWidth()/2)panels.add(node);
                    }
                    if(panels.size()==1&&APP.equals(device.getCurrentPackageName()))return panels.get(0);
                }
            }catch(StaleObjectException stale){/* read only */}
            SystemClock.sleep(150);
        }while(SystemClock.uptimeMillis()<end);
        throw new AssertionError("Unique actual PDF scroll panel absent");
    }
    private UiObject2 pdfFindDirectional(BySelector selector,Direction direction,boolean duplicateLabelsAllowed){
        return pdfFindDirectionalUntil(selector,direction,duplicateLabelsAllowed,SystemClock.uptimeMillis()+WAIT,1000);
    }
    private UiObject2 pdfFindDirectionalUntil(BySelector selector,Direction direction,boolean duplicateLabelsAllowed,long end,long initialPause){
        // In the source PDF LazyColumn, page controls precede the page image,
        // which precedes the explicit native-gate status. Only a known
        // direction in this one actual panel is used, not other app surfaces.
        for(int i=0;i<=8&&SystemClock.uptimeMillis()<end;i++){
            UiObject2 node=null;
            long observeEnd=Math.min(end,SystemClock.uptimeMillis()+(i==0?initialPause:1000));
            do{node=pdfObserve(selector,duplicateLabelsAllowed);if(node!=null)return node;SystemClock.sleep(150);}while(SystemClock.uptimeMillis()<observeEnd);
            if(i==8||SystemClock.uptimeMillis()>=end)break;
            UiObject2 panel=pdfScrollPanel(end);
            assertTrue(APP.equals(device.getCurrentPackageName())&&SystemClock.uptimeMillis()<end);
            boolean more=panel.scroll(direction,.75f);SystemClock.sleep(150);
            long afterEnd=Math.min(end,SystemClock.uptimeMillis()+1000);
            do{node=pdfObserve(selector,duplicateLabelsAllowed);if(node!=null)return node;SystemClock.sleep(150);}while(SystemClock.uptimeMillis()<afterEnd);
            if(!more)break;
        }
        // Async render/semantics may settle after the last scroll. Observation
        // only until the original deadline, not another speculative gesture.
        while(SystemClock.uptimeMillis()<end){
            UiObject2 node=pdfObserve(selector,duplicateLabelsAllowed);if(node!=null)return node;SystemClock.sleep(150);
        }
        throw new AssertionError("Expected visible PDF panel element");
    }
    private UiObject2 pdfAwaitPagePreview(String description){
        long end=SystemClock.uptimeMillis()+WAIT;
        // PdfRenderer work is asynchronous. Attempt bounded observation first,
        // before navigating the actual panel. This verifies visible semantics,
        // not freshness of the bitmap; independent raster checks remain mandatory.
        return pdfFindDirectionalUntil(By.pkg(APP).desc(description),Direction.DOWN,false,end,5000);
    }
    private void pdfExplicitRefusal(){
        // Exact native refusal is emitted both in the workspace status and
        // inside the PDF panel. Both contain the same source-owned message.
        // A visible duplicate may establish text, never an action target.
        pdfFindDirectional(By.pkg(APP).text(PDF_UNSUPPORTED),Direction.DOWN,true);
    }
    private boolean exactPdfLabel(UiObject2 node,String label){
        if(label.equals(node.getText()))return true;
        List<UiObject2> child=node.findObjects(By.pkg(APP).text(label));
        return child.size()==1&&pdfInside(child.get(0).getVisibleBounds(),node.getVisibleBounds());
    }
    private void pdfRefusedSaveDisabled(){
        // PDF OfficeWorkspace always offers the exact tagged save button.
        // Do not mistake pending busy/hidden/missing Save for settled refusal.
        long end=SystemClock.uptimeMillis()+WAIT;
        do{
            try{
                UiObject2 save=pdfObserve(By.pkg(APP).res("editor_save_copy"),false);
                UiObject2 state=pdfObserve(By.pkg(APP).res("editor_save_state"),false);
                if(save!=null&&state!=null&&exactPdfLabel(save,"Save copy")&&exactPdfLabel(state,"Original unchanged")
                        &&APP.equals(device.getCurrentPackageName())){
                    assertFalse("Refused PDF exposed enabled Save copy",save.isEnabled());
                    return;
                }
            }catch(StaleObjectException stale){/* read only */}
            SystemClock.sleep(150);
        }while(SystemClock.uptimeMillis()<end);
        throw new AssertionError("Refused PDF save/state not verified");
    }

    // PDF edit-only exact observations: no global field index, no textContains
    // action, no largest-scrollable guess, and no retry of uncertain input.
    private static final String PDF_FIELD="android.widget.EditText";
    private static final java.util.regex.Pattern PDF_PAGE_OBJECT=java.util.regex.Pattern.compile("Page 1 · text object (?:[1-9][0-9]?|[1-7][0-9]{2}|800)");
    private static final class PdfEditWitness{
        final UiObject2 node;final android.graphics.Rect bounds;final String identity;final boolean blocked;
        PdfEditWitness(UiObject2 n,android.graphics.Rect b,String id,boolean x){node=n;bounds=b;identity=id;blocked=x;}
    }
    private static PdfEditWitness pdfEditMissing(){return new PdfEditWitness(null,null,"",false);}
    private static PdfEditWitness pdfEditBlocked(){return new PdfEditWitness(null,null,"",true);}
    private static PdfEditWitness pdfEditFound(UiObject2 node,String identity){
        return new PdfEditWitness(node,new android.graphics.Rect(node.getVisibleBounds()),identity,false);
    }
    private boolean pdfEditSame(PdfEditWitness a,PdfEditWitness b){
        return a.node!=null&&b.node!=null&&a.bounds.equals(b.bounds)&&a.identity.equals(b.identity)&&APP.equals(device.getCurrentPackageName());
    }
    private PdfEditWitness pdfEditPane(){
        UiObject2 editor=pdfEditor();if(editor==null)return pdfEditMissing();
        android.graphics.Rect bounds=editor.getVisibleBounds();List<UiObject2> panes=new ArrayList<>();
        for(UiObject2 n:editor.findObjects(By.pkg(APP).scrollable(true))){
            android.graphics.Rect b=n.getVisibleBounds();
            if(!APP.equals(n.getApplicationPackage())||!pdfInside(b,bounds)||b.width()<=bounds.width()/2||b.height()<100)continue;
            boolean reachesEditor=false,nested=false;UiObject2 parent=n.getParent();
            for(int depth=0;parent!=null&&depth<32;depth++,parent=parent.getParent()){
                if(editor.equals(parent)){reachesEditor=true;break;}
                if(parent.isScrollable())nested=true;
            }
            if(reachesEditor&&!nested)panes.add(n);
        }
        if(panes.size()>1)return pdfEditBlocked();
        if(panes.isEmpty())return pdfEditMissing();
        UiObject2 pane=panes.get(0);
        return pane.isEnabled()&&pane.isScrollable()?pdfEditFound(pane,"PDF_PANEL"):pdfEditBlocked();
    }
    private PdfEditWitness pdfEditExact(PdfEditWitness pane,BySelector selector){
        if(pane.node==null)return pane;
        List<UiObject2> found=pane.node.findObjects(selector);List<UiObject2> visible=new ArrayList<>();
        for(UiObject2 n:found)
            if(APP.equals(n.getApplicationPackage())&&pdfInside(n.getVisibleBounds(),pane.bounds))visible.add(n);
        if(visible.size()>1)return pdfEditBlocked();
        if(visible.isEmpty())return pdfEditMissing();
        return pdfEditFound(visible.get(0),"EXACT");
    }
    private PdfEditWitness pdfEditLabel(String label,boolean action,boolean card){
        PdfEditWitness pane=pdfEditPane();
        PdfEditWitness text=pdfEditExact(pane,By.pkg(APP).text(label));
        if(text.node==null)return text;
        if(!label.equals(text.node.getText()))return pdfEditBlocked();
        if(!action)return text;
        if(card&&!pane.node.findObjects(By.pkg(APP).clazz(PDF_FIELD)).isEmpty())return pdfEditBlocked();
        // Exact run text or button label may be exposed as a separate child.
        // Select only the nearest enabled clickable ancestor in this actual
        // panel, not the scroll container or another card.
        UiObject2 n=text.node;
        for(int depth=0;n!=null&&depth<=3;depth++,n=n.getParent()){
            android.graphics.Rect b=n.getVisibleBounds();
            if(n.equals(pane.node)||!APP.equals(n.getApplicationPackage())
                    ||!pdfInside(b,pane.bounds)||!pdfInside(text.bounds,b))return pdfEditBlocked();
            if(!n.isClickable())continue;
            if(!n.isEnabled())return pdfEditBlocked();
            if(!card)return pdfEditFound(n,label);
            // The selected native run must positively identify a page-1
            // object on that same card, not just some matching page text.
            List<UiObject2> labels=n.findObjects(By.pkg(APP).text(PDF_PAGE_OBJECT));
            String own=n.getText();boolean ownLabel=own!=null&&PDF_PAGE_OBJECT.matcher(own).matches();
            if(ownLabel){
                if(!labels.isEmpty()&&(labels.size()!=1||!labels.get(0).equals(n)))return pdfEditBlocked();
                return pdfEditFound(n,own);
            }
            if(labels.size()!=1)return pdfEditBlocked();
            UiObject2 pageLabel=labels.get(0);String name=pageLabel.getText();
            if(name==null||!PDF_PAGE_OBJECT.matcher(name).matches()||
                    !APP.equals(pageLabel.getApplicationPackage())||!pdfInside(pageLabel.getVisibleBounds(),b))return pdfEditBlocked();
            return pdfEditFound(n,name);
        }
        return pdfEditBlocked();
    }
    private PdfEditWitness pdfEditField(String value){
        PdfEditWitness pane=pdfEditPane();
        PdfEditWitness lab=pdfEditExact(pane,By.pkg(APP).text("Replacement text"));
        if(lab.node==null)return lab;
        // PdfPanel exposes exactly one replacement field for a selected run.
        // Require unique actual field, exact current value, and positive
        // label-to-field ancestry in the same visible panel.
        List<UiObject2> fields=pane.node.findObjects(By.pkg(APP).clazz(PDF_FIELD));
        if(fields.size()>1)return pdfEditBlocked();
        if(fields.isEmpty())return pdfEditMissing();
        UiObject2 field=fields.get(0);
        android.graphics.Rect fb=field.getVisibleBounds();
        if(!APP.equals(field.getApplicationPackage())||!field.isEnabled())return pdfEditBlocked();
        if(!pdfInside(fb,pane.bounds))return pdfEditMissing();
        if(!value.equals(field.getText()))return pdfEditBlocked();
        UiObject2 n=lab.node;
        for(int depth=0;n!=null&&depth<=3;depth++,n=n.getParent()){
            android.graphics.Rect b=n.getVisibleBounds();
            if(!APP.equals(n.getApplicationPackage())
                    ||!pdfInside(b,pane.bounds)||!pdfInside(lab.bounds,b))return pdfEditBlocked();
            if(n.equals(pane.node))break;
            if(n.equals(field))return pdfEditFound(field,value);
            List<UiObject2> children=n.findObjects(By.pkg(APP).clazz(PDF_FIELD));
            if(children.size()>1)return pdfEditBlocked();
            if(children.size()==1&&children.get(0).equals(field)&&pdfInside(fb,b))return pdfEditFound(field,value);
        }
        // The source's floating OutlinedTextField label can also be projected
        // as a sibling in the accessibility tree. Admit only its actual visible
        // overlap with the unique exact editable field, not a global label.
        return android.graphics.Rect.intersects(lab.bounds,fb)?pdfEditFound(field,value):pdfEditBlocked();
    }
    private PdfEditWitness pdfEditQueued(String objectLabel){
        PdfEditWitness pane=pdfEditPane();
        PdfEditWitness text=pdfEditExact(pane,By.pkg(APP).text(FormatIndependent.OLD_PDF+" → "+FormatIndependent.NEW_PDF));
        if(text.node==null)return text;
        if(!objectLabel.matches(PDF_PAGE_OBJECT.pattern()))return pdfEditBlocked();
        // The exact pair is emitted only in the pending row for this selected
        // run. That nonclickable card may expose flattened sibling semantics.
        // Selection already positively established a page-one object.
        return pdfEditFound(text.node,objectLabel);
    }

    private PdfEditWitness awaitPdfEdit(java.util.function.Supplier<PdfEditWitness> lookup,Direction direction){
        long end=SystemClock.uptimeMillis()+WAIT;int moves=0;boolean more=true;
        do{
            PdfEditWitness scroll=null;
            long observeEnd=Math.min(end,SystemClock.uptimeMillis()+1000);
            do{
                scroll=null; // only the last coherent missing observation can authorize scroll
                try{
                    PdfEditWitness a=lookup.get();
                    if(a.node!=null){
                        PdfEditWitness b=lookup.get();if(pdfEditSame(a,b))return b;
                    }else if(!a.blocked&&direction!=null&&more&&moves<8){
                        PdfEditWitness p=pdfEditPane(),b=pdfEditPane();
                        if(pdfEditSame(p,b))scroll=b;
                    }else scroll=null;
                }catch(StaleObjectException stale){scroll=null;/* read-only witness refused */}
                SystemClock.sleep(150);
            }while(SystemClock.uptimeMillis()<observeEnd);
            if(scroll!=null&&SystemClock.uptimeMillis()<end){
                // One fresh panel gesture, never replay on exception.
                assertTrue(APP.equals(device.getCurrentPackageName())&&scroll.node.isScrollable()&&scroll.bounds.equals(scroll.node.getVisibleBounds()));
                more=scroll.node.scroll(direction,.75f);moves++;
            }
        }while(SystemClock.uptimeMillis()<end);
        throw new AssertionError("Exact PDF edit observation unavailable");
    }
    private void pdfEditClick(PdfEditWitness witness){
        assertTrue(APP.equals(device.getCurrentPackageName())&&APP.equals(witness.node.getApplicationPackage())
                &&witness.node.isClickable()&&witness.node.isEnabled()&&witness.bounds.equals(witness.node.getVisibleBounds()));
        witness.node.click(); // exactly once; stale/uncertain action fails
    }

    // PDF Save Copy only. Keep the successful native edit/raster/reopen
    // gates separate from picker readiness, and never replay attempted input.
    private static final Set<String> PDF_PICKER_PACKAGES=Set.of("com.android.documentsui","com.google.android.documentsui");
    private static final java.util.regex.Pattern PDF_ROOT_LIST=java.util.regex.Pattern.compile("(?:com\\.android\\.documentsui|com\\.google\\.android\\.documentsui):id/roots_list");
    private static final String PDF_VERIFIED_MESSAGE="All edits passed native verification. Save a separate copy to keep them.";
    private static final String PDF_SAVED_MESSAGE="Saved copy verified byte-for-byte. The original source was not modified.";
    private enum PdfSaveKind { APP_SAVE, DRAWER, ROOT, FILENAME, CONFIRM, STATUS }
    private static final class PdfSaveWitness {
        final UiObject2 node;final android.graphics.Rect bounds,scope,label,companion;final PdfSaveKind kind;
        final String pkg;final QaTrace.Reason reason;
        PdfSaveWitness(UiObject2 n,android.graphics.Rect b,android.graphics.Rect sc,android.graphics.Rect l,android.graphics.Rect c,PdfSaveKind k,String p,QaTrace.Reason r){node=n;bounds=b;scope=sc;label=l;companion=c;kind=k;pkg=p;reason=r;}
        static PdfSaveWitness fail(QaTrace.Reason reason){return new PdfSaveWitness(null,null,null,null,null,null,null,reason);}
        boolean same(PdfSaveWitness other){return node!=null&&other.node!=null&&kind==other.kind&&pkg.equals(other.pkg)&&bounds.equals(other.bounds)&&scope.equals(other.scope)&&label.equals(other.label)&&Objects.equals(companion,other.companion);}
    }
    private android.graphics.Rect pdfSaveScreen(){return new android.graphics.Rect(0,0,device.getDisplayWidth(),device.getDisplayHeight());}
    private PdfSaveWitness pdfSaveFound(UiObject2 n,android.graphics.Rect scope,android.graphics.Rect label,PdfSaveKind kind,String pkg){
        android.graphics.Rect b=n.getVisibleBounds();
        if(!pkg.equals(n.getApplicationPackage())||!pkg.equals(device.getCurrentPackageName()))return PdfSaveWitness.fail(QaTrace.Reason.PDF_SAVE_FOREGROUND);
        if(!pdfInside(b,scope)||!pdfInside(label,b))return PdfSaveWitness.fail(QaTrace.Reason.PDF_SAVE_CONTROL_GEOMETRY);
        return new PdfSaveWitness(n,new android.graphics.Rect(b),new android.graphics.Rect(scope),new android.graphics.Rect(label),null,kind,pkg,QaTrace.Reason.NONE);
    }
    private UiObject2 pdfSaveTag(UiObject2 editor,String tag,String exact){
        List<UiObject2> all=device.findObjects(By.pkg(APP).res(tag));
        List<UiObject2> own=editor.findObjects(By.pkg(APP).res(tag));
        if(all.size()!=1||own.size()!=1||!all.get(0).equals(own.get(0)))return null;
        UiObject2 n=own.get(0);
        return APP.equals(n.getApplicationPackage())&&pdfInside(n.getVisibleBounds(),editor.getVisibleBounds())&&exactPdfLabel(n,exact)?n:null;
    }
    private PdfSaveWitness pdfSaveApp(boolean saved){
        if(!APP.equals(device.getCurrentPackageName()))return PdfSaveWitness.fail(QaTrace.Reason.PDF_SAVE_FOREGROUND);
        UiObject2 editor=pdfEditor();if(editor==null)return PdfSaveWitness.fail(QaTrace.Reason.PDF_SAVE_EDITOR_ROOT);
        if(pdfSaveTag(editor,"document_name","edit-supported.pdf")==null)return PdfSaveWitness.fail(QaTrace.Reason.PDF_SAVE_EDITOR_IDENTITY);
        if(!editor.findObjects(By.pkg(APP).res("editor_progress")).isEmpty())return PdfSaveWitness.fail(QaTrace.Reason.PDF_SAVE_EDITOR_BUSY);
        if(pdfSaveTag(editor,"editor_save_state",saved?"Verified copy saved":"Unsaved changes")==null)return PdfSaveWitness.fail(QaTrace.Reason.PDF_SAVE_EDITOR_STATE);
        UiObject2 message=pdfSaveTag(editor,"editor_message",saved?PDF_SAVED_MESSAGE:PDF_VERIFIED_MESSAGE);
        if(message==null)return PdfSaveWitness.fail(QaTrace.Reason.PDF_SAVE_EDITOR_MESSAGE);
        if(saved)return pdfSaveFound(message,editor.getVisibleBounds(),message.getVisibleBounds(),PdfSaveKind.STATUS,APP);
        UiObject2 save=pdfSaveTag(editor,"editor_save_copy","Save copy");
        if(save==null)return PdfSaveWitness.fail(QaTrace.Reason.PDF_SAVE_CONTROL_IDENTITY);
        if(!save.isEnabled()||!save.isClickable())return PdfSaveWitness.fail(QaTrace.Reason.PDF_SAVE_CONTROL_DISABLED);
        return pdfSaveFound(save,editor.getVisibleBounds(),save.getVisibleBounds(),PdfSaveKind.APP_SAVE,APP);
    }
    private PdfSaveWitness pdfSaveRead(java.util.function.Supplier<PdfSaveWitness> lookup){
        try{return lookup.get();}catch(StaleObjectException stale){return PdfSaveWitness.fail(QaTrace.Reason.PDF_SAVE_PREINPUT_STALE);}
    }
    private PdfSaveWitness pdfSaveAwait(java.util.function.Supplier<PdfSaveWitness> lookup,long end){
        QaTrace.Reason last=QaTrace.Reason.PDF_SAVE_PREINPUT_STALE;
        do{
            PdfSaveWitness a=pdfSaveRead(lookup);last=a.reason;
            if(a.node!=null){
                PdfSaveWitness b=pdfSaveRead(lookup);
                if(a.same(b)&&b.pkg.equals(device.getCurrentPackageName())&&SystemClock.uptimeMillis()<end)return b;
                last=b.reason==QaTrace.Reason.NONE?QaTrace.Reason.PDF_SAVE_FRESH_CHANGED:b.reason;
            }
            SystemClock.sleep(150);
        }while(SystemClock.uptimeMillis()<end);
        QaTrace.require(false,last);return null;
    }
    private PdfSaveWitness pdfSaveAwait(java.util.function.Supplier<PdfSaveWitness> lookup){return pdfSaveAwait(lookup,SystemClock.uptimeMillis()+WAIT);}
    private void pdfSaveAction(java.util.function.Supplier<PdfSaveWitness> lookup,PdfSaveKind kind,String input,QaTrace.Reason attemptedStale){
        long end=SystemClock.uptimeMillis()+WAIT;
        QaTrace.Reason last=QaTrace.Reason.PDF_SAVE_PREINPUT_STALE;
        do{
            PdfSaveWitness observed=pdfSaveAwait(lookup,end),fresh=pdfSaveRead(lookup);
            if(!observed.same(fresh)){last=fresh.reason==QaTrace.Reason.NONE?QaTrace.Reason.PDF_SAVE_FRESH_CHANGED:fresh.reason;SystemClock.sleep(150);continue;}
            // A stale or changed PRE-input witness authorizes observation only.
            // Once click/setText is invoked, never repeat it or try another node.
            boolean ready;
            try{ready=fresh.kind==kind&&fresh.pkg.equals(device.getCurrentPackageName())&&fresh.pkg.equals(fresh.node.getApplicationPackage())&&fresh.node.isEnabled()&&fresh.bounds.equals(fresh.node.getVisibleBounds())&&
                    (input!=null?"android.widget.EditText".equals(fresh.node.getClassName()):fresh.node.isClickable());}
            catch(StaleObjectException stale){last=QaTrace.Reason.PDF_SAVE_PREINPUT_STALE;SystemClock.sleep(150);continue;}
            if(!ready){last=QaTrace.Reason.PDF_SAVE_FRESH_CHANGED;SystemClock.sleep(150);continue;}
            if(SystemClock.uptimeMillis()>=end)break;
            try{if(input==null)fresh.node.click();else fresh.node.setText(input);}
            catch(StaleObjectException stale){QaTrace.require(false,attemptedStale);}
            return;
        }while(SystemClock.uptimeMillis()<end);
        QaTrace.require(false,last);
    }
    private String pdfSavePickerForeground(){
        long end=SystemClock.uptimeMillis()+WAIT;QaTrace.Reason last=QaTrace.Reason.PDF_SAVE_PICKER_FOREIGN;
        do{
            String pkg=device.getCurrentPackageName();
            if(pkg!=null&&PDF_PICKER_PACKAGES.contains(pkg))return pkg;
            last=APP.equals(pkg)?QaTrace.Reason.PDF_SAVE_PICKER_APP:QaTrace.Reason.PDF_SAVE_PICKER_FOREIGN;
            SystemClock.sleep(150);
        }while(SystemClock.uptimeMillis()<end);
        QaTrace.require(false,last);return null;
    }
    // The same source-backed root identity policy passed actual Notebook QA:
    // Android 15 item_root.xml uses android:id/title inside roots_list. Resolve
    // only that exact label to a nearest enabled clickable row, never a title
    // from a toolbar, document row or unrelated root. No extra drawer tap.
    private static final class PdfPickerControl {
        final QaNotebookHomePolicy.State state;final UiObject2 action;final android.graphics.Rect label;
        PdfPickerControl(QaNotebookHomePolicy.State s,UiObject2 a,android.graphics.Rect l){state=s;action=a;label=l;}
        static PdfPickerControl no(QaNotebookHomePolicy.State s){return new PdfPickerControl(s,null,null);}
    }
    private QaNotebookHomePolicy.State pdfPickerState(List<UiObject2> matches,android.graphics.Rect scope){
        if(matches.isEmpty())return QaNotebookHomePolicy.State.ABSENT;
        if(matches.size()!=1)return QaNotebookHomePolicy.State.AMBIGUOUS;
        UiObject2 n=matches.get(0);
        if(!pdfInside(n.getVisibleBounds(),scope))return QaNotebookHomePolicy.State.BAD_GEOMETRY;
        return n.isEnabled()?QaNotebookHomePolicy.State.READY:QaNotebookHomePolicy.State.DISABLED;
    }
    private PdfPickerControl pdfPickerAction(String pkg,List<UiObject2> matches,android.graphics.Rect scope,boolean root){
        QaNotebookHomePolicy.State state=pdfPickerState(matches,scope);
        if(state!=QaNotebookHomePolicy.State.READY&&state!=QaNotebookHomePolicy.State.DISABLED)return PdfPickerControl.no(state);
        UiObject2 label=matches.get(0);android.graphics.Rect lb=label.getVisibleBounds();UiObject2 n=label;
        for(int depth=0;n!=null&&depth<=3;depth++,n=n.getParent()){
            android.graphics.Rect b=n.getVisibleBounds();
            if(!pkg.equals(n.getApplicationPackage())||!pdfInside(b,scope)||!pdfInside(lb,b)||b.equals(scope))return PdfPickerControl.no(QaNotebookHomePolicy.State.BAD_CHILD);
            if(!n.isClickable())continue;
            if(!n.isEnabled())return PdfPickerControl.no(QaNotebookHomePolicy.State.DISABLED);
            if(depth>0){
                List<UiObject2> owned;
                if(root)owned=n.findObjects(By.pkg(pkg).res("android:id/title"));
                else {owned=new ArrayList<>(n.findObjects(By.pkg(pkg).desc("Open navigation drawer")));owned.addAll(n.findObjects(By.pkg(pkg).desc("Show roots")));}
                if(owned.size()!=1||!lb.equals(owned.get(0).getVisibleBounds())||(root&&!FormatQaProvider.TITLE.equals(owned.get(0).getText())))return PdfPickerControl.no(QaNotebookHomePolicy.State.BAD_CHILD);
            }
            return new PdfPickerControl(QaNotebookHomePolicy.State.READY,n,new android.graphics.Rect(lb));
        }
        return PdfPickerControl.no(QaNotebookHomePolicy.State.NOT_CLICKABLE);
    }
    private PdfSaveWitness pdfSavePicker(String pkg,boolean drawerUsed){
        if(!pkg.equals(device.getCurrentPackageName()))return PdfSaveWitness.fail(QaTrace.Reason.PDF_SAVE_PICKER_FOREGROUND_CHANGED);
        android.graphics.Rect screen=pdfSaveScreen(),scope=screen;
        List<UiObject2> lists=device.findObjects(By.pkg(pkg).res(PDF_ROOT_LIST));
        QaNotebookHomePolicy.State listState=pdfPickerState(lists,screen);
        List<UiObject2> roots=new ArrayList<>(),drawers=new ArrayList<>();
        if(listState==QaNotebookHomePolicy.State.READY){UiObject2 list=lists.get(0);scope=list.getVisibleBounds();roots=list.findObjects(By.pkg(pkg).res("android:id/title").text(FormatQaProvider.TITLE));}
        else if(listState==QaNotebookHomePolicy.State.ABSENT&&!drawerUsed){drawers.addAll(device.findObjects(By.pkg(pkg).desc("Open navigation drawer")));drawers.addAll(device.findObjects(By.pkg(pkg).desc("Show roots")));}
        PdfPickerControl root=pdfPickerAction(pkg,roots,scope,true),drawer=pdfPickerAction(pkg,drawers,screen,false);
        QaNotebookHomePolicy.PickerChoice choice=QaNotebookHomePolicy.pickerChoice(pkg.equals(device.getCurrentPackageName()),drawerUsed,listState,root.state,drawer.state);
        if(choice==QaNotebookHomePolicy.PickerChoice.ROOT)return pdfSaveFound(root.action,scope,root.label,PdfSaveKind.ROOT,pkg);
        if(choice==QaNotebookHomePolicy.PickerChoice.DRAWER)return pdfSaveFound(drawer.action,screen,drawer.label,PdfSaveKind.DRAWER,pkg);
        return PdfSaveWitness.fail(QaTrace.Reason.valueOf("PDF_SAVE_"+choice.name().substring(3)));
    }
    private PdfSaveWitness pdfSaveMatchingPicker(String pkg,boolean drawerUsed,PdfSaveKind kind){
        PdfSaveWitness n=pdfSavePicker(pkg,drawerUsed);
        return n.node!=null&&n.kind!=kind?PdfSaveWitness.fail(QaTrace.Reason.PDF_SAVE_FRESH_CHANGED):n;
    }
    // Android 15 DocumentsUI fragment_save.xml: the only filename EditText
    // carries android:id/title; the exact Material Save action is button1.
    private PdfSaveWitness pdfSaveFilename(String pkg,String expected){
        if(!pkg.equals(device.getCurrentPackageName()))return PdfSaveWitness.fail(QaTrace.Reason.PDF_SAVE_FOREGROUND);
        List<UiObject2> fields=device.findObjects(By.pkg(pkg).clazz("android.widget.EditText"));
        if(fields.isEmpty())return PdfSaveWitness.fail(QaTrace.Reason.PDF_SAVE_CONTROL_ABSENT);
        if(fields.size()!=1)return PdfSaveWitness.fail(QaTrace.Reason.PDF_SAVE_CONTROL_AMBIGUOUS);
        UiObject2 n=fields.get(0);
        if(!"android:id/title".equals(n.getResourceName()))return PdfSaveWitness.fail(QaTrace.Reason.PDF_SAVE_CONTROL_IDENTITY);
        if(!n.isEnabled())return PdfSaveWitness.fail(QaTrace.Reason.PDF_SAVE_CONTROL_DISABLED);
        if(expected!=null&&!expected.equals(n.getText()))return PdfSaveWitness.fail(QaTrace.Reason.PDF_SAVE_FILENAME_VALUE);
        return pdfSaveFound(n,pdfSaveScreen(),n.getVisibleBounds(),PdfSaveKind.FILENAME,pkg);
    }
    private PdfSaveWitness pdfSaveConfirm(String pkg,String requested){
        PdfSaveWitness name=pdfSaveFilename(pkg,requested);if(name.node==null)return name;
        List<UiObject2> buttons=device.findObjects(By.pkg(pkg).res("android:id/button1"));
        if(buttons.isEmpty())return PdfSaveWitness.fail(QaTrace.Reason.PDF_SAVE_CONTROL_ABSENT);
        if(buttons.size()!=1)return PdfSaveWitness.fail(QaTrace.Reason.PDF_SAVE_CONTROL_AMBIGUOUS);
        UiObject2 n=buttons.get(0);
        if(!"Save".equals(n.getText())&&!"SAVE".equals(n.getText()))return PdfSaveWitness.fail(QaTrace.Reason.PDF_SAVE_CONTROL_IDENTITY);
        if(!n.isEnabled()||!n.isClickable())return PdfSaveWitness.fail(QaTrace.Reason.PDF_SAVE_CONTROL_DISABLED);
        // Exact input and button must remain on the same foreground picker.
        // Match both geometries in fresh observations; neither may overlap.
        PdfSaveWitness button=pdfSaveFound(n,pdfSaveScreen(),n.getVisibleBounds(),PdfSaveKind.CONFIRM,pkg);
        if(button.node==null)return button;
        PdfSaveWitness current=pdfSaveFilename(pkg,requested);
        if(!name.same(current)||android.graphics.Rect.intersects(name.bounds,button.bounds))return PdfSaveWitness.fail(QaTrace.Reason.PDF_SAVE_FRESH_CHANGED);
        return new PdfSaveWitness(button.node,button.bounds,button.scope,button.label,new android.graphics.Rect(current.bounds),button.kind,pkg,QaTrace.Reason.NONE);
    }
    private Export pdfSave()throws Exception{
        Set<String> before=outputs();
        trace.stage(PDF_SAVE_READY);pdfSaveAction(()->pdfSaveApp(false),PdfSaveKind.APP_SAVE,null,QaTrace.Reason.PDF_SAVE_ACTION_STALE);
        trace.stage(PDF_SAVE_PICKER_FOREGROUND);String pkg=pdfSavePickerForeground();
        trace.stage(PDF_SAVE_PICKER_ROOT);PdfSaveWitness choice=pdfSaveAwait(()->pdfSavePicker(pkg,false));boolean drawerUsed=choice.kind==PdfSaveKind.DRAWER;
        if(drawerUsed)pdfSaveAction(()->pdfSaveMatchingPicker(pkg,false,PdfSaveKind.DRAWER),PdfSaveKind.DRAWER,null,QaTrace.Reason.PDF_SAVE_DRAWER_TAP_STALE);
        pdfSaveAction(()->pdfSaveMatchingPicker(pkg,drawerUsed,PdfSaveKind.ROOT),PdfSaveKind.ROOT,null,QaTrace.Reason.PDF_SAVE_ROOT_TAP_STALE);
        String requested="qa-format-"+UUID.randomUUID().toString().substring(0,8)+".pdf";
        trace.stage(PDF_SAVE_FILENAME);pdfSaveAction(()->pdfSaveFilename(pkg,null),PdfSaveKind.FILENAME,requested,QaTrace.Reason.PDF_SAVE_ACTION_STALE);
        trace.stage(PDF_SAVE_FILENAME_VALUE);pdfSaveAwait(()->pdfSaveFilename(pkg,requested));
        trace.stage(PDF_SAVE_PICKER_CONFIRM);pdfSaveAction(()->pdfSaveConfirm(pkg,requested),PdfSaveKind.CONFIRM,null,QaTrace.Reason.PDF_SAVE_ACTION_STALE);
        trace.stage(PDF_SAVE_STATUS);pdfSaveAwait(()->pdfSaveApp(true));
        trace.stage(PDF_SAVE_OUTPUT);Set<String> added=outputs();assertTrue(added.containsAll(before));added.removeAll(before);assertEquals("Exactly one newly created SAF output",1,added.size());
        String id=added.iterator().next(),actual=control("format-output-name",id).getString("name");assertEquals(requested,actual);assertEquals(FormatQaProvider.PDF,FormatQaProvider.mime(id));Uri u=FormatQaProvider.uri(id);
        trace.stage(PDF_SAVE_GRANTS);assertTrue(nativeLaunch.grant(u,Intent.FLAG_GRANT_READ_URI_PERMISSION)&&nativeLaunch.grant(u,Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
        trace.stage(PDF_SAVE_READ);byte[] exported=bytes("format-output",id);assertArrayEquals(exported,nativeLaunch.read(u));return new Export(id,actual,exported);
    }

    @Test public void actualSupportedPdfPreviewEditVerifySaveCopyReopen()throws Exception{
        trace.stage(FORMAT_LAUNCH);launch("edit-supported.pdf");byte[] source=bytes("format-source","edit-supported.pdf");
        assertEquals("efb5ff55623c612545e2f2d9d12fda497d8bc4ed2ab3de69656e03a03528cb16",DocxSmokeTest.sha(source));
        trace.stage(FORMAT_VISIBLE);text("edit-supported.pdf");text("PDF preview");text("Page 1 / 3");panelDesc("Original page 1");
        // Known editable-supported fixture: must show native text object, not tolerate a read-only alternative.
        trace.stage(FORMAT_EDIT);
        trace.stage(PDF_EDIT_SELECT);PdfEditWitness selected=awaitPdfEdit(
                ()->pdfEditLabel(FormatIndependent.OLD_PDF,true,true),Direction.DOWN);
        pdfEditClick(selected);
        trace.stage(PDF_EDIT_ORIGINAL);awaitPdfEdit(()->pdfEditLabel("Original: "+FormatIndependent.OLD_PDF,false,false),Direction.DOWN);
        trace.stage(PDF_EDIT_FIELD);PdfEditWitness replacement=awaitPdfEdit(()->pdfEditField(FormatIndependent.OLD_PDF),Direction.DOWN);
        assertTrue(APP.equals(device.getCurrentPackageName())&&APP.equals(replacement.node.getApplicationPackage())
                &&PDF_FIELD.equals(replacement.node.getClassName())&&replacement.node.isEnabled()
                &&FormatIndependent.OLD_PDF.equals(replacement.node.getText())&&replacement.bounds.equals(replacement.node.getVisibleBounds()));
        replacement.node.setText(FormatIndependent.NEW_PDF); // actual field, one attempt
        trace.stage(PDF_EDIT_VALUE);awaitPdfEdit(()->pdfEditField(FormatIndependent.NEW_PDF),null);
        trace.stage(PDF_EDIT_QUEUE);pdfEditClick(awaitPdfEdit(()->pdfEditLabel("Queue replacement",true,false),Direction.DOWN));
        trace.stage(PDF_EDIT_PENDING);awaitPdfEdit(()->pdfEditLabel("Pending edits (1/8)",false,false),Direction.DOWN);
        trace.stage(PDF_EDIT_QUEUED_VALUE);awaitPdfEdit(()->pdfEditQueued(selected.identity),Direction.DOWN);
        trace.stage(FORMAT_NATIVE_VERIFY);
        trace.stage(PDF_NATIVE_VERIFY_ACTION);pdfEditClick(awaitPdfEdit(()->pdfEditLabel("Verify 1 changes",true,false),Direction.DOWN));
        trace.stage(PDF_NATIVE_VERIFY_STATUS);pdfFindDirectional(By.pkg(APP).text("All edits passed native verification. Save a separate copy to keep them."),Direction.UP,true);
        trace.stage(PDF_NATIVE_VERIFY_PREVIEW);pdfFindDirectionalUntil(By.pkg(APP).desc("Verified edited page 1"),Direction.UP,false,SystemClock.uptimeMillis()+WAIT,5000);
        trace.stage(FORMAT_SAVE);Export out=pdfSave();trace.stage(FORMAT_SOURCE_UNCHANGED);assertArrayEquals("Original PDF source changed",source,bytes("format-source","edit-supported.pdf"));
        trace.stage(FORMAT_VERIFY);FormatIndependent.verifyPdfRaster(app.getCacheDir(),source,out.bytes);
        trace.stage(FORMAT_REOPEN);reopen(out);verifiedPdfOutput=new RefusalSurface(out.id,out.name,DocxSmokeTest.sha(out.bytes),null);
        trace.stage(PDF_REOPEN_NAME);pdfWaitVisible(By.pkg(APP).text(out.name),WAIT);
        trace.stage(PDF_REOPEN_TITLE);pdfWaitVisible(By.pkg(APP).text("PDF preview"),WAIT);
        trace.stage(PDF_REOPEN_PAGE_ONE);pdfWaitVisible(By.pkg(APP).text("Page 1 / 3"),WAIT);
        trace.stage(PDF_REOPEN_PREVIEW_ONE);pdfAwaitPagePreview("Original page 1");
        // Generated mapped PDF is expected to reopen read-only AFTER a real verified save.
        trace.stage(PDF_REOPEN_REFUSAL);pdfExplicitRefusal();
        trace.stage(PDF_REOPEN_NOSAVE);pdfRefusedSaveDisabled();
        // Page traversal on reopened independently validated output.
        trace.stage(PDF_REOPEN_NEXT);UiObject2 next=pdfFindDirectional(By.pkg(APP).text("Next"),Direction.UP,false);
        assertTrue(APP.equals(device.getCurrentPackageName())&&next.isEnabled());next.click();
        trace.stage(PDF_REOPEN_PAGE_TWO);pdfWaitVisible(By.pkg(APP).text("Page 2 / 3"),WAIT);
        trace.stage(PDF_REOPEN_PREVIEW_TWO);pdfAwaitPagePreview("Original page 2");
        trace.stage(FORMAT_EVIDENCE);retain("pdf-output.pdf",out.bytes);trace.stage(COMPLETE);
    }

    @Test public void actualUnsupportedRotatedPdfReadOnlyPreview()throws Exception{
        trace.stage(FORMAT_LAUNCH);launch("read-only-rotated.pdf");byte[] source=bytes("format-source","read-only-rotated.pdf");
        Set<String> before=outputs();trace.stage(FORMAT_VISIBLE);text("read-only-rotated.pdf");text("PDF preview");text("Page 1 / 3");
        panelDesc("Original page 1");trace.stage(FORMAT_REFUSAL_ONE);
        trace.stage(PDF_ROTATED_REFUSAL);pdfExplicitRefusal();
        trace.stage(PDF_ROTATED_NOSAVE);pdfRefusedSaveDisabled();
        trace.stage(FORMAT_SOURCE_UNCHANGED);assertEquals(before,outputs());assertArrayEquals(source,bytes("format-source","read-only-rotated.pdf"));trace.stage(COMPLETE);
    }

    @Test public void actualFakePdfRefused()throws Exception{
        trace.stage(FORMAT_LAUNCH);launch("fake.pdf");byte[] source=bytes("format-source","fake.pdf");Set<String> before=outputs();
        trace.stage(FORMAT_REFUSAL_ONE);contains("Could not open file:");contains("Not a supported PDF.");noSave();
        trace.stage(FORMAT_SOURCE_UNCHANGED);assertEquals(before,outputs());assertArrayEquals(source,bytes("format-source","fake.pdf"));trace.stage(COMPLETE);
    }
}
