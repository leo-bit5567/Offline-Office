package qa.officeshell.labqa;

/** Pure decision policy for one actual, bounded native notebook entry action.
 * A missing, disabled, ambiguous, stale or incompatible state never authorizes input. */
final class QaNotebookHomePolicy {
    enum State { ABSENT, AMBIGUOUS, BAD_LABEL, BAD_GEOMETRY, DISABLED, READY }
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
        for(State s:o.fields())if(s==State.BAD_LABEL)return Block.LABEL;
        for(State s:o.fields())if(s==State.BAD_GEOMETRY)return Block.GEOMETRY;
        for(State s:o.fields())if(s==State.DISABLED)return Block.DISABLED;
        return Block.MISSING;
    }
    static boolean inside(int x1,int y1,int x2,int y2,int left,int top,int right,int bottom){
        return right>left&&bottom>top&&x2>x1&&y2>y1&&x1>=left&&y1>=top&&x2<=right&&y2<=bottom;
    }
    static boolean sameAction(Route before,Route after,boolean sameGeometry,boolean attempted){
        return !attempted&&sameGeometry&&before==after&&(after==Route.ENTER_NOTEBOOKS||after==Route.LEAVE_NOTEBOOK);
    }
    private QaNotebookHomePolicy(){}
}
