import java.nio.file.*;
import java.util.*;
import org.example.officeshell.PdfContentEditor;

/** Actual source editor host entry, not an independently reimplemented editing algorithm. */
public final class PdfContentEditorHost {
    private static void check(boolean c){if(!c)throw new AssertionError();}
    private static int refused;
    private static void refuse(Runnable run){try{run.run();throw new AssertionError("expected refusal");}catch(IllegalArgumentException expected){refused++;}}
    public static void main(String[] a)throws Exception {
        Path dir=Path.of(a[0]);
        byte[] original=Files.readAllBytes(dir.resolve("original.pdf")), baseline=original.clone();
        byte[] png=Files.readAllBytes(dir.resolve("replacement.png")), wrong=Files.readAllBytes(dir.resolve("wrong.png")), alpha=Files.readAllBytes(dir.resolve("alpha.png"));
        var inspect=PdfContentEditor.inspect(original);check(inspect.pageCount==2&&inspect.targets.size()==4&&!inspect.nativeTextSafe);
        var text=inspect.targets.stream().filter(t->t.text.equals("Original text (sample)")).findFirst().orElseThrow();
        var image=inspect.targets.stream().filter(t->t.kind==PdfContentEditor.Kind.IMAGE).findFirst().orElseThrow();
        check(text.canReplace&&text.canMove&&image.canResize&&image.canReplaceImage&&image.pixelWidth==16&&image.pixelHeight==10);
        var replace=new PdfContentEditor.Edit(text.id,"Changed text (safe)",70.,330.,null,null);
        var move=new PdfContentEditor.Edit(image.id,null,150.,120.,120.,80.,png);
        byte[] result=PdfContentEditor.stage(original,inspect.sourceHash,List.of(replace,move));
        check(Arrays.equals(baseline,original));Files.write(dir.resolve("edited.pdf"),result);
        var cold=PdfContentEditor.inspect(result);check(cold.targets.size()==4&&!cold.nativeTextSafe);
        var next=cold.targets.stream().filter(t->t.text.equals("Changed text (safe)")).findFirst().orElseThrow();
        byte[] reedited=PdfContentEditor.stage(result,cold.sourceHash,List.of(new PdfContentEditor.Edit(next.id,"Reopened and edited",null,null,null,null)));
        Files.write(dir.resolve("reedited.pdf"),reedited);
        refuse(()->PdfContentEditor.stage(original,"stale",List.of(replace)));
        refuse(()->PdfContentEditor.stage(original,inspect.sourceHash,List.of(replace,replace)));
        refuse(()->PdfContentEditor.stage(original,inspect.sourceHash,List.of(new PdfContentEditor.Edit(text.id,"مرحبا",null,null,null,null))));
        refuse(()->PdfContentEditor.stage(original,inspect.sourceHash,List.of(new PdfContentEditor.Edit(image.id,null,390.,120.,120.,80.))));
        refuse(()->PdfContentEditor.stage(original,inspect.sourceHash,List.of(new PdfContentEditor.Edit(image.id,null,null,null,null,null,wrong))));
        refuse(()->PdfContentEditor.stage(original,inspect.sourceHash,List.of(new PdfContentEditor.Edit(image.id,null,null,null,null,null,alpha))));
        refuse(()->PdfContentEditor.stage(original,inspect.sourceHash,List.of(new PdfContentEditor.Edit(text.id,null,null,null,null,null))));
        var shared=PdfContentEditor.inspect(Files.readAllBytes(dir.resolve("shared.pdf")));
        check(shared.targets.stream().filter(t->t.kind==PdfContentEditor.Kind.IMAGE).count()==2);
        check(shared.targets.stream().filter(t->t.kind==PdfContentEditor.Kind.IMAGE).noneMatch(t->t.canReplaceImage));
        var rotated=PdfContentEditor.inspect(Files.readAllBytes(dir.resolve("rotated.pdf")));
        check(rotated.targets.isEmpty());
        refuse(()->PdfContentEditor.inspect(Arrays.copyOf(original,original.length-20)));
        byte[] active=Files.readAllBytes(dir.resolve("active-marker.pdf"));
        refuse(()->PdfContentEditor.inspect(active));
        var legacy=PdfContentEditor.inspect(Files.readAllBytes(dir.resolve("legacy.pdf")));
        check(legacy.nativeTextSafe);
        check(Arrays.equals(baseline,original));
        System.out.println("Actual mixed source edits, independent-copy reentry, shared/rotated restrictions, native-text compatibility and "+refused+" refusals passed.");
    }
}
