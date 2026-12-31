// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import io.github.carstenartur.document.Page;
import io.github.carstenartur.document.desktop.PrintRaster;
import io.github.carstenartur.document.print.SheetPlan;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** A successful comparison covers the physical selection, logical geometry and digital proof. */
public record AfpProof(int pages,int dpi,long pixels) {
    private record View(double width,double height,String raster,SheetPlan.Media media,boolean reverse,boolean paired) {}

    static AfpProof check(Path output,List<AfpReprint.Part> parts,List<StructuredField> required,
                          AfpPageReader reader,int dpi) throws IOException {
        AfpResources.validate(output);
        // Compare every byte, including invisible group notes, reserved bytes and resource data.
        var expected=new DigestOutputStream(OutputStream.nullOutputStream(),AfpGroups.sha256());
        for (var field:required) field.write(expected);
        var selected=new LinkedHashMap<AfpReprint,BitSet>();
        int pages=0;
        for (var part:parts) {
            part.emit(field -> field.write(expected));
            selected.computeIfAbsent(part.job(),ignored -> new BitSet()).set(part.firstPage(),part.lastPage()+1);
            pages+=part.lastPage()-part.firstPage()+1;
        }
        byte[] digest=expected.getMessageDigest().digest();
        try (var in=AfpGroups.open(output)) {
            in.transferTo(OutputStream.nullOutputStream());
            if (!Arrays.equals(in.getMessageDigest().digest(),digest))
                throw new IOException("Output fields differ from the requested AFP selection");
        }
        var proof=new Raster(reader,dpi);
        Map<AfpReprint,Map<Integer,View>> originals=new HashMap<>();
        for (var item:selected.entrySet()) {
            var job=item.getKey();
            originals.put(job,proof.scan(job.source,job.library,item.getValue(),job.pages()));
            job.unchanged();
        }
        var result=proof.scan(output,AfpResourceLibrary.EMPTY,null,pages);
        int page=0;
        for (var part:parts) {
            var input=originals.get(part.job());
            for (int i=part.firstPage();i<=part.lastPage();i++) {
                if (!input.get(i).equals(result.get(++page)))
                    throw new IOException("Geometry, pixels or sheet assignment changed at output page "+page);
            }
        }
        return new AfpProof(pages,dpi,proof.outputPixels);
    }

    /** Fingerprint in input order once, then look up the caller's permutation. No page is retained. */
    private static final class Raster {
        final AfpPageReader reader;
        final int dpi;
        long remaining=2_000_000_000L,outputPixels;
        Raster(AfpPageReader reader,int dpi) {
            this.reader=Objects.requireNonNull(reader);
            if (dpi<1 || dpi>1200) throw new IllegalArgumentException("Invalid proof resolution");
            this.dpi=dpi;
        }

        Map<Integer,View> scan(Path path,AfpResourceLibrary library,BitSet selected,int count) throws IOException {
            SheetPlan plan;
            try (var in=new BufferedInputStream(Files.newInputStream(path))) { plan=AfpSheetPlanner.plan(in,library); }
            if (plan.pages()!=count) throw new IOException("Different sheet and source page counts");
            var sheets=new SheetPlan.Sheet[count+1];
            for (var sheet:plan.sheets()) {
                sheets[sheet.front()]=sheet;
                if (sheet.back()!=0) sheets[sheet.back()]=sheet;
            }
            var result=new HashMap<Integer,View>();
            var session=new PrintRaster.Session();
            int[] number={0};
            try (var in=new BufferedInputStream(Files.newInputStream(path))) {
                reader.source(in,library,0).emit(page -> {
                    int n=++number[0];
                    if (n>count) throw new IOException("Unexpected rendered page");
                    if (selected!=null && !selected.get(n)) return;
                    var sheet=sheets[n];
                    var media=new SheetPlan.Media(sheet.sides(),sheet.tray(),sheet.copies());
                    var image=image(page,session,selected==null);
                    result.put(n,new View(page.width(),page.height(),image,media,sheet.back()==n,sheet.back()!=0));
                });
            }
            if (number[0]!=count) throw new IOException("Rendered page missing");
            return result;
        }

        private String image(Page page,PrintRaster.Session session,boolean output) throws IOException {
            int w=PrintRaster.pixels(page.width(),dpi), h=PrintRaster.pixels(page.height(),dpi);
            long area=(long)w*h;
            if ((remaining-=area)<0) throw new IOException("Reprint proof pixel budget exhausted");
            if (output) outputPixels+=area;
            var digest=AfpGroups.sha256();
            byte[] line=new byte[w*4];
            var bytes=java.nio.ByteBuffer.wrap(line).asIntBuffer();
            session.read(page,w,h,Math.min(h,128),(y,rows,data) -> {
                for (int row=0;row<rows;row++) {
                    bytes.put(0,data,row*w,w);
                    digest.update(line);
                }
            });
            return HexFormat.of().formatHex(digest.digest());
        }
    }
}
