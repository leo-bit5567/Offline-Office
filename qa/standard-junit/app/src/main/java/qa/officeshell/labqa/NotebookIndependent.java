package qa.officeshell.labqa;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.CRC32;

/** Independent bounded ONB1 verifier; no production codec or reflected editor access. */
public final class NotebookIndependent {
    public static final int CAP=16*1024*1024;
    public static final class Point {
        public final float x,y,pressure;
        Point(float x,float y,float p){this.x=x;this.y=y;this.pressure=p;}
    }
    public static final class Stroke {
        public final int color;public final float width;public final List<Point> points;
        Stroke(int c,float w,List<Point> p){color=c;width=w;points=p;}
    }
    public static final class Page {
        public final String note;public final List<Stroke> strokes;
        Page(String n,List<Stroke> s){note=n;strokes=s;}
    }
    public static final class Book {
        public final String title;public final List<Page> pages;
        Book(String t,List<Page> p){title=t;pages=p;}
    }
    private static void need(boolean b,String why)throws IOException{if(!b)throw new IOException(why);}
    public static byte[] read(InputStream in)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[8192];
        for(int n;(n=in.read(buf))!=-1;){need(n>0&&out.size()<=CAP-n,"Notebook input bound");out.write(buf,0,n);}return out.toByteArray();
    }
    private static String text(DataInputStream in,int max)throws IOException{
        int n=in.readInt();need(n>=0&&n<=max&&n<=in.available(),"Invalid text length");
        byte[] raw=new byte[n];in.readFully(raw);return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(raw)).toString();
    }
    private static float unit(DataInputStream in)throws IOException{
        float f=in.readFloat();need(Float.isFinite(f)&&f>=0&&f<=1,"Invalid vector coordinate/pressure");return f;
    }
    public static Book decode(byte[] bytes)throws IOException{
        need(bytes.length>=16&&bytes.length<=CAP,"Invalid ONB size");
        CRC32 crc=new CRC32();crc.update(bytes,0,bytes.length-4);
        need((int)crc.getValue()==ByteBuffer.wrap(bytes,bytes.length-4,4).getInt(),"CRC mismatch");
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes,0,bytes.length-4))){
            need(in.readInt()==0x4f4e4231,"Not ONB1");
            String title=text(in,1024);int np=in.readInt(),nstrokes=0,npoints=0;
            need(np>=1&&np<=100,"Invalid page count");
            List<Page> pages=new ArrayList<>();
            for(int i=0;i<np;i++){
                String note=text(in,65536);int ns=in.readInt();
                need(ns>=0&&ns<=25000-nstrokes,"Invalid stroke count");nstrokes+=ns;
                List<Stroke> strokes=new ArrayList<>();
                for(int j=0;j<ns;j++){
                    int color=in.readInt();float width=in.readFloat();int n=in.readInt();
                    need(Float.isFinite(width)&&width>=.0005f&&width<=.1f,"Invalid ink width");
                    need(n>=1&&n<=20000&&n<=500000-npoints&&n<=in.available()/12,"Invalid point count");npoints+=n;
                    List<Point> points=new ArrayList<>();
                    for(int k=0;k<n;k++)points.add(new Point(unit(in),unit(in),unit(in)));
                    strokes.add(new Stroke(color,width,points));
                }pages.add(new Page(note,strokes));
            }
            need(in.available()==0,"Trailing bytes");
            return new Book(title,pages);
        }
    }
}
