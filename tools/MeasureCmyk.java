package io.github.carstenartur.afp;

import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.afp.render.SvgWriter;
import io.github.carstenartur.document.svg.Png;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;

/** Local allocation check for a million-pixel CMYK tile and a streaming SVG sink. */
class MeasureCmyk {
    public static void main(String[] args) throws Exception {
        var stats=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
        var profile=new IccCmykTransform(Files.readAllBytes(Path.of(args[0])));
        int n=1000;
        var planes=new byte[4][n*n];
        var random=new Random(42);
        for (var plane:planes) random.nextBytes(plane);
        var hash=MessageDigest.getInstance("SHA-256");
        for (int pass=0;pass<2;pass++) {
            long start=stats.getCurrentThreadAllocatedBytes();
            var rgb=profile.convert(planes,n,n);
            long color=stats.getCurrentThreadAllocatedBytes()-start;
            var image=new PageModel.Image(0,0,n,n,n,n,rgb);
            var page=new PageModel(n,n,List.of(image));
            var stream=new DigestOutputStream(OutputStream.nullOutputStream(),hash);
            var writer=new OutputStreamWriter(stream,StandardCharsets.UTF_8);
            start=stats.getCurrentThreadAllocatedBytes();
            new SvgWriter(writer,img->Png.encode(n,n,img::pixel)).render(page);
            writer.flush();
            long svg=stats.getCurrentThreadAllocatedBytes()-start;
            System.out.printf("pass=%d iccBytes=%d svgBytes=%d sha256=%s%n",
                    pass,color,svg,HexFormat.of().formatHex(hash.digest()));
        }
    }
}
