package qa.officeshell.labqa;
import static qa.officeshell.labqa.QaNotebookHomePolicy.State.*;
import static qa.officeshell.labqa.QaNotebookHomePolicy.Route.*;
import static qa.officeshell.labqa.QaNotebookHomePolicy.Block.*;
/** Pure route/geometry controls; never device input. */
public final class NotebookHomePolicyHostTest {
    private static int checked;
    private static void need(boolean b){checked++;if(!b)throw new AssertionError("Notebook home policy");}
    private static QaNotebookHomePolicy.Observation obs(boolean fg,boolean stale,QaNotebookHomePolicy.State... s){
        return new QaNotebookHomePolicy.Observation(fg,stale,s[0],s[1],s[2],s[3],s[4],s[5],s[6]);
    }
    private static QaNotebookHomePolicy.Route route(QaNotebookHomePolicy.State... s){
        return QaNotebookHomePolicy.route(obs(true,false,s),false);
    }
    public static void main(String[] args){
        QaNotebookHomePolicy.State A=ABSENT,R=READY,D=QaNotebookHomePolicy.State.DISABLED;
        QaNotebookHomePolicy.State[] home={R,R,A,A,A,A,A},library={A,A,R,R,A,A,A},editor={A,A,A,A,R,R,R};
        need(route(home)==ENTER_NOTEBOOKS);need(route(library)==READY_LIBRARY);need(route(editor)==LEAVE_NOTEBOOK);
        for(QaNotebookHomePolicy.State[] valid:new QaNotebookHomePolicy.State[][]{home,library,editor}){
            need(QaNotebookHomePolicy.route(obs(false,false,valid),false)==WAIT);
            need(QaNotebookHomePolicy.route(obs(true,true,valid),false)==WAIT);
            for(int i=0;i<valid.length;i++)for(QaNotebookHomePolicy.State state:QaNotebookHomePolicy.State.values()){
                if(state==valid[i])continue;
                QaNotebookHomePolicy.State[] bad=valid.clone();bad[i]=state;
                need(route(bad)==WAIT);
            }
        }
        need(QaNotebookHomePolicy.route(obs(true,false,home),true)==WAIT);
        need(QaNotebookHomePolicy.route(obs(true,false,editor),true)==WAIT);
        need(QaNotebookHomePolicy.route(obs(true,false,library),true)==READY_LIBRARY);
        need(route(R,D,A,A,A,A,A)==WAIT);
        need(route(A,A,A,A,R,R,D)==WAIT);
        need(route(A,A,A,A,A,R,R)==WAIT);
        need(QaNotebookHomePolicy.block(obs(false,false,home))==OTHER_PACKAGE);
        need(QaNotebookHomePolicy.block(obs(true,true,home))==STALE);
        need(QaNotebookHomePolicy.block(obs(true,false,R,QaNotebookHomePolicy.State.AMBIGUOUS,A,A,A,A,A))==QaNotebookHomePolicy.Block.AMBIGUOUS);
        need(QaNotebookHomePolicy.block(obs(true,false,R,BAD_LABEL,A,A,A,A,A))==LABEL);
        need(QaNotebookHomePolicy.block(obs(true,false,R,BAD_GEOMETRY,A,A,A,A,A))==GEOMETRY);
        need(QaNotebookHomePolicy.block(obs(true,false,R,D,A,A,A,A,A))==QaNotebookHomePolicy.Block.DISABLED);
        need(QaNotebookHomePolicy.block(obs(true,false,R,A,A,A,A,A,A))==MISSING);
        need(QaNotebookHomePolicy.inside(1,2,10,20,0,0,100,100));
        need(QaNotebookHomePolicy.inside(0,0,100,100,0,0,100,100));
        for(int[] b:new int[][]{{0,0,0,2},{0,0,1,0},{-1,0,2,2},{0,-1,2,2},{0,0,101,2},{0,0,2,101},{5,5,4,8}})need(!QaNotebookHomePolicy.inside(b[0],b[1],b[2],b[3],0,0,100,100));
        for(QaNotebookHomePolicy.Route a:QaNotebookHomePolicy.Route.values())
            for(QaNotebookHomePolicy.Route b:QaNotebookHomePolicy.Route.values())
                for(boolean same:new boolean[]{false,true})for(boolean used:new boolean[]{false,true})
                    need(QaNotebookHomePolicy.sameAction(a,b,same,used)==(!used&&same&&a==b&&(a==ENTER_NOTEBOOKS||a==LEAVE_NOTEBOOK)));
        need(QaNotebookHomePolicy.terminal(obs(true,false,R,D,A,A,A,A,A),false,false).equals("NB_HOME_PRE_NAV_DISABLED"));
        need(QaNotebookHomePolicy.terminal(obs(true,false,A,A,R,D,A,A,A),true,false).equals("NB_HOME_POST_IMPORT_DISABLED"));
        need(QaNotebookHomePolicy.terminal(obs(true,false,A,A,QaNotebookHomePolicy.State.NOT_CLICKABLE,R,A,A,A),true,false).equals("NB_HOME_POST_CREATE_NOT_CLICKABLE"));
        need(QaNotebookHomePolicy.terminal(obs(true,false,R,QaNotebookHomePolicy.State.BAD_CHILD,A,A,A,A,A),false,false).equals("NB_HOME_PRE_NAV_BAD_CHILD"));
        need(QaNotebookHomePolicy.terminal(obs(true,false,home),true,false).equals("NB_HOME_POST_HOME_STILL"));
        need(QaNotebookHomePolicy.terminal(obs(true,true,home),true,false).equals("NB_HOME_POST_STALE"));
        need(QaNotebookHomePolicy.terminal(obs(false,false,home),false,false).equals("NB_HOME_PRE_FOREIGN"));
        need(QaNotebookHomePolicy.terminal(obs(true,false,home),false,true).equals("NB_HOME_PRE_FRESH_CHANGED"));
        for(int depth=-1;depth<=4;depth++)for(int bits=0;bits<64;bits++){
            boolean p=(bits&1)!=0,l=(bits&2)!=0,b=(bits&4)!=0,c=(bits&8)!=0,e=(bits&16)!=0,stop=(bits&32)!=0;
            need(QaNotebookHomePolicy.exactLabelAncestor(depth,p,l,b,c,e,stop)==
                (depth>=0&&depth<=3&&p&&l&&b&&c&&e&&!stop));
        }
        // Every possible single predicate mutation yields a registered finite
        // reason, never an arbitrary raw UI field or exception message.
        for(QaNotebookHomePolicy.State[] valid:new QaNotebookHomePolicy.State[][]{home,library,editor})
            for(int i=0;i<valid.length;i++)for(QaNotebookHomePolicy.State state:QaNotebookHomePolicy.State.values()){
                QaNotebookHomePolicy.State[] witness=valid.clone();witness[i]=state;
                for(boolean attempted:new boolean[]{false,true}){
                    String code=QaNotebookHomePolicy.terminal(obs(true,false,witness),attempted,false);
                    need(code.startsWith(attempted?"NB_HOME_POST_":"NB_HOME_PRE_"));
                    need(QaTrace.Reason.valueOf(code)!=null);
                }
            }
        // Exhaust every finite picker state; no duplicate, invalid, foreign,
        // or post-drawer missing state can authorize a click.
        for(boolean fg:new boolean[]{false,true})for(boolean used:new boolean[]{false,true})
            for(QaNotebookHomePolicy.State list:QaNotebookHomePolicy.State.values())
                for(QaNotebookHomePolicy.State root:QaNotebookHomePolicy.State.values())
                    for(QaNotebookHomePolicy.State drawer:QaNotebookHomePolicy.State.values()){
                        QaNotebookHomePolicy.PickerChoice c=QaNotebookHomePolicy.pickerChoice(fg,used,list,root,drawer);
                        need((c==QaNotebookHomePolicy.PickerChoice.ROOT)==(fg&&list==R&&root==R));
                        need((c==QaNotebookHomePolicy.PickerChoice.DRAWER)==(fg&&!used&&list==A&&drawer==R));
                        if(c!=QaNotebookHomePolicy.PickerChoice.ROOT&&c!=QaNotebookHomePolicy.PickerChoice.DRAWER)need(QaTrace.Reason.valueOf(c.name())!=null);
                    }
        for(QaNotebookHomePolicy.PickerChoice a:QaNotebookHomePolicy.PickerChoice.values())
            for(QaNotebookHomePolicy.PickerChoice b:QaNotebookHomePolicy.PickerChoice.values())
                for(boolean bounds:new boolean[]{false,true})for(boolean scope:new boolean[]{false,true})
                    need(QaNotebookHomePolicy.samePickerAction(a,b,bounds,scope)==(a==b&&bounds&&scope&&(a==QaNotebookHomePolicy.PickerChoice.ROOT||a==QaNotebookHomePolicy.PickerChoice.DRAWER)));
        System.out.println(checked+" exact notebook home policy assertions passed");
    }
}
