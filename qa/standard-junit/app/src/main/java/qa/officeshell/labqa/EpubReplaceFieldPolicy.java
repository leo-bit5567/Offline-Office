package qa.officeshell.labqa;

/** Pure exact identities, containment and value states for the two synthetic
 * Replace text fields only. No index, old-value, or absent-label fallback. */
final class EpubReplaceFieldPolicy {
    static final String APP="org.example.officeshell.office.qa",FIELD="android.widget.EditText";
    static final String EXISTING_GROUP="epub_existing_group",REPLACEMENT_GROUP="epub_replacement_group",
            EXISTING_FIELD="epub_existing_field",REPLACEMENT_FIELD="epub_replacement_field",
            EXISTING_LABEL="Exact existing text",REPLACEMENT_LABEL="Replacement";
    enum Phase { EMPTY, OLD, BOTH }
    record Box(int left,int top,int right,int bottom){
        boolean valid(){return left>=0&&top>=0&&right>left&&bottom>top&&right<=100000&&bottom<=100000;}
        boolean within(Box b){return b!=null&&valid()&&b.valid()&&left>=b.left&&right<=b.right&&top>=b.top&&bottom<=b.bottom;}
        // Product explicitly fillMaxWidth(): horizontal equality is normal.
        // Only vertically wholly interior nodes may certify the pair.
        boolean verticalInterior(Box b){return within(b)&&top>b.top&&bottom<b.bottom;}
        boolean intersects(Box b){return b!=null&&left<b.right&&b.left<right&&top<b.bottom&&b.top<bottom;}
    }
    record Shape(String pkg,String clazz,String res,String desc,String text,Box bounds,int display,
                 boolean enabled,boolean clickable,boolean scrollable){}
    record Group(Shape owner,Shape label,Shape field,Shape spoken,boolean exactOwner,boolean exactLabel,boolean exactField,
                 boolean labelImmediate,boolean fieldImmediate,boolean scopeOwned,boolean distinctSources,
                 boolean exactSpoken,boolean spokenDirect,boolean spokenImmediate,boolean spokenLeaf){}
    static boolean flagsPreserved(int before,int after,int include){return include!=0&&(before&include)==include&&before==after;}
    private static boolean empty(String s){return s==null||s.isEmpty();}
    private static boolean visible(Shape n,Box pane,int display){
        return n!=null&&APP.equals(n.pkg)&&n.enabled&&n.display==display&&n.bounds!=null&&n.bounds.within(pane);
    }
    private static boolean group(Group g,boolean replacement,Box pane,int display){
        if(g==null||!g.exactOwner||!g.exactLabel||!g.exactField||!g.labelImmediate||!g.fieldImmediate||!g.scopeOwned||!g.distinctSources)return false;
        Shape o=g.owner,l=g.label,f=g.field;String owner=replacement?REPLACEMENT_GROUP:EXISTING_GROUP,
                field=replacement?REPLACEMENT_FIELD:EXISTING_FIELD,label=replacement?REPLACEMENT_LABEL:EXISTING_LABEL;
        return visible(o,pane,display)&&visible(l,pane,display)&&visible(f,pane,display)
                &&"android.view.View".equals(o.clazz)&&owner.equals(o.res)&&empty(o.desc)&&empty(o.text)&&!o.clickable&&!o.scrollable
                &&"android.widget.TextView".equals(l.clazz)&&label.equals(l.text)&&empty(l.desc)&&!l.clickable&&!l.scrollable
                &&FIELD.equals(f.clazz)&&field.equals(f.res)&&f.clickable
                &&description(f,g.spoken,label,g.exactSpoken,g.spokenDirect,g.spokenImmediate,g.spokenLeaf)
                &&l.bounds.within(o.bounds)&&f.bounds.within(o.bounds)&&l.bounds.bottom<=f.bounds.top&&!l.bounds.intersects(f.bounds);
    }
    static boolean pairStructure(Box pane,int display,Group old,Group replacement,Phase phase,String oldText,String newText,
                        boolean exactTwoFields,boolean disjointSources){
        if(phase==null||oldText==null||oldText.isEmpty()||newText==null||newText.isEmpty()||oldText.equals(newText)
                ||!exactTwoFields||!disjointSources||!group(old,false,pane,display)||!group(replacement,true,pane,display)
                ||old.owner.bounds.intersects(replacement.owner.bounds)||old.field.bounds.intersects(replacement.field.bounds)
                ||old.owner.bounds.bottom>replacement.owner.bounds.top)return false;
        return values(phase,old.field.text,replacement.field.text,oldText,newText);
    }
    static boolean pair(Box pane,int display,Group old,Group replacement,Phase phase,String oldText,String newText,
                        boolean exactTwoFields,boolean disjointSources){
        return pairStructure(pane,display,old,replacement,phase,oldText,newText,exactTwoFields,disjointSources)
                &&old.owner.bounds.verticalInterior(pane)&&replacement.owner.bounds.verticalInterior(pane)
                &&old.label.bounds.verticalInterior(pane)&&old.field.bounds.verticalInterior(pane)
                &&replacement.label.bounds.verticalInterior(pane)&&replacement.field.bounds.verticalInterior(pane);
    }
    // Exact tagged source pair at a vertical edge, caption absent from both
    // global and owned queries. This helper is navigation-only, never edit.
    static boolean description(Shape field,Shape spoken,String label,boolean exact,boolean direct,boolean immediate,boolean leaf){
        if(field==null||spoken==null||!exact||!APP.equals(spoken.pkg)||!label.equals(spoken.desc)||!spoken.enabled||field.bounds==null||spoken.bounds==null
                ||field.display!=spoken.display||!field.bounds.equals(spoken.bounds))return false;
        if(direct)return !immediate&&label.equals(field.desc)&&sameShape(field,spoken,true,true);
        return immediate&&leaf&&empty(field.desc)&&"android.view.View".equals(spoken.clazz)&&empty(spoken.res)&&empty(spoken.text)
                &&!spoken.clickable&&!spoken.scrollable;
    }
    static boolean missingCaptionEdge(Box pane,int display,boolean replacement,Shape owner,Shape field,
                                      boolean exactOwner,boolean exactField,boolean immediate,boolean captionAbsent,boolean spokenBound){
        String group=replacement?REPLACEMENT_GROUP:EXISTING_GROUP,tag=replacement?REPLACEMENT_FIELD:EXISTING_FIELD,
                label=replacement?REPLACEMENT_LABEL:EXISTING_LABEL;
        return exactOwner&&exactField&&immediate&&captionAbsent&&spokenBound&&visible(owner,pane,display)&&visible(field,pane,display)
                &&"android.view.View".equals(owner.clazz)&&group.equals(owner.res)&&empty(owner.desc)&&empty(owner.text)&&!owner.clickable&&!owner.scrollable
                &&FIELD.equals(field.clazz)&&tag.equals(field.res)&&field.clickable&&field.bounds.within(owner.bounds)
                &&(owner.bounds.top==pane.top||owner.bounds.bottom==pane.bottom);
    }
    static boolean values(Phase phase,String old,String replacement,String oldText,String newText){
        if(phase==null||oldText==null||newText==null)return false;
        return switch(phase){
            case EMPTY->"".equals(old)&&"".equals(replacement);
            case OLD->oldText.equals(old)&&"".equals(replacement);
            case BOTH->oldText.equals(old)&&newText.equals(replacement);
        };
    }
    static boolean sameShape(Shape a,Shape b,boolean bounds,boolean value){
        return a!=null&&b!=null&&java.util.Objects.equals(a.pkg,b.pkg)&&java.util.Objects.equals(a.clazz,b.clazz)
                &&java.util.Objects.equals(a.res,b.res)&&java.util.Objects.equals(a.desc,b.desc)
                &&(!value||java.util.Objects.equals(a.text,b.text))&&(!bounds||java.util.Objects.equals(a.bounds,b.bounds))
                &&a.display==b.display&&a.enabled==b.enabled&&a.clickable==b.clickable&&a.scrollable==b.scrollable;
    }
    static <T> void once(T expected,java.util.function.Supplier<T> fresh,java.util.function.BiPredicate<T,T> same,
                         java.util.function.Consumer<T> action){
        T current=fresh.get();
        if(expected==null||current==null||!same.test(expected,current))throw new AssertionError("EPUB_FIELD_PAIR_UNSTABLE");
        action.accept(current); // exactly once; an exception is never replayed
    }
}
