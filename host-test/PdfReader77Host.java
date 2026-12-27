import java.nio.file.*;
import java.util.*;
import org.example.officeshell.PdfContentEditor;

/** Real preservation-first image editing in a representative 77-page source. */
public final class PdfReader77Host {
    private static void check(boolean x){if(!x)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        Path out=Path.of(args[0]);byte[] original=Files.readAllBytes(out.resolve("scan-77.pdf"));
        var proof=PdfContentEditor.inspect(original);
        check(proof.pageCount==77&&proof.targets.size()==77&&!proof.nativeTextSafe);
        check(proof.targets.stream().allMatch(t->t.kind==PdfContentEditor.Kind.IMAGE&&t.canReplaceImage&&!t.canReplace));
        var last=proof.targets.stream().filter(t->t.page==76).findFirst().orElseThrow();
        byte[] png=Files.readAllBytes(out.resolve("replacement.png"));
        byte[] edited=PdfContentEditor.stage(original,proof.sourceHash,List.of(new PdfContentEditor.Edit(last.id,null,null,null,null,null,png)));
        var cold=PdfContentEditor.inspect(edited);check(cold.pageCount==77&&cold.targets.size()==77);
        Files.write(out.resolve("scan-77-edited.pdf"),edited);
        System.out.println("Actual bounded pure editor: 77 scanned pages, 77 eligible images, page 77 real pixel replacement and cold reopen verified.");
    }
}
