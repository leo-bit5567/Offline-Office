package qa.officeshell.labqa;

/** Pure decision policy for one actual, bounded native notebook entry action.
 * A missing, disabled, ambiguous, stale or incompatible state never authorizes input. */
final class QaNotebookHomePolicy {
    enum State { ABSENT, AMBIGUOUS, BAD_LABEL, BAD_GEOMETRY, DISABLED, NOT_CLICKABLE, BAD_CHILD, READY }
    enum Route { WAIT, READY_LIBRARY, ENTER_NOTEBOOKS, LEAVE_NOTEBOOK }
    enum Block { OTHER_PACKAGE, MISSING, AMBIGUOUS, LABEL, GEOMETRY, DISABLED, STALE }
    static final class Observation {
        final boolean foreground,stale;
        final State home,nav,create,importBook,library,save,clean;
        Observation(boolean fg,boolean st,State h,State n,State c,State i,State l,State s,State q) {
            foreground=fg;stale=st;home=h;nav=n;create=c;importBook=i;library=l;save=s;clean=q;
        }
        State[] fields(){return new State[]{home,nav,create,importBook,library,save,clean};}
    }
    static Route route(Observation o,boolean actionAlreadyAttempted) {
        if(!o.foreground||o.stale)return Route.WAIT;
        if(o.home==State.ABSENT&&o.nav==State.ABSENT&&o.create==State.READY&&o.importBook==State.READY&&
           o.library==State.ABSENT&&o.save==State.ABSENT&&o.clean==State.ABSENT)return Route.READY_LIBRARY;
        if(actionAlreadyAttempted)return Route.WAIT;
        if(o.home==State.READY&&o.nav==State.READY&&o.create==State.ABSENT&&o.importBook==State.ABSENT&&
           o.library==State.ABSENT&&o.save==State.ABSENT&&o.clean==State.ABSENT)return Route.ENTER_NOTEBOOKS;
        if(o.home==State.ABSENT&&o.nav==State.ABSENT&&o.create==State.ABSENT&&o.importBook==State.ABSENT&&
           o.library==State.READY&&o.save==State.READY&&o.clean==State.READY)return Route.LEAVE_NOTEBOOK;
        return Route.WAIT;
    }
    static Block block(Observation o) {
        if(!o.foreground)return Block.OTHER_PACKAGE;if(o.stale)return Block.STALE;
        for(State s:o.fields())if(s==State.AMBIGUOUS)return Block.AMBIGUOUS;
        for(State s:o.fields())if(s==State.BAD_LABEL||s==State.BAD_CHILD)return Block.LABEL;
        for(State s:o.fields())if(s==State.BAD_GEOMETRY)return Block.GEOMETRY;
        for(State s:o.fields())if(s==State.DISABLED||s==State.NOT_CLICKABLE)return Block.DISABLED;
        return Block.MISSING;
    }
    /** Finite failure description from the last coherent exact witness.
     * Post-attempt states are never permission to navigate again. */
    static String terminal(Observation o,boolean attempted,boolean freshChanged){
        String prefix=attempted?"NB_HOME_POST_":"NB_HOME_PRE_";
        if(!o.foreground)return prefix+"FOREIGN";
        if(o.stale)return prefix+"STALE";
        if(freshChanged&&!attempted)return prefix+"FRESH_CHANGED";
        if(o.home!=State.ABSENT||o.nav!=State.ABSENT){
            if(o.home!=State.READY)return prefix+"ROOT_"+o.home.name();
            if(o.nav!=State.READY)return prefix+"NAV_"+o.nav.name();
            return prefix+"HOME_STILL";
        }
        if(o.create!=State.ABSENT||o.importBook!=State.ABSENT){
            if(o.create!=State.READY)return prefix+"CREATE_"+o.create.name();
            if(o.importBook!=State.READY)return prefix+"IMPORT_"+o.importBook.name();
            return prefix+"LIBRARY_CONFLICT";
        }
        if(o.library!=State.ABSENT||o.save!=State.ABSENT||o.clean!=State.ABSENT){
            if(o.library!=State.READY)return prefix+"EDITOR_LIBRARY_"+o.library.name();
            if(o.save!=State.READY)return prefix+"EDITOR_SAVE_"+o.save.name();
            if(o.clean!=State.READY)return prefix+"EDITOR_CLEAN_"+o.clean.name();
            return prefix+"EDITOR_STILL";
        }
        return prefix+"ROOT_ABSENT";
    }
    enum PickerChoice { ROOT, DRAWER,
        NB_PICKER_FOREGROUND_CHANGED, NB_PICKER_LIST_AMBIGUOUS, NB_PICKER_LIST_DISABLED, NB_PICKER_LIST_OFFSCREEN,
        NB_PICKER_LIST_ABSENT_AFTER_DRAWER, NB_PICKER_ROOT_ABSENT, NB_PICKER_ROOT_AMBIGUOUS,
        NB_PICKER_ROOT_GEOMETRY, NB_PICKER_ROOT_DISABLED, NB_PICKER_ROOT_NO_ACTION, NB_PICKER_DRAWER_ABSENT,
        NB_PICKER_DRAWER_AMBIGUOUS, NB_PICKER_DRAWER_GEOMETRY, NB_PICKER_DRAWER_DISABLED, NB_PICKER_DRAWER_NO_ACTION }
    // Root list presence is the boundary: never escape an open drawer to tap
    // another control when its root is missing, and never open a drawer twice.
    static PickerChoice pickerChoice(boolean foreground,boolean drawerUsed,State list,State root,State drawer){
        if(!foreground)return PickerChoice.NB_PICKER_FOREGROUND_CHANGED;
        if(list==State.AMBIGUOUS)return PickerChoice.NB_PICKER_LIST_AMBIGUOUS;
        if(list==State.READY){
            if(root==State.READY)return PickerChoice.ROOT;
            if(root==State.ABSENT)return PickerChoice.NB_PICKER_ROOT_ABSENT;
            if(root==State.AMBIGUOUS)return PickerChoice.NB_PICKER_ROOT_AMBIGUOUS;
            if(root==State.BAD_GEOMETRY)return PickerChoice.NB_PICKER_ROOT_GEOMETRY;
            if(root==State.NOT_CLICKABLE||root==State.BAD_CHILD||root==State.BAD_LABEL)return PickerChoice.NB_PICKER_ROOT_NO_ACTION;
            return PickerChoice.NB_PICKER_ROOT_DISABLED;
        }
        if(list==State.BAD_GEOMETRY)return PickerChoice.NB_PICKER_LIST_OFFSCREEN;
        if(list!=State.ABSENT)return PickerChoice.NB_PICKER_LIST_DISABLED;
        if(drawerUsed)return PickerChoice.NB_PICKER_LIST_ABSENT_AFTER_DRAWER;
        if(drawer==State.READY)return PickerChoice.DRAWER;
        if(drawer==State.ABSENT)return PickerChoice.NB_PICKER_DRAWER_ABSENT;
        if(drawer==State.AMBIGUOUS)return PickerChoice.NB_PICKER_DRAWER_AMBIGUOUS;
        if(drawer==State.BAD_GEOMETRY)return PickerChoice.NB_PICKER_DRAWER_GEOMETRY;
        if(drawer==State.NOT_CLICKABLE||drawer==State.BAD_CHILD||drawer==State.BAD_LABEL)return PickerChoice.NB_PICKER_DRAWER_NO_ACTION;
        return PickerChoice.NB_PICKER_DRAWER_DISABLED;
    }
    static boolean samePickerAction(PickerChoice before,PickerChoice after,boolean sameBounds,boolean sameScope){
        return before==after&&(before==PickerChoice.ROOT||before==PickerChoice.DRAWER)&&sameBounds&&sameScope;
    }
    static boolean exactLabelAncestor(int depth,boolean samePackage,boolean labelContained,boolean boundaryContained,
                                      boolean clickable,boolean enabled,boolean isBoundary){
        return depth>=0&&depth<=3&&samePackage&&labelContained&&boundaryContained&&clickable&&enabled&&!isBoundary;
    }
    static boolean inside(int x1,int y1,int x2,int y2,int left,int top,int right,int bottom){
        return right>left&&bottom>top&&x2>x1&&y2>y1&&x1>=left&&y1>=top&&x2<=right&&y2<=bottom;
    }
    static boolean sameAction(Route before,Route after,boolean sameGeometry,boolean attempted){
        return !attempted&&sameGeometry&&before==after&&(after==Route.ENTER_NOTEBOOKS||after==Route.LEAVE_NOTEBOOK);
    }
    private QaNotebookHomePolicy(){}
}
