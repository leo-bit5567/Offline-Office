package qa.officeshell.labqa;

import java.util.*;
import static qa.officeshell.labqa.QaTrace.Reason.*;
import static qa.officeshell.labqa.QaSemanticPolicy.Role;

/** Exact visible WebView controls; actual native target and AX identity checks
 * are enforced by QaSemanticAx on every observation and single action. */
final class QaSemanticWeb {
    private final QaSemanticAx ax;
    QaSemanticWeb(QaSemanticAx ax){this.ax=ax;}
    private record Request(Role role,String label,String value){}
    private static boolean exact(String expected,String a,String b){return expected.equals(a)||expected.equals(b);}
    private static QaSemanticPolicy.Box box(android.graphics.Rect r){return new QaSemanticPolicy.Box(r.left,r.top,r.right,r.bottom);}
    private static QaTrace.Reason reason(QaSemanticPolicy.State s){
        return switch(s){
            case ABSENT -> SEMANTIC_CONTROL_ABSENT;
            case AMBIGUOUS -> SEMANTIC_CONTROL_AMBIGUOUS;
            case GEOMETRY -> SEMANTIC_CONTROL_GEOMETRY;
            case DISABLED -> SEMANTIC_CONTROL_DISABLED;
            case ACTION_UNAVAILABLE -> SEMANTIC_ACTION_UNAVAILABLE;
            case WRONG_VALUE -> SEMANTIC_VALUE_MISMATCH;
            case READY -> SEMANTIC_AX_UNAVAILABLE;
        };
    }
    private QaSemanticAx.Choice select(QaSemanticAx.Tree t,Request[] requests,boolean action){
        if(t.web==null||!t.visible(t.web))return QaSemanticAx.Choice.no(SEMANTIC_AX_UNAVAILABLE);
        List<QaSemanticAx.Node> selected=new ArrayList<>();List<QaSemanticPolicy.Fact> joint=new ArrayList<>();
        for(Request req:requests){
            List<QaSemanticPolicy.Fact> facts=new ArrayList<>();List<QaSemanticAx.Node> hits=new ArrayList<>();
            for(QaSemanticAx.Node n:t.nodes){
                if(!n.under(t.web))continue;
                boolean button=req.role==Role.BUTTON&&"android.widget.Button".equals(n.cls)&&exact(req.label,n.text,n.desc);
                if(button&&"Replace".equals(req.label)&&!QaSemanticPolicy.singleReplaceLabel(n.text,n.desc))
                    return QaSemanticAx.Choice.no(SEMANTIC_CONTROL_AMBIGUOUS);
                boolean field=req.role==Role.FIELD&&"android.widget.EditText".equals(n.cls)&&n.editable&&
                    (exact(req.label,n.desc,n.hint)||(n.hintShown&&req.label.equals(n.text)));
                if(field&&exact("Find".equals(req.label)?"Replace with":"Find",n.desc,n.hint))
                    return QaSemanticAx.Choice.no(SEMANTIC_CONTROL_AMBIGUOUS);
                boolean stat=req.role==Role.STATIC&&("android.widget.TextView".equals(n.cls)||"android.view.View".equals(n.cls))&&req.label.equals(n.text);
                if(!button&&!field&&!stat)continue;
                String value=field?(n.hintShown?"":n.text):null;
                if(field&&n.text==null&&n.ax.getText()==null)value="";
                facts.add(new QaSemanticPolicy.Fact(req.role,req.label,value,true,t.visible(n),n.enabled,
                    button?n.actionable(false):field&&n.actionable(true),n.leaf(),box(n.box),box(t.web.box),n.window));
                hits.add(n);
            }
            QaSemanticPolicy.Choice choice=QaSemanticPolicy.select(facts,req.role,req.label,req.value);
            if(choice.state()!=QaSemanticPolicy.State.READY)return QaSemanticAx.Choice.no(reason(choice.state()));
            selected.add(hits.get(choice.index()));joint.add(facts.get(choice.index()));
        }
        if(!QaSemanticPolicy.compatible(joint))return QaSemanticAx.Choice.no(SEMANTIC_CONTROL_GEOMETRY);
        return QaSemanticAx.Choice.ok("web",selected,action?selected.get(selected.size()-1):null);
    }
    private void observe(Request[] requests,String input,boolean click){
        ax.run(QaSemanticAx.APP,t->select(t,requests,click||input!=null),click,input,SEMANTIC_AX_UNAVAILABLE);
    }
    void click(String label){observe(new Request[]{new Request(Role.BUTTON,label,null)},null,true);}
    void field(String label,String value){observe(new Request[]{new Request(Role.FIELD,label,value)},null,false);}
    void enter(String label,String expectedOld,String value){
        observe(new Request[]{new Request(Role.FIELD,label,expectedOld)},value,false);
        field(label,value);
    }
    void replaceOnce(String target,String replacement){
        observe(new Request[]{new Request(Role.FIELD,"Find",target),
            new Request(Role.FIELD,"Replace with",replacement),new Request(Role.STATIC,"1 / 1",null),
            new Request(Role.BUTTON,"Replace",null)},null,true);
    }
    void visibleText(String exact){observe(new Request[]{new Request(Role.STATIC,exact,null)},null,false);}
}
