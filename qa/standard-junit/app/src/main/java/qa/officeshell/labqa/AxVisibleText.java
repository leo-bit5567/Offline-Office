package qa.officeshell.labqa;

import java.util.ArrayList;
import java.util.List;

/** Diagnostic only: a matching aggregate AX value is not proof of visible marker pixels. */
final class AxVisibleText {
    static final int MAX_TEXT=4096;
    static final class Leaf {
        final String text; final int left,top,right,bottom;
        Leaf(String text,int left,int top,int right,int bottom){
            this.text=text;this.left=left;this.top=top;this.right=right;this.bottom=bottom;
        }
    }
    static boolean sameLine(Leaf a,Leaf b) {
        if(a.right<=a.left||a.bottom<=a.top||b.right<=b.left||b.bottom<=b.top)return false;
        int overlap=Math.min(a.bottom,b.bottom)-Math.max(a.top,b.top);
        int h=Math.min(a.bottom-a.top,b.bottom-b.top);
        int gap=b.left-a.right;
        // Synthetic marker is Latin LTR. Conservative neighboring visible leaf geometry only.
        return overlap>0 && overlap*2>=h && gap>=-4 && gap<=24 && b.left>=a.left;
    }
    /** Exact spelling crosses 2-3 consecutive visible leaf nodes of the same parent/line.
     * No inference of raster visibility or actual text input; diagnostic classification only. */
    static boolean splitMarker(List<Leaf> siblings,String token) {
        for(int i=0;i<siblings.size();i++){
            Leaf a=siblings.get(i);if(a==null||a.text==null||a.text.length()>MAX_TEXT||a.text.contains(token))continue;
            String candidate=a.text;
            for(int j=i+1;j<Math.min(i+3,siblings.size());j++){
                Leaf b=siblings.get(j);
                if(b==null||b.text==null||b.text.length()>MAX_TEXT||b.text.contains(token)||!sameLine(siblings.get(j-1),b))break;
                candidate+=b.text;
                if(candidate.contains(token))return true;
            }
        }
        return false;
    }
    static final class Facts {
        int webviews, nodes, visibleText, visibleEditable, descriptions;
        boolean visibleLeafText, visibleAggregateText, visibleSplit, descriptionMarker, offscreenMarker, wrongPackageMarker;
        void observe(boolean ours,boolean visibleNode,boolean editable,boolean scrollable,boolean hasChildren,String text,String desc,String token){
            if(visibleNode&&ours&&text!=null&&!text.isEmpty())visibleText++;
            if(visibleNode&&ours&&editable)visibleEditable++;
            if(visibleNode&&ours&&desc!=null&&!desc.isEmpty())descriptions++;
            if(text!=null&&text.contains(token)){
                if(!ours)wrongPackageMarker=true;
                else if(!visibleNode)offscreenMarker=true;
                else if(editable||scrollable||hasChildren)visibleAggregateText=true;
                else visibleLeafText=true;
            }
            if(visibleNode&&ours&&desc!=null&&desc.contains(token))descriptionMarker=true;
        }
        String markerKind(){
            if(visibleLeafText)return "VISIBLE_LEAF_TEXT";
            if(visibleSplit)return "VISIBLE_SPLIT_TEXT";
            if(visibleAggregateText)return "VISIBLE_AGGREGATE_TEXT";
            if(offscreenMarker)return "OFFSCREEN_TEXT";
            if(wrongPackageMarker)return "WRONG_PACKAGE_TEXT";
            if(descriptionMarker)return "DESCRIPTION_ONLY";
            return visibleText>0?"OTHER_VISIBLE_TEXT":"NONE";
        }
    }
}
