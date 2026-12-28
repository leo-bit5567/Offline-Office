import org.example.officeshell.notebook.*;
import qa.officeshell.labqa.NotebookIndependent;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Host-only verification that both synthetic pages are real editable notebooks; no timing claim. */
public final class NotebookDenseFixtureCheck {
    static void need(boolean pass) { if (!pass) throw new AssertionError("Dense fixture mismatch"); }
    static int points(NotebookPage p) { return p.getStrokes().stream().mapToInt(s -> s.getPoints().size()).sum(); }

    public static void main(String[] args) throws Exception {
        for (int expected : new int[]{49_999, 50_001}) {
            byte[] bytes = Files.readAllBytes(Path.of(args[0], "dense-" + expected + ".onb"));
            Notebook b = NotebookCodec.INSTANCE.decode(bytes);
            NotebookIndependent.Book independent = NotebookIndependent.decode(bytes);
            need(b.getPages().size() == 1 && independent.pages.size() == 1);
            NotebookPage page = b.getPages().get(0);
            need(page.getStrokes().size() == 200 && independent.pages.get(0).strokes.size() == 200);
            need(points(page) == expected);
            need(independent.pages.get(0).strokes.stream().mapToInt(s -> s.points.size()).sum() == expected);
            need(java.util.Arrays.equals(NotebookCodec.INSTANCE.encode(b), bytes));
            need(page.getStrokes().get(0).getPoints().get(0).getPressure()
                    != page.getStrokes().get(0).getPoints().get(1).getPressure());
            var strokes = new ArrayList<>(page.getStrokes());
            strokes.add(new InkStroke(0xFF1264BC, 0.006f, List.of(
                new InkPoint(0.2f, 0.88f, 0.3f), new InkPoint(0.5f, 0.88f, 0.5f),
                new InkPoint(0.8f, 0.88f, 0.7f))));
            Notebook edited = new Notebook(b.getTitle(), List.of(new NotebookPage(page.getNote(), strokes, page.getPaper())));
            byte[] result = NotebookCodec.INSTANCE.encode(edited);
            Notebook reopened = NotebookCodec.INSTANCE.decode(result);
            NotebookIndependent.Book reopenedIndependent = NotebookIndependent.decode(result);
            need(reopened.equals(edited) && points(reopened.getPages().get(0)) == expected + 3);
            need(reopenedIndependent.pages.get(0).strokes.get(200).points.size() == 3);
            need(reopenedIndependent.pages.get(0).strokes.stream().mapToInt(s -> s.points.size()).sum() == expected + 3);
            System.out.println(expected + " points, added three pressure samples, exact host codec + independent reopen");
        }
    }
}
