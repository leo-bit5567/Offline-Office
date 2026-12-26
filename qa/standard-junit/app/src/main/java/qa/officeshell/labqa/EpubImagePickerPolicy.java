package qa.officeshell.labqa;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

/** Only the normal API35 DocumentsUI List-view filename row. Photo-grid
 * descriptions are not filenames and are not action alternatives. */
final class EpubImagePickerPolicy {
    static final Set<String> PACKAGES=Set.of("com.android.documentsui","com.google.android.documentsui");
    static final String LINEAR="android.widget.LinearLayout",TITLE="android:id/title";
    static final String LIST="sub_menu_list",GRID="sub_menu_grid";
    static final Set<String> FILES=Set.of("replacement.png","wrong-dimensions.png");
    record Shape(String pkg,String clazz,String res,String desc,String text,EpubImageRevealPolicy.Box box,
                 int display,boolean enabled,boolean clickable,boolean scrollable,boolean selected){}
    static boolean res(Shape n,String id){return n!=null&&PACKAGES.stream().anyMatch(p->(p+":id/"+id).equals(n.res));}
    static boolean scalar(Shape n,String pkg,EpubImageRevealPolicy.Box scope,int display){
        return n!=null&&PACKAGES.contains(pkg)&&pkg.equals(n.pkg)&&n.clazz!=null&&n.box!=null
                &&n.box.within(scope)&&n.display==display&&n.enabled;
    }
    private static boolean empty(String s){return s==null||s.isEmpty();}
    static boolean sameShape(Shape a,Shape b,boolean bounds){
        return a!=null&&b!=null&&Objects.equals(a.pkg,b.pkg)&&Objects.equals(a.clazz,b.clazz)&&Objects.equals(a.res,b.res)
                &&Objects.equals(a.desc,b.desc)&&Objects.equals(a.text,b.text)&&(!bounds||Objects.equals(a.box,b.box))
                &&a.display==b.display&&a.enabled==b.enabled&&a.clickable==b.clickable&&a.scrollable==b.scrollable&&a.selected==b.selected;
    }
    /** NavigationViewManager shows the same root.title in both the
     * actual Toolbar and the horizontal breadcrumb. Only the globally
     * resource-bound Toolbar's own unique selected title authenticates
     * the root; an outside text projection is not a candidate at all. */
    static boolean toolbarTitle(String pkg,Shape toolbar,Shape title,String expected,int scopedCount,
                                boolean selectedSource,boolean direct){
        return toolbar!=null&&title!=null&&expected!=null&&!expected.isEmpty()&&scopedCount==1&&selectedSource&&direct
                &&res(toolbar,"toolbar")&&scalar(toolbar,pkg,toolbar.box,toolbar.display)
                &&scalar(title,pkg,toolbar.box,toolbar.display)&&"android.widget.TextView".equals(title.clazz)
                &&expected.equals(title.text);
    }
    /** Filename proof is deliberately different: no duplicate exact
     * filename anywhere or alternate text-only projection is accepted. */
    static boolean fileTitleCounts(int globalExact,int scopedExact,int globalText){
        return globalExact==1&&scopedExact==1&&globalText==1;
    }
    static boolean submenuClass(Shape n){return n!=null&&Set.of("androidx.appcompat.widget.ActionMenuView","androidx.appcompat.widget.LinearLayoutCompat","android.view.ViewGroup").contains(n.clazz);}
    /** Source-standard compact app_bar paths, allowing AX to elide only
     * these exact intermediate wrappers in their original order. */
    static boolean appBarPath(List<Shape> wrappers,boolean header){
        if(wrappers==null||wrappers.size()>(header?2:1))return false;
        int stage=0;
        for(Shape w:wrappers){
            if(w==null||w.clickable)return false;
            if(header&&stage==0&&empty(w.res)&&Set.of("androidx.core.widget.NestedScrollView","android.widget.ScrollView").contains(w.clazz)){stage=1;continue;}
            if(stage<=1&&res(w,"collapsing_toolbar")&&Set.of("com.google.android.material.appbar.CollapsingToolbarLayout","android.widget.FrameLayout").contains(w.clazz)&&!w.scrollable){stage=2;continue;}
            return false;
        }
        return true;
    }
    enum Mode { GRID, LIST }
    /** Grid-view action is visible only while List mode is active, and
     * vice versa. Exactly one positively bound header action must exist. */
    static Mode mode(String pkg,Shape submenu,Shape action,int listCount,int gridCount,boolean exactScope,boolean direct){
        if(submenu==null||action==null||!exactScope||!direct||!res(submenu,"sub_menu")||!submenuClass(submenu)||!scalar(submenu,pkg,submenu.box,submenu.display)||!scalar(action,pkg,submenu.box,submenu.display)
                ||!action.clickable||action.scrollable)return null;
        String id,label;Mode current;
        if(listCount==1&&gridCount==0){id=LIST;label="List view";current=Mode.GRID;}
        else if(gridCount==1&&listCount==0){id=GRID;label="Grid view";current=Mode.LIST;}
        else return null;
        return res(action,id)&&(label.equals(action.desc)||label.equals(action.text))
                &&(empty(action.desc)||label.equals(action.desc))&&(empty(action.text)||label.equals(action.text))?current:null;
    }
    /** Exact normal-list source: title -> three untagged non-actionable
     * LinearLayouts -> item_root; accessibility may elide some wrappers.
     * The tagged row itself must be a direct actual dir_list child. No
     * grid, arbitrary ancestor, preview, or untagged widescreen fallback. */
    static boolean row(String pkg,String file,Shape list,Shape owner,Shape title,List<Shape> wrappers,
                       boolean exactGlobalTitle,boolean exactScopedTitle,boolean exactOwnedTitle,boolean pathBound,
                       boolean directRow,boolean listMode,boolean separateSiblingHit){
        if(!FILES.contains(file)||list==null||owner==null||title==null||wrappers==null||wrappers.size()>3
                ||!exactGlobalTitle||!exactScopedTitle||!exactOwnedTitle||!pathBound||!directRow||!listMode||!separateSiblingHit
                ||!scalar(list,pkg,list.box,list.display)||!res(list,"dir_list")||!"androidx.recyclerview.widget.RecyclerView".equals(list.clazz)||!res(owner,"item_root")||!LINEAR.equals(owner.clazz)||!scalar(owner,pkg,list.box,list.display)
                ||!owner.clickable||owner.scrollable||owner.selected||owner.box.equals(list.box)
                ||!scalar(title,pkg,owner.box,list.display)||!TITLE.equals(title.res)||!"android.widget.TextView".equals(title.clazz)
                ||!file.equals(title.text)||title.clickable||title.scrollable
                ||!title.box.interior(owner.box)||!title.box.interior(list.box))return false;
        // Horizontal match_parent row is normal; title must be wholly
        // interior. A row ending at the viewport's lower clipped edge
        // is not certified; first full row may start at the list top.
        if(owner.box.height()<192||owner.box.bottom()>=list.box.bottom()||owner.box.top()==list.box.top()&&list.scrollable)return false;
        EpubImageRevealPolicy.Box previous=title.box;
        for(Shape w:wrappers){
            if(!scalar(w,pkg,owner.box,list.display)||!LINEAR.equals(w.clazz)||!empty(w.res)||w.clickable||w.scrollable
                    ||!previous.within(w.box))return false;
            previous=w.box;
        }
        return previous.within(owner.box);
    }
    record Point(int x,int y){}
    static Point center(EpubImageRevealPolicy.Box b){return new Point(b.left()+b.width()/2,b.top()+b.height()/2);}
    private static void require(boolean ok){if(!ok)throw new AssertionError("EPUB_IMAGE_GATE");}
    /** One owner-derived physical click. Fresh complete owner/title bounds
     * must agree; reject any in-place Point clipping or uncertain click. */
    static void clickExactly(EpubImageRevealPolicy.Box scope,EpubImageRevealPolicy.Box owner,EpubImageRevealPolicy.Box hit,
                             Supplier<Point> visibleCenter,Supplier<EpubImageRevealPolicy.Box> hitBounds,
                             Supplier<EpubImageRevealPolicy.Box> ownerBounds,Function<Point,Point> click){
        require(owner!=null&&hit!=null&&owner.within(scope)&&hit.within(owner));
        Point center=center(hit);
        require(center.equals(visibleCenter.get())&&hit.equals(hitBounds.get())&&owner.equals(ownerBounds.get()));
        require(center.equals(click.apply(center))); // never replay
    }
}
