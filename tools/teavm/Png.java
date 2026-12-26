import io.github.carstenartur.afp.render.PageModel;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/** RGBA PNG for IOCA pixels and transparent FOCA masks. Stored DEFLATE blocks avoid a desktop codec dependency. */
final class Png {
    private static void integer(ByteArrayOutputStream out,int n) {
        out.write(n>>>24); out.write(n>>>16); out.write(n>>>8); out.write(n);
    }
    private static void chunk(ByteArrayOutputStream out,String type,byte[] data) {
        integer(out,data.length);
        int crc=-1;
        for (byte[] bytes:new byte[][]{type.getBytes(StandardCharsets.US_ASCII),data}) {
            out.write(bytes,0,bytes.length);
            for (byte b:bytes) {
                crc^=b&255;
                for (int i=0;i<8;i++) crc=(crc>>>1)^((crc&1)==0?0:0xedb88320);
            }
        }
        integer(out,~crc);
    }

    static byte[] encode(PageModel.Image image) {
        var out=new ByteArrayOutputStream();
        integer(out,0x89504e47);
        integer(out,0x0d0a1a0a);
        var header=new ByteArrayOutputStream();
        integer(header,image.pixelWidth());
        integer(header,image.pixelHeight());
        header.write(8);
        integer(header,0x06000000);
        chunk(out,"IHDR",header.toByteArray());
        var stream=new ByteArrayOutputStream();
        stream.write(0x78);
        stream.write(1);
        int[] pixels=image.argb();
        int a=1,b=0,stride=1+4*image.pixelWidth(),length=stride*image.pixelHeight();
        for (int i=0;i<length;i++) {
            if (i%65535==0) {
                int n=Math.min(65535,length-i);
                stream.write(i+n==length?1:0);
                stream.write(n); stream.write(n>>>8);
                stream.write(~n); stream.write(~n>>>8);
            }
            int col=i%stride-1;
            int value=col<0?0:(pixels[(i/stride)*image.pixelWidth()+col/4]>>>(col%4==3?24:16-8*(col%4)))&255;
            stream.write(value);
            a=(a+value)%65521;
            b=(b+a)%65521;
        }
        integer(stream,b<<16|a);
        chunk(out,"IDAT",stream.toByteArray());
        chunk(out,"IEND",new byte[0]);
        return out.toByteArray();
    }
}
