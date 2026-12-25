package qa.officeshell.labqa;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

/** Host fake action policy tests. No Android, screenshots, document, or real navigation. */
public final class QaTargetRevealPolicyTest {
    private static int checks;
    private static final QaTargetRevealPolicy.Target TRUE=QaTargetRevealPolicy.Target.LEAF_OFFSCREEN_TRUE;
    private static QaTargetRevealPolicy.Probe probe(int webs,int matches,boolean complete,boolean duplicate,boolean foreign,
        boolean exact,boolean visible,QaTargetRevealPolicy.Target offscreen,boolean action){
        return new QaTargetRevealPolicy.Probe(webs,matches,complete,duplicate,foreign,exact,visible,offscreen,action);
    }
    private static QaTargetRevealPolicy.Probe good(){return probe(1,1,true,false,false,true,true,TRUE,true);}
    private static void equal(Object expected,Object actual){checks++;if(!expected.equals(actual))throw new AssertionError("Unexpected fixed policy result");}
    private static void code(QaTargetRevealPolicy.Code expected,QaTargetRevealPolicy.Probe first,QaTargetRevealPolicy.Probe next,
        boolean same,boolean window,boolean profile,boolean clear,boolean time,boolean actionResult,int calls){
        AtomicInteger n=new AtomicInteger();BooleanSupplier action=()->{n.incrementAndGet();return actionResult;};
        QaTargetRevealPolicy.Result result=QaTargetRevealPolicy.request(first,next,same,window,profile,clear,time,action);
        equal(expected,result.code);equal(calls,n.get());
    }
    private static void refuse(QaTargetRevealPolicy.Probe bad){
        code(QaTargetRevealPolicy.Code.TARGET_REFUSED,bad,good(),true,true,true,true,true,true,0);
        code(QaTargetRevealPolicy.Code.TARGET_REFUSED,good(),bad,true,true,true,true,true,true,0);
    }
    public static void main(String[] args){
        QaTargetRevealPolicy.Probe g=good();
        code(QaTargetRevealPolicy.Code.REQUESTED,g,g,true,true,true,true,true,true,1);
        // False/no-op dispatch cannot count as visible or accepted. Only a separate
        // fresh AX+pixel locator can establish visibility even on REQUESTED=true.
        code(QaTargetRevealPolicy.Code.ACTION_REFUSED,g,g,true,true,true,true,true,false,1);
        code(QaTargetRevealPolicy.Code.CHANGED,g,g,false,true,true,true,true,true,0);
        code(QaTargetRevealPolicy.Code.WRONG_WINDOW,g,g,true,false,true,true,true,true,0);
        code(QaTargetRevealPolicy.Code.PROFILE_MISMATCH,g,g,true,true,false,true,true,true,0);
        code(QaTargetRevealPolicy.Code.WINDOW_OCCLUDED,g,g,true,true,true,false,true,true,0);
        code(QaTargetRevealPolicy.Code.TIMEOUT,g,g,true,true,true,true,false,true,0);
        QaTargetRevealPolicy.Probe noAction=probe(1,1,true,false,false,true,true,TRUE,false);
        code(QaTargetRevealPolicy.Code.NO_ACTION,noAction,g,true,true,true,true,true,true,0);
        code(QaTargetRevealPolicy.Code.NO_ACTION,g,noAction,true,true,true,true,true,true,0);
        refuse(probe(0,1,true,false,false,true,true,TRUE,true));
        refuse(probe(2,1,true,false,false,true,true,TRUE,true));
        refuse(probe(1,0,true,false,false,false,true,TRUE,true)); // aggregate-only
        refuse(probe(1,2,true,false,false,true,true,TRUE,true)); // two hidden/offscreen terminals
        refuse(probe(1,1,true,true,false,true,true,TRUE,true)); // duplicate literal inside node
        refuse(probe(1,1,false,false,false,true,true,TRUE,true)); // incomplete/limit
        refuse(probe(1,1,true,false,true,true,true,TRUE,true)); // foreign window/package
        refuse(probe(1,1,true,false,false,false,true,TRUE,true)); // wrong paragraph/role
        refuse(probe(1,1,true,false,false,true,false,TRUE,true)); // hidden
        for(QaTargetRevealPolicy.Target offscreen:new QaTargetRevealPolicy.Target[]{QaTargetRevealPolicy.Target.LEAF_OFFSCREEN_ABSENT,
            QaTargetRevealPolicy.Target.LEAF_OFFSCREEN_FALSE,QaTargetRevealPolicy.Target.LEAF_OFFSCREEN_INVALID,QaTargetRevealPolicy.Target.NOT_CHECKED})
            refuse(probe(1,1,true,false,false,true,true,offscreen,true));
        AtomicInteger calls=new AtomicInteger();QaTargetRevealPolicy.Result thrown=QaTargetRevealPolicy.request(g,g,true,true,true,true,true,()->{calls.incrementAndGet();throw new IllegalStateException("synthetic");});
        equal(QaTargetRevealPolicy.Code.ERROR,thrown.code);equal(true,thrown.unsafe());equal(1,calls.get());
        QaTargetRevealPolicy.Result requested=QaTargetRevealPolicy.request(g,g,true,true,true,true,true,()->true);
        equal(QaTargetRevealPolicy.Code.RESTORE_FAILED,QaTargetRevealPolicy.restored(requested,false).code);
        equal(true,QaTargetRevealPolicy.restored(requested,false).unsafe());
        equal(QaTargetRevealPolicy.Code.REQUESTED,QaTargetRevealPolicy.restored(requested,true).code);
        // Request=true with no-op/offscreen, missing glyph pixels, or stale missing hit cannot pass.
        equal(false,QaTargetRevealPolicy.freshExactProof(false,false,false));
        equal(false,QaTargetRevealPolicy.freshExactProof(true,false,true));
        equal(false,QaTargetRevealPolicy.freshExactProof(true,true,false));
        equal(true,QaTargetRevealPolicy.freshExactProof(true,true,true));
        equal(QaTargetRevealPolicy.Target.LEAF_OFFSCREEN_TRUE,requested.target);
        equal(false,QaTargetRevealPolicy.competingAggregate(true,2,2));
        equal(true,QaTargetRevealPolicy.competingAggregate(true,3,2));
        equal(false,QaTargetRevealPolicy.competingAggregate(false,2,0));
        refuse(probe(1,1,true,QaTargetRevealPolicy.competingAggregate(true,2,1),false,true,true,TRUE,true));
        equal(QaTargetRevealPolicy.Target.MULTIPLE,probe(1,2,true,false,false,true,true,TRUE,true).target());
        equal(QaTargetRevealPolicy.Target.NO_EXACT_LEAF,probe(1,0,true,false,false,false,true,TRUE,true).target());
        equal(QaTargetRevealPolicy.Target.LEAF_HIDDEN,probe(1,1,true,false,false,true,false,TRUE,true).target());
        System.out.println("Target reveal fake-action checks passed: "+checks);
    }
}
