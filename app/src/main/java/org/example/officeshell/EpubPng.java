package org.example.officeshell;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.zip.DeflaterOutputStream;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Locale;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/** Narrow offline PNG authoring/preview scope: RGB/RGBA8, no interlace or ancillary data. */
final class EpubPng {
    static final int ENCODED_CAP=2*1024*1024, SIDE_CAP=1024, PIXEL_CAP=1024*1024;
    private static final byte[] SIGNATURE={(byte)137,80,78,71,13,10,26,10};
    final int width,height,channels;
    private final byte[] pixels;
    private EpubPng(int width,int height,int channels,byte[] pixels){this.width=width;this.height=height;this.channels=channels;this.pixels=pixels;}
    static void need(boolean good){if(!good)throw new IllegalArgumentException("Unsupported or malformed bounded PNG");}
    static String sha(byte[] data)throws Exception {
        StringBuilder out=new StringBuilder();for(byte b:MessageDigest.getInstance("SHA-256").digest(data))out.append(String.format(Locale.ROOT,"%02x",b&255));return out.toString();
    }
    boolean sameGeometry(EpubPng other){return width==other.width&&height==other.height&&channels==other.channels;}
    boolean samePixels(EpubPng other){return sameGeometry(other)&&Arrays.equals(pixels,other.pixels);}
    /** A PDF DeviceRGB image cannot carry transparency; require an opaque source. */
    byte[] opaqueRgb() {
        if(channels==3)return pixels.clone();
        byte[] rgb=new byte[width*height*3];
        for(int i=0,j=0;i<pixels.length;i+=4,j+=3){
            need((pixels[i+3]&255)==255);System.arraycopy(pixels,i,rgb,j,3);
        }
        return rgb;
    }
    static EpubPng decode(byte[] png) {
        need(png!=null&&png.length>=45&&png.length<=ENCODED_CAP);
        for(int i=0;i<8;i++)need(png[i]==SIGNATURE[i]);
        ByteBuffer in=ByteBuffer.wrap(png);in.position(8);
        ByteArrayOutputStream compressed=new ByteArrayOutputStream();
        int width=0,height=0,channels=0,chunks=0;boolean header=false,data=false,end=false;
        while(in.hasRemaining()){
            need(++chunks<=128&&in.remaining()>=12);long size=Integer.toUnsignedLong(in.getInt());
            need(size<=in.remaining()-8&&size<=ENCODED_CAP);int type=in.getInt(),start=in.position(),n=(int)size;
            CRC32 crc=new CRC32();crc.update(png,start-4,4+n);in.position(start+n);
            need(Integer.toUnsignedLong(in.getInt())==crc.getValue());
            if(type==0x49484452){ // IHDR
                need(!header&&chunks==1&&n==13);ByteBuffer h=ByteBuffer.wrap(png,start,n);
                width=h.getInt();height=h.getInt();int depth=h.get()&255,color=h.get()&255;
                need(width>0&&height>0&&width<=SIDE_CAP&&height<=SIDE_CAP&&(long)width*height<=PIXEL_CAP);
                need(depth==8&&(color==2||color==6)&&h.get()==0&&h.get()==0&&h.get()==0);channels=color==2?3:4;header=true;
            }else if(type==0x49444154){ // IDAT; contiguous and bounded
                need(header&&!end&&n>0&&compressed.size()<=ENCODED_CAP-n);compressed.write(png,start,n);data=true;
            }else if(type==0x49454e44){ // IEND
                need(header&&data&&!end&&n==0&&!in.hasRemaining());end=true;
            }else need(false); // metadata, palettes, animation, unknown chunks are out of scope
        }
        need(header&&data&&end);
        int row=width*channels,expected=(row+1)*height;byte[] filtered=new byte[expected],extra=new byte[1];
        Inflater inflater=new Inflater();
        try {
            inflater.setInput(compressed.toByteArray());int offset=0;
            while(offset<expected){int n=inflater.inflate(filtered,offset,expected-offset);need(n>0);offset+=n;}
            // Require one exact zlib stream, valid checksum and no extra decoded/encoded data.
            if(!inflater.finished())need(inflater.inflate(extra)==0&&inflater.finished());
            need(inflater.finished()&&!inflater.needsDictionary()&&inflater.getRemaining()==0);
        }catch(DataFormatException malformed){throw new IllegalArgumentException("Unsupported or malformed bounded PNG",malformed);}
        finally{inflater.end();}
        byte[] pixels=new byte[row*height];
        for(int y=0;y<height;y++){
            int f=filtered[y*(row+1)]&255;need(f<=4);
            for(int x=0;x<row;x++){
                int a=x<channels?0:pixels[y*row+x-channels]&255,b=y==0?0:pixels[(y-1)*row+x]&255,c=y==0||x<channels?0:pixels[(y-1)*row+x-channels]&255;
                int prediction=f==0?0:f==1?a:f==2?b:f==3?(a+b)/2:paeth(a,b,c);
                pixels[y*row+x]=(byte)((filtered[y*(row+1)+1+x]&255)+prediction);
            }
        }
        return new EpubPng(width,height,channels,pixels);
    }
    /** Encode Android-decoded ARGB pixels as a strict RGB/RGBA PNG. No metadata or external references. */
    static byte[] encodeArgb(int width,int height,int channels,int[] argb)throws IOException {
        need(width>0&&height>0&&width<=SIDE_CAP&&height<=SIDE_CAP&&(long)width*height<=PIXEL_CAP&&(channels==3||channels==4)&&argb.length==width*height);
        ByteArrayOutputStream compressed=new ByteArrayOutputStream();byte[] row=new byte[width*channels];
        try(DeflaterOutputStream def=new DeflaterOutputStream(compressed)){
            for(int y=0;y<height;y++){
                for(int x=0;x<width;x++){
                    int p=argb[y*width+x],alpha=p>>>24,r=(p>>>16)&255,g=(p>>>8)&255,b=p&255;
                    if(channels==3){r=(r*alpha+255*(255-alpha)+127)/255;g=(g*alpha+255*(255-alpha)+127)/255;b=(b*alpha+255*(255-alpha)+127)/255;}
                    int i=x*channels;row[i]=(byte)r;row[i+1]=(byte)g;row[i+2]=(byte)b;if(channels==4)row[i+3]=(byte)alpha;
                }
                // Sub filtering improves regular image compression without a large scratch buffer.
                for(int i=row.length-1;i>=channels;i--)row[i]=(byte)(row[i]-row[i-channels]);
                def.write(1);def.write(row);need(compressed.size()<=ENCODED_CAP);
            }
        }
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();DataOutputStream out=new DataOutputStream(bytes);out.write(SIGNATURE);
        ByteBuffer header=ByteBuffer.allocate(13).putInt(width).putInt(height).put((byte)8).put((byte)(channels==3?2:6)).put((byte)0).put((byte)0).put((byte)0);
        chunk(out,0x49484452,header.array());chunk(out,0x49444154,compressed.toByteArray());chunk(out,0x49454e44,new byte[0]);
        byte[] png=bytes.toByteArray();need(png.length<=ENCODED_CAP);decode(png);return png;
    }
    private static void chunk(DataOutputStream out,int type,byte[] payload)throws IOException{
        out.writeInt(payload.length);out.writeInt(type);out.write(payload);CRC32 crc=new CRC32();crc.update(ByteBuffer.allocate(4).putInt(type).array());crc.update(payload);out.writeInt((int)crc.getValue());
    }
    private static int paeth(int a,int b,int c){
        int p=a+b-c,pa=Math.abs(p-a),pb=Math.abs(p-b),pc=Math.abs(p-c);
        return pa<=pb&&pa<=pc?a:pb<=pc?b:c;
    }
}
