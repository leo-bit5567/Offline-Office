package qa.officeshell.labqa;

import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

/** Narrow structural policy for the fixed EPUB fixture's actual Replace image
 * button. Compose 1.9.4 may expose the description on a non-actionable fake
 * immediate child of the real merging button. No other ancestor is eligible. */
final class EpubImageActionPolicy {
    static final String DESCRIPTION="Replace image: Synthetic chart",LABEL="Replace image";
    static final String APP="org.example.officeshell.office.qa",VIEW="android.view.View",TEXT="android.widget.TextView";
    record Shape(String pkg,String clazz,String res,String desc,String text,
                 EpubImageRevealPolicy.Box box,int display,boolean enabled,
                 boolean clickable,boolean scrollable,int children) {}
    record Relation(boolean direct, boolean projectionIsOwner,
                    boolean projectionImmediate, boolean labelIsOwner,
                    boolean labelImmediate, int exactProjectionCount,
                    int exactLabelCount, boolean projectionBound,
                    boolean labelBound, boolean ownedScope, boolean sameDisplay) {}
    private static boolean empty(String value){return value==null||value.isEmpty();}
    private static boolean shape(Shape n,EpubImageRevealPolicy.Box pane){
        return n!=null&&APP.equals(n.pkg)&&n.clazz!=null&&n.box!=null&&n.box.within(pane)
                &&n.enabled&&!n.scrollable&&n.children>=0&&n.children<=16;
    }
    // Identity is independently revalidated by UiObject2.equals in the
    // caller; these immutable scalar projections never stand in for it.
    static boolean sameShape(Shape a,Shape b,boolean bounds){
        return a!=null&&b!=null&&Objects.equals(a.pkg,b.pkg)&&Objects.equals(a.clazz,b.clazz)
                &&Objects.equals(a.res,b.res)&&Objects.equals(a.desc,b.desc)&&Objects.equals(a.text,b.text)
                &&(!bounds||Objects.equals(a.box,b.box))&&a.display==b.display&&a.enabled==b.enabled
                &&a.clickable==b.clickable&&a.scrollable==b.scrollable&&a.children==b.children;
    }
    /** Exact image identity is checked by the Android source/window adapter,
     * then confirm the very same physical rectangle is the one paired. */
    static boolean pairedImage(EpubImageRevealPolicy.Box pane,EpubImageRevealPolicy.Box expected,
                               EpubImageRevealPolicy.Box fresh,EpubImageRevealPolicy.Box owner,
                               boolean sameSource,boolean owned){
        return pane!=null&&expected!=null&&fresh!=null&&owner!=null&&sameSource&&owned
                &&expected.equals(fresh)&&fresh.within(pane)&&owner.interior(pane)
                &&EpubImagePixelPolicy.full(fresh.width(),fresh.height())&&owner.top()>=fresh.bottom();
    }
    record Coordinate(int x,int y) {}
    private static void require(boolean ok){if(!ok)throw new AssertionError("EPUB_IMAGE_GATE");}
    /** UiObject2.click(Point) may clip/mutate its Point. The caller returns the
     * actual supplied point after the single call; any mutation or exception
     * refuses, with no replay. Compare complete fresh bounds, not just center. */
    static void clickExactly(EpubImageRevealPolicy.Box expected,EpubImageRevealPolicy.Box pane,
                             Supplier<Coordinate> visibleCenter,Supplier<EpubImageRevealPolicy.Box> visibleBounds,
                             Function<Coordinate,Coordinate> clickOnce){
        require(expected!=null&&expected.interior(pane));
        Coordinate center=new Coordinate(expected.left()+expected.width()/2,expected.top()+expected.height()/2);
        require(center.equals(visibleCenter.get()));
        require(expected.equals(visibleBounds.get())); // final independent full bounds refresh
        require(center.equals(clickOnce.apply(center)));
    }
    static boolean exact(EpubImageRevealPolicy.Box pane,Shape projection,Shape owner,Shape label,Relation r){
        if(r==null||!shape(projection,pane)||!shape(owner,pane)||!shape(label,pane)
                ||!DESCRIPTION.equals(projection.desc)||!LABEL.equals(label.text)||!owner.clickable
                ||!r.ownedScope||!r.sameDisplay||owner.display!=projection.display||owner.display!=label.display
                ||r.exactProjectionCount!=1||r.exactLabelCount!=1||!r.projectionBound||!r.labelBound
                ||!projection.box.equals(owner.box)||!label.box.within(owner.box))return false;
        if(r.direct){
            if(!projection.clickable||!r.projectionIsOwner||r.projectionImmediate
                    ||!DESCRIPTION.equals(owner.desc))return false;
        }else{
            // Pinned Compose content-description fake node has exactly this leaf
            // shape; its role-only fake sibling is NOT an alternative action.
            if(projection.clickable||r.projectionIsOwner||!r.projectionImmediate
                    ||!VIEW.equals(projection.clazz)||!empty(projection.res)||!empty(projection.text)
                    ||projection.children!=0||!VIEW.equals(owner.clazz)||!empty(owner.desc))return false;
        }
        // Self-label requires exact owner identity; otherwise the one visible
        // Text child must be bound to the immediate actual button, not its tree's
        // arbitrary descendants. Never accept another clickable label.
        if(r.labelIsOwner)return r.direct&&!r.labelImmediate&&LABEL.equals(owner.text)&&label.clickable;
        return r.labelImmediate&&!label.clickable&&TEXT.equals(label.clazz)&&label.children==0
                &&empty(label.desc)&&empty(owner.text);
    }
}
