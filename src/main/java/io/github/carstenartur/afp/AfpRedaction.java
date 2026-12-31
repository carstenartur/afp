// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static io.github.carstenartur.afp.AfpRgb.field;
import io.github.carstenartur.document.desktop.PageComparison.Box;
import io.github.carstenartur.document.desktop.PrintRaster;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

/** Raster-only derivatives. The caller must identify all sensitive regions, including barcodes.
 * Visible pixels outside the boxes remain readable. No source fields or print controls are copied. */
public final class AfpRedaction {
    private AfpRedaction() {}

    /** One-based pages, 1..32 nonempty pixel boxes on every page, measured from the top left.
     * Output geometry rounds to the nearest pixel at the requested resolution. */
    public static AfpWriter.Receipt write(Path input,Path output,AfpPageReader reader,AfpResourceLibrary library,
                                         int dpi,Map<Integer,List<Box>> masks) throws IOException {
        if (dpi<1 || dpi>1200 || masks==null || masks.isEmpty() || masks.size()>1000)
            throw new IOException("Invalid resolution or redaction plan");
        var plan=new ArrayList<List<Box>>();
        for (int n=1;n<=masks.size();n++) {
            var boxes=masks.get(n);
            if (boxes==null || boxes.isEmpty() || boxes.size()>32 || boxes.stream().anyMatch(Objects::isNull))
                throw new IOException("Expected 1..32 masks for page "+n);
            plan.add(List.copyOf(boxes));
        }
        byte[] source;
        try (var in=AfpGroups.open(input)) {
            AfpScanner.scan(in,AfpScanner.Mode.STRICT,e->{},warning->{});
            source=in.getMessageDigest().digest();
        }
        var expected=new ArrayList<Proof>();
        return AfpWriter.publish(output,writer->{
            var raster=new PrintRaster.Session();
            field(writer,0xd3a8a8,HexFormat.of().parseHex("d9c5c4c1c3e3c5c40000")); // REDACTED
            long[] remaining={AfpRgb.MAX_PIXELS};
            try (var in=AfpGroups.open(input)) {
                reader.source(in,library,0).emit(page->{
                    if (expected.size()>=plan.size()) throw new IOException("Missing masks for a source page");
                    int w=PrintRaster.pixels(page.width(),dpi), h=PrintRaster.pixels(page.height(),dpi);
                    if ((remaining[0]-=(long)w*h)<0) throw new IOException("Redaction pixel limit");
                    field(writer,0xd3a8af);
                    field(writer,0xd3a8c9);
                    field(writer,0xd3a6af,AfpRgb.geometry(w,h,dpi));
                    field(writer,0xd3a9c9);
                    var digest=AfpGroups.sha256();
                    AfpRgb.image(writer,page,dpi,plan.get(expected.size()),raster,digest);
                    expected.add(new Proof(w,h,digest.digest()));
                    field(writer,0xd3a9af);
                });
                AfpResources.check(in,source);
            }
            if (expected.size()!=plan.size()) throw new IOException("Masks refer to a missing page");
            field(writer,0xd3a9a8);
        },staged->verify(staged,dpi,expected));
    }

    private record Proof(int width,int height,byte[] pixels) {}

    /** Decode and paint the staged file independently, including image placement and clipping. */
    private static void verify(Path output,int dpi,List<Proof> expected) throws IOException {
        AfpResources.validate(output);
        var raster=new PrintRaster.Session();
        var pages=expected.iterator();
        try (var in=new BufferedInputStream(Files.newInputStream(output))) {
            new AfpPageReader().source(in).emit(page->{
                if (!pages.hasNext()) throw new IOException("Extra output page");
                var proof=pages.next();
                int w=proof.width,h=proof.height;
                if (PrintRaster.pixels(page.width(),dpi)!=w || PrintRaster.pixels(page.height(),dpi)!=h)
                    throw new IOException("Output page geometry changed");
                var digest=AfpGroups.sha256();
                byte[] line=new byte[3*w];
                raster.read(page,w,h,Math.min(h,128),(top,rows,pixels)->{
                    for(int row=0;row<rows;row++) {
                        for(int x=0;x<w;x++) {
                            int color=pixels[row*w+x];
                            line[3*x]=(byte)(color>>>16);
                            line[3*x+1]=(byte)(color>>>8);
                            line[3*x+2]=(byte)color;
                        }
                        digest.update(line);
                    }
                });
                if (!MessageDigest.isEqual(proof.pixels,digest.digest()))
                    throw new IOException("Redacted page pixels changed during replay");
            });
        }
        if (pages.hasNext()) throw new IOException("Missing output page");
    }
}
