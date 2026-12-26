package qa.officeshell.labqa;

import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** Pure fail-closed policy for the separate semantic user-interface demonstration. */
final class QaSemanticPolicy {
    enum Role { BUTTON, FIELD, STATIC }
    enum State { READY, ABSENT, AMBIGUOUS, GEOMETRY, DISABLED, ACTION_UNAVAILABLE, WRONG_VALUE }
    record Box(int left,int top,int right,int bottom) {
        boolean inside(Box outer) {
            return right>left&&bottom>top&&outer!=null&&left>=outer.left&&top>=outer.top&&right<=outer.right&&bottom<=outer.bottom;
        }
    }
    record Fact(Role role,String label,String value,boolean ours,boolean visible,boolean enabled,
                boolean action,boolean leaf,Box bounds,Box web,int window) {}
    record Choice(State state,int index) {}
    enum Offscreen { ABSENT, FALSE, TRUE, MALFORMED }
    static Offscreen offscreen(boolean present,Object value) {
        if(!present)return Offscreen.ABSENT;
        if(Boolean.FALSE.equals(value))return Offscreen.FALSE;
        if(Boolean.TRUE.equals(value))return Offscreen.TRUE;
        return Offscreen.MALFORMED;
    }
    static boolean visibleProjection(boolean visible,Offscreen offscreen) {
        return visible&&(offscreen==Offscreen.ABSENT||offscreen==Offscreen.FALSE);
    }
    static boolean completeChildren(int advertised,int observed) {
        return advertised>=0&&advertised==observed;
    }
    static boolean singleReplaceLabel(String text,String description) {
        // Source supplies identical visible text and aria-label for this
        // button; an absent projection is acceptable, a conflicting one is not.
        return ("Replace".equals(text)||"Replace".equals(description))&&
            (text==null||text.isEmpty()||"Replace".equals(text))&&
            (description==null||description.isEmpty()||"Replace".equals(description));
    }
    static Choice select(List<Fact> candidates,Role role,String label,String value) {
        int match=-1;
        for(int i=0;i<candidates.size();i++){
            Fact f=candidates.get(i);
            if(f.role()!=role||!label.equals(f.label()))continue;
            if(match!=-1)return new Choice(State.AMBIGUOUS,-1);
            match=i;
        }
        if(match<0)return new Choice(State.ABSENT,-1);
        Fact f=candidates.get(match);
        if(!f.ours()||!f.visible()||f.bounds()==null||!f.bounds().inside(f.web()))return new Choice(State.GEOMETRY,-1);
        if(!f.enabled())return new Choice(State.DISABLED,-1);
        if(role==Role.STATIC&&!f.leaf()||role!=Role.STATIC&&!f.action())return new Choice(State.ACTION_UNAVAILABLE,-1);
        if(value!=null&&!value.equals(f.value()))return new Choice(State.WRONG_VALUE,-1);
        return new Choice(State.READY,match);
    }
    enum Attempt { REFUSED, REJECTED, ACCEPTED }
    /** Called at most once by a transaction after full exact observations.
     * A failed or throwing accessibility action is terminal, never a retry. */
    static Attempt attempt(boolean sameIdentity,boolean currentWindow,boolean nativeTarget,boolean refreshed,
                           boolean inTime,boolean actionable,BooleanSupplier action) {
        if(!sameIdentity||!currentWindow||!nativeTarget||!refreshed||!inTime||!actionable)return Attempt.REFUSED;
        try{return action.getAsBoolean()?Attempt.ACCEPTED:Attempt.REJECTED;}
        catch(RuntimeException rejected){return Attempt.REJECTED;}
    }
    static boolean compatible(List<Fact> facts) {
        if(facts.isEmpty())return false;
        Fact first=facts.get(0);
        for(int i=0;i<facts.size();i++){
            Fact x=facts.get(i);
            if(x.window()!=first.window()||!Objects.equals(x.web(),first.web()))return false;
            for(int j=0;j<i;j++){
                Box a=x.bounds(),b=facts.get(j).bounds();
                if(a.left()<b.right()&&a.right()>b.left()&&a.top()<b.bottom()&&a.bottom()>b.top())return false;
            }
        }
        return true;
    }
    private QaSemanticPolicy(){}
}
