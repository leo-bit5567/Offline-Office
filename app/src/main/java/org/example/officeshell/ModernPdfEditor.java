package org.example.officeshell;

import org.example.officeshell.pdf.NativePdf;
import java.util.*;

/** Android model adapter for the independently preflighted native PDFium object editor. */
public final class ModernPdfEditor {
    private static void need(boolean b){if(!b)throw new IllegalArgumentException("Unsupported PDF object selection");}
    public static PdfContentEditor.Inspection inspect(byte[] source)throws Exception{
        String[] fields=NativePdf.enumerateModern(source);int pages=Integer.parseInt(fields[0]);List<PdfContentEditor.Target> targets=new ArrayList<>();
        need(pages>0&&pages<=16&&(fields.length-1)%10==0);
        for(int i=1;i<fields.length;i+=10){
            int p=Integer.parseInt(fields[i]),o=Integer.parseInt(fields[i+1]),type=Integer.parseInt(fields[i+2]);
            double x=Double.parseDouble(fields[i+3]),y=Double.parseDouble(fields[i+4]),w=Double.parseDouble(fields[i+5]),h=Double.parseDouble(fields[i+6]);
            int pw=Integer.parseInt(fields[i+7]),ph=Integer.parseInt(fields[i+8]);String text=fields[i+9];
            need(p>=0&&p<pages&&o>=0&&Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(w)&&Double.isFinite(h)&&x>=0&&y>=0&&w>0&&h>0);
            targets.add(PdfContentEditor.modernTarget(p,o,type,text,x,y,w,h,pw,ph));
        }
        need(!targets.isEmpty());return new PdfContentEditor.Inspection(NativePdf.sha256(source),targets,pages,false);
    }
    public static byte[] stage(byte[] source,PdfContentEditor.Inspection proof,List<PdfContentEditor.Edit> edits)throws Exception{
        need(proof!=null&&edits!=null&&!edits.isEmpty()&&edits.size()<=8);int n=edits.size();
        Map<String,PdfContentEditor.Target> known=new HashMap<>();for(var t:proof.targets)known.put(t.id,t);
        int[] ids=new int[n*3],dimensions=new int[n*2];float[] geometry=new float[n*4];
        String[] old=new String[n],next=new String[n];byte[][] pixels=new byte[n][];Set<String> seen=new HashSet<>();long pixelBytes=0;
        try {
            for(int i=0;i<n;i++){
                var e=edits.get(i);var t=known.get(e.id);need(t!=null&&seen.add(e.id)&&e.id.startsWith("M:"));
                String[] parts=e.id.split(":");need(parts.length==4);for(int j=0;j<3;j++)ids[i*3+j]=Integer.parseInt(parts[j+1]);
                old[i]=t.text;next[i]=e.replacement==null||old[i].equals(e.replacement)?null:e.replacement;need(t.canReplace||next[i]==null);
                geometry[4*i]=(float)(e.x==null?t.x:e.x);geometry[4*i+1]=(float)(e.y==null?t.y:e.y);geometry[4*i+2]=(float)(e.width==null?t.width:e.width);geometry[4*i+3]=(float)(e.height==null?t.height:e.height);
                byte[] png=e.imagePngCopy();if(png!=null){try{need(t.canReplaceImage);EpubPng decoded=EpubPng.decode(png);need(decoded.width==t.pixelWidth&&decoded.height==t.pixelHeight);pixels[i]=decoded.opaqueRgb();need((pixelBytes+=pixels[i].length)<=8*1024*1024);dimensions[2*i]=decoded.width;dimensions[2*i+1]=decoded.height;}finally{Arrays.fill(png,(byte)0);}}
            }
            return NativePdf.stageModern(source,proof.sourceHash,ids,geometry,old,next,pixels,dimensions);
        }finally{for(byte[] rgb:pixels)if(rgb!=null)Arrays.fill(rgb,(byte)0);}
    }
}
