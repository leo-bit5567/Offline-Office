import java.nio.file.*;
import java.util.*;
import org.example.officeshell.ModernPdfEditor;
import org.example.officeshell.ModernPdfPreflight;
import org.example.officeshell.PdfContentEditor;

/** Actual Java + JNI PDFium route, using the same gate and adapter as Android. */
public final class PdfModernHost {
    private static void check(boolean b){if(!b)throw new AssertionError();}
    private static int refused;
    private static void refuse(Throw run)throws Exception{try{run.run();throw new AssertionError("expected refusal");}catch(IllegalArgumentException e){refused++;}}
    interface Throw{void run()throws Exception;}
    public static void main(String[] args)throws Exception{
        Path d=Path.of(args[0]);byte[] png=Files.readAllBytes(d.resolve("replacement.png"));
        for(String producer:List.of("repacked","embedded")){
            byte[] original=Files.readAllBytes(d.resolve(producer+".pdf")),saved=original.clone();
            check(ModernPdfPreflight.requireSafe(original)==2);
            var proof=ModernPdfEditor.inspect(original);check(proof.pageCount==2&&proof.targets.size()==4);
            var text=proof.targets.stream().filter(t->t.text.equals("Original text (sample)")).findFirst().orElseThrow();
            var image=proof.targets.stream().filter(t->t.kind==PdfContentEditor.Kind.IMAGE).findFirst().orElseThrow();
            check(image.canReplaceImage&&image.pixelWidth==16&&image.pixelHeight==10);
            var replace=new PdfContentEditor.Edit(text.id,"Changed text (safe)",70.,330.,null,null);
            var move=new PdfContentEditor.Edit(image.id,null,150.,120.,120.,80.,png);
            byte[] edited=ModernPdfEditor.stage(original,proof,List.of(replace,move));
            check(Arrays.equals(original,saved)&&ModernPdfPreflight.requireSafe(edited)==2);
            Files.write(d.resolve(producer+"-edited.pdf"),edited);
            var cold=ModernPdfEditor.inspect(edited);
            var moved=cold.targets.stream().filter(t->t.kind==PdfContentEditor.Kind.IMAGE).findFirst().orElseThrow();
            check(Math.abs(moved.x-150)<.1&&Math.abs(moved.y-120)<.1&&Math.abs(moved.width-120)<.1&&Math.abs(moved.height-80)<.1);
            var next=cold.targets.stream().filter(t->t.text.equals("Changed text (safe)")).findFirst().orElseThrow();
            Files.write(d.resolve(producer+"-reedited.pdf"),ModernPdfEditor.stage(edited,cold,List.of(new PdfContentEditor.Edit(next.id,"Reopened and edited",null,null,null,null))));
            refuse(()->ModernPdfEditor.stage(original,proof,List.of(replace,replace)));
            refuse(()->ModernPdfEditor.stage(edited,proof,List.of(replace)));
            refuse(()->ModernPdfEditor.stage(original,proof,List.of(new PdfContentEditor.Edit(image.id,null,390.,120.,120.,80.))));
            refuse(()->ModernPdfEditor.stage(original,proof,List.of(new PdfContentEditor.Edit(text.id,"مرحبا",null,null,null,null))));
            refuse(()->ModernPdfPreflight.requireSafe(Arrays.copyOf(original,original.length-20)));
        }
        System.out.println("Actual native Java/JNI: two modern producers, mixed replacement/movement/resize, cold re-edit, "+refused+" refusals passed.");
    }
}
