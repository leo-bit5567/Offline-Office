package qa.officeshell.labqa;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static qa.officeshell.labqa.QaSemanticPolicy.*;
public final class QaSemanticPolicyTest {
    private static final Box WEB=new Box(0,0,400,600), A=new Box(10,10,110,60), B=new Box(10,70,110,120);
    private static Fact f(Role role,String label,String value,boolean ours,boolean visible,boolean enabled,boolean action,boolean leaf,Box bounds,int window){
        return new Fact(role,label,value,ours,visible,enabled,action,leaf,bounds,WEB,window);
    }
    private static Fact button(){return f(Role.BUTTON,"Replace",null,true,true,true,true,false,A,1);}
    @Test public void uniqueExactRoleLabelCanAuthorizeSingleAction(){
        Fact decoy=f(Role.BUTTON,"Replace all",null,true,true,true,true,false,B,1);
        assertEquals(new Choice(State.READY,0),select(List.of(button(),decoy),Role.BUTTON,"Replace",null));
        assertEquals(State.ABSENT,select(List.of(decoy),Role.BUTTON,"Replace",null).state());
    }
    @Test public void replaceAllAndContradictoryProjectionCannotAuthorizeSingleReplace(){
        assertTrue(singleReplaceLabel("Replace","Replace"));assertTrue(singleReplaceLabel("Replace",null));
        assertTrue(singleReplaceLabel(null,"Replace"));assertFalse(singleReplaceLabel("Replace all","Replace"));
        assertFalse(singleReplaceLabel("Replace","Replace all"));assertFalse(singleReplaceLabel("Replace all","Replace all"));
    }
    @Test public void duplicateEvenOffscreenFailsClosed(){
        Fact hidden=f(Role.BUTTON,"Replace",null,true,false,true,true,false,B,1);
        assertEquals(State.AMBIGUOUS,select(List.of(button(),hidden),Role.BUTTON,"Replace",null).state());
    }
    @Test public void refusesForeignDisabledClippedOrNonactionable(){
        for(Fact bad:List.of(
            f(Role.BUTTON,"Replace",null,false,true,true,true,false,A,1),
            f(Role.BUTTON,"Replace",null,true,false,true,true,false,A,1),
            f(Role.BUTTON,"Replace",null,true,true,true,true,false,new Box(-1,10,110,60),1)))
            assertEquals(State.GEOMETRY,select(List.of(bad),Role.BUTTON,"Replace",null).state());
        assertEquals(State.DISABLED,select(List.of(f(Role.BUTTON,"Replace",null,true,true,false,true,false,A,1)),Role.BUTTON,"Replace",null).state());
        assertEquals(State.ACTION_UNAVAILABLE,select(List.of(f(Role.BUTTON,"Replace",null,true,true,true,false,false,A,1)),Role.BUTTON,"Replace",null).state());
    }
    @Test public void exactFieldValueAndStaticLeafAreMandatory(){
        Fact field=f(Role.FIELD,"Find","old",true,true,true,true,false,A,1);
        assertEquals(State.WRONG_VALUE,select(List.of(field),Role.FIELD,"Find","new").state());
        assertEquals(State.READY,select(List.of(field),Role.FIELD,"Find","old").state());
        assertEquals(State.ACTION_UNAVAILABLE,select(List.of(f(Role.STATIC,"1 / 1",null,true,true,true,false,false,A,1)),Role.STATIC,"1 / 1",null).state());
        assertEquals(State.READY,select(List.of(f(Role.STATIC,"1 / 1",null,true,true,true,false,true,A,1)),Role.STATIC,"1 / 1",null).state());
    }
    @Test public void jointReplaceWitnessRequiresSameWebWindowAndDisjointBounds(){
        Fact field=f(Role.FIELD,"Find","old",true,true,true,true,false,B,1);
        assertTrue(compatible(List.of(button(),field)));
        assertFalse(compatible(List.of(button(),f(Role.FIELD,"Find","old",true,true,true,true,false,A,1))));
        assertFalse(compatible(List.of(button(),f(Role.FIELD,"Find","old",true,true,true,true,false,B,2))));
        assertFalse(compatible(List.of(button(),new Fact(Role.FIELD,"Find","old",true,true,true,true,false,B,new Box(0,0,500,600),1))));
    }
    @Test public void affirmativeOrMalformedOffscreenProjectionRefusedEvenWhenVisible(){
        assertEquals(Offscreen.ABSENT,offscreen(false,null));assertEquals(Offscreen.FALSE,offscreen(true,Boolean.FALSE));
        assertTrue(visibleProjection(true,Offscreen.ABSENT));assertTrue(visibleProjection(true,Offscreen.FALSE));
        assertFalse(visibleProjection(false,Offscreen.FALSE));assertFalse(visibleProjection(true,offscreen(true,Boolean.TRUE)));
        for(Object malformed:new Object[]{null,"false",0})
            assertFalse(visibleProjection(true,offscreen(true,malformed)));
    }
    @Test public void advertisedButMissingChildCannotAuthorizeFullTree(){
        assertTrue(completeChildren(0,0));assertTrue(completeChildren(2,2));
        assertFalse(completeChildren(1,0));assertFalse(completeChildren(3,2));
        assertFalse(completeChildren(1,2));assertFalse(completeChildren(-1,-1));
    }
    @Test public void staleIdentityWindowNativeTargetAndDeadlineNeverInvokeAction(){
        java.util.concurrent.atomic.AtomicInteger calls=new java.util.concurrent.atomic.AtomicInteger();
        for(int i=0;i<6;i++){
            boolean[] g={true,true,true,true,true,true};g[i]=false;
            assertEquals(Attempt.REFUSED,attempt(g[0],g[1],g[2],g[3],g[4],g[5],()->{calls.incrementAndGet();return true;}));
        }
        assertEquals(0,calls.get());
    }
    @Test public void falseOrThrowingAxActionIsTerminalExactlyOnce(){
        java.util.concurrent.atomic.AtomicInteger calls=new java.util.concurrent.atomic.AtomicInteger();
        assertEquals(Attempt.REJECTED,attempt(true,true,true,true,true,true,()->{calls.incrementAndGet();return false;}));
        assertEquals(1,calls.get());
        assertEquals(Attempt.REJECTED,attempt(true,true,true,true,true,true,()->{calls.incrementAndGet();throw new IllegalStateException();}));
        assertEquals(2,calls.get());
        assertEquals(Attempt.ACCEPTED,attempt(true,true,true,true,true,true,()->{calls.incrementAndGet();return true;}));
        assertEquals(3,calls.get());
    }
}
