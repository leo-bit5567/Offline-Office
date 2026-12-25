package qa.officeshell.labqa;

import java.util.function.BooleanSupplier;

/** Test-only navigation decision, independent of the visible glyph/pixel acceptance gate. */
final class QaTargetRevealPolicy {
    enum Target { NOT_CHECKED, NO_EXACT_LEAF, MULTIPLE, LEAF_HIDDEN, LEAF_OFFSCREEN_ABSENT,
        LEAF_OFFSCREEN_FALSE, LEAF_OFFSCREEN_INVALID, LEAF_OFFSCREEN_TRUE }
    enum Code { NOT_CHECKED, TARGET_REFUSED, NO_ACTION, CHANGED, WRONG_WINDOW, PROFILE_MISMATCH,
        WINDOW_OCCLUDED, LIMIT, TIMEOUT, MODE_UNAVAILABLE, RESTORE_FAILED, ACTION_REFUSED, REQUESTED, ERROR }
    static final class Result {
        final Code code; final Target target;
        Result(Code code,Target target){this.code=code;this.target=target;}
        static Result none(){return new Result(Code.NOT_CHECKED,Target.NOT_CHECKED);}
        static Result fail(Code code){return new Result(code,Target.NOT_CHECKED);}
        boolean unsafe(){return code==Code.TIMEOUT||code==Code.MODE_UNAVAILABLE||code==Code.RESTORE_FAILED||code==Code.ERROR;}
    }
    static final class Probe {
        final int webviews,leafMatches;
        final boolean complete,duplicate,foreign,exactLeaf,visible,action;
        final Target offscreen;
        Probe(int webviews,int leafMatches,boolean complete,boolean duplicate,boolean foreign,
              boolean exactLeaf,boolean visible,Target offscreen,boolean action){
            this.webviews=webviews;this.leafMatches=leafMatches;this.complete=complete;this.duplicate=duplicate;
            this.foreign=foreign;this.exactLeaf=exactLeaf;this.visible=visible;this.offscreen=offscreen;this.action=action;
        }
        Target target(){
            if(duplicate||leafMatches>1)return Target.MULTIPLE;
            if(leafMatches!=1||!exactLeaf)return Target.NO_EXACT_LEAF;
            if(!visible)return Target.LEAF_HIDDEN;
            return offscreen;
        }
        boolean eligible(){return complete&&!foreign&&webviews==1&&target()==Target.LEAF_OFFSCREEN_TRUE;}
    }
    /** Every matching aggregate must lie on the exact terminal's actual recursive ancestor stack. */
    static boolean competingAggregate(boolean exactLeaf,int allMatchingAggregates,int matchingLeafAncestors){
        return exactLeaf&&allMatchingAggregates!=matchingLeafAncestors;
    }
    /** A positive request result means only a navigation action was requested. Never visible/pass. */
    static Result request(Probe before,Probe fresh,boolean sameIdentityBounds,boolean currentWindow,
                          boolean profile,boolean clearWindow,boolean inTime,BooleanSupplier request){
        Target target=fresh==null?(before==null?Target.NOT_CHECKED:before.target()):fresh.target();
        if(before==null||!before.eligible()||fresh==null||!fresh.eligible())return new Result(Code.TARGET_REFUSED,target);
        if(!before.action||!fresh.action)return new Result(Code.NO_ACTION,target);
        if(!sameIdentityBounds)return new Result(Code.CHANGED,target);
        if(!currentWindow)return new Result(Code.WRONG_WINDOW,target);
        if(!profile)return new Result(Code.PROFILE_MISMATCH,target);
        if(!clearWindow)return new Result(Code.WINDOW_OCCLUDED,target);
        if(!inTime)return new Result(Code.TIMEOUT,target);
        try{return new Result(request.getAsBoolean()?Code.REQUESTED:Code.ACTION_REFUSED,target);}
        catch(RuntimeException failure){return new Result(Code.ERROR,target);}
    }
    /** A requested or even visually effective navigation is never acceptance. */
    static boolean freshExactProof(boolean found,boolean corroborated,boolean hasHit){return found&&corroborated&&hasHit;}
    static Result restored(Result result,boolean restored){return restored?result:new Result(Code.RESTORE_FAILED,result.target);}
}
