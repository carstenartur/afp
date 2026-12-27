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
}
