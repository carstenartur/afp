package io.github.carstenartur.afp;

import java.io.*;
import java.nio.file.*;

/** Local input planes and JVM results for the browser color comparison. */
public class IccReference {
    public static void main(String[] args) throws IOException {
        if (args[0].equals("--check")) {
            compare(Files.readAllBytes(Path.of(args[1])), Path.of(args[2]));
            return;
        }
        var path=Path.of(args[0]);
        var profile=new IccCmykTransform(Files.readAllBytes(path));
        var root=Path.of(args[1]);
        Files.createDirectories(root);
        IccGrid.grid(root,profile);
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
            IccGrid.write(root.resolve(name+".rgb"),image.argb());
        }
    }

    private static void compare(byte[] rgb,Path png) throws IOException {
        var image=javax.imageio.ImageIO.read(png.toFile());
        int width=image.getWidth(),height=image.getHeight();
        if (rgb.length!=3L*width*height) throw new IOException("Image size mismatch");
        long sum=0;
        int max=0,index=0;
        for (int y=0;y<height;y++) for (int x=0;x<width;x++) {
            int pixel=image.getRGB(x,y);
            if ((pixel>>>24)!=255) throw new IOException("Unexpected alpha");
            for (int shift=16;shift>=0;shift-=8) {
                int diff=Math.abs(((pixel>>>shift)&255)-(rgb[index++]&255));
                sum+=diff;
                max=Math.max(max,diff);
            }
        }
        double mean=(double)sum/rgb.length;
        System.out.println(width+"x"+height+" mean="+mean+" max="+max);
        if (mean>=0.1 || max>3) throw new IOException("ICC difference exceeds tolerance");
    }
}
