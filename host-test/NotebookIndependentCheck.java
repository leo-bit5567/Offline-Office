import qa.officeshell.labqa.NotebookIndependent;
import org.example.officeshell.notebook.*;
import java.util.*;
import java.nio.*;
import java.util.zip.CRC32;
import java.io.*;

public final class NotebookIndependentCheck {
    static void need(boolean b){if(!b)throw new AssertionError();}
    static void reject(byte[] bytes)throws Exception{
        try{NotebookIndependent.decode(bytes);throw new AssertionError("Invalid ONB accepted");}
        catch(IOException expected){}
    }
    static void fixCrc(byte[] bytes){
        CRC32 crc=new CRC32();crc.update(bytes,0,bytes.length-4);ByteBuffer.wrap(bytes,bytes.length-4,4).putInt((int)crc.getValue());
    }
    public static void main(String[] args)throws Exception{
        Notebook original=new Notebook("Synthetic notebook",List.of(
                new NotebookPage("",List.of(new InkStroke(0xff172335,.006f,List.of(
                        new InkPoint(.20f,.40f,.5f),new InkPoint(.78f,.40f,.7f))))),
                new NotebookPage("QA page note العربية",List.of())));
        byte[] bytes=NotebookCodec.INSTANCE.encode(original);
        NotebookIndependent.Book b=NotebookIndependent.decode(bytes);
        need(b.title.equals("Synthetic notebook")&&b.pages.size()==2);
        need(b.pages.get(0).strokes.size()==1&&b.pages.get(0).strokes.get(0).points.size()==2);
        need(b.pages.get(0).strokes.get(0).points.get(1).x==.78f);
        need(b.pages.get(1).note.equals("QA page note العربية"));
        byte[] badCrc=bytes.clone();badCrc[badCrc.length-1]^=1;reject(badCrc);
        byte[] badMagic=bytes.clone();badMagic[0]=0;fixCrc(badMagic);reject(badMagic);
        byte[] badText=bytes.clone();ByteBuffer.wrap(badText,4,4).putInt(Integer.MAX_VALUE);fixCrc(badText);reject(badText);
        byte[] extra=Arrays.copyOf(bytes,bytes.length+1);fixCrc(extra);reject(extra);
        reject(new byte[16*1024*1024+1]);
        System.out.println("Independent decoder validated actual production ONB1 vector+Arabic fixture; CRC, magic, length, trailing and size negatives rejected");
    }
}
