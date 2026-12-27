package io.github.carstenartur.afp;

import java.io.*;
import java.nio.file.*;

/** Local input planes and JVM results for the browser color comparison. */
public class IccReference {
    public static void main(String[] args) throws IOException {
        var path=Path.of(args[0]);
        var profile=new IccCmykTransform(Files.readAllBytes(path));
        var root=Path.of(args[1]);
        Files.createDirectories(root);
        byte[][] planes=new byte[4][83521];
        for (int i=0;i<83521;i++) {
            int value=i;
            for (int j=0;j<4;j++) {
                planes[j][i]=(byte)((value%17*255+8)/16);
                value/=17;
            }
        }
        reference(root,"grid",profile,planes,289,289);
        for (int i=2;i<args.length;i++) {
            String name="image"+(i-2);
            var decoder=new IocaImageReader(16_000_000,true);
            decoder.cmyk(profile);
            var reader=new ImageObjectReader(new io.github.carstenartur.afp.model.DocumentBudget(16_000_000,32_000_000),decoder);
            try (var stream=Files.newInputStream(Path.of(args[i]))) {
                for (StructuredField f;(f=StructuredField.read(stream))!=null;) {
                    if (f.identifier()!=0xd3a8fb && f.identifier()!=0xd3a9fb) reader.field(f);
                }
            }
            var image=reader.finish();
            write(root.resolve(name+".rgb"),image.argb());
        }
    }

    private static void write(Path path,int[] pixels) throws IOException {
        try (var out=new BufferedOutputStream(Files.newOutputStream(path))) {
            for (var pixel:pixels) {
                out.write(pixel>>16);
                out.write(pixel>>8);
                out.write(pixel);
            }
        }
    }

    private static int[] reference(Path root,String name,CmykTransform profile,byte[][] planes,int width,int height) throws IOException {
        try (var out=new BufferedOutputStream(Files.newOutputStream(root.resolve(name+".cmyk")))) {
            for (int i=0;i<width*height;i++) for (byte[] plane:planes) out.write(plane[i]);
        }
        var pixels=profile.convert(planes,width,height);
        write(root.resolve(name+".rgb"),pixels);
        return pixels;
    }
}
