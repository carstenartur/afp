// SPDX-License-Identifier: MIT
package io.github.carstenartur.ppml;

import io.github.carstenartur.afp.*;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.document.*;
import io.github.carstenartur.document.desktop.*;
import io.github.carstenartur.document.pdf.*;
import java.io.*;
import java.nio.charset.Charset;
import java.nio.file.*;
import java.security.SecureRandom;
import java.util.*;

/** Examples for local jobs. The command line never enables PostScript. */
public final class PpmlTool {
    private PpmlTool() {}
    private static final String USAGE="""
            inspect job.zip
            compare before.afp after.zip dpi
            from-afp|from-groups input.afp new.zip dpi
            from-vt input.pdf new.zip dpi
            pdf input.zip new.pdf
            pdfa input.zip new.pdf sRGB.icc
            vt input.zip new.pdf print.icc condition
            """;

    public static void main(String[] args) {
        try {
            run(args);
        } catch (IOException | RuntimeException error) {
            System.err.println("PPML: "+error.getMessage());
            System.exit(2);
        }
    }

    private static void run(String[] args) throws IOException {
        if (args.length<2) throw new IllegalArgumentException(USAGE);
        var input=Path.of(args[1]);
        if (args[0].equals("compare") && args.length==4) {
            int dpi=Integer.parseInt(args[3]);
            var report=JobComparison.compare(source(input,dpi),source(Path.of(args[2]),dpi),dpi);
            System.out.println("left,right,kind,ambiguous");
            for (var m:report.matches())
                System.out.printf(Locale.ROOT,"%d,%d,%s,%b%n",m.left(),m.right(),m.kind(),m.ambiguous());
            if (!report.identical()) System.exit(1);
            return;
        }
        if (args[0].equals("inspect") && args.length==2) {
            var job=read(input);
            System.out.printf(Locale.ROOT,"Documents %d, pages %d, sources %d, occurrence references %d%n",
                    job.documentCount(),job.pages().size(),job.uniqueSources(),job.references());
            return;
        }
        int expected=switch(args[0]) {
            case "from-afp","from-groups","from-vt","pdfa" -> 4;
            case "vt" -> 5;
            case "pdf" -> 3;
            default -> throw new IllegalArgumentException(USAGE);
        };
        if (args.length!=expected) throw new IllegalArgumentException(USAGE);
        var destination=Path.of(args[2]).toAbsolutePath();
        var temp=Files.createTempFile(destination.getParent(),".ppml-",".tmp");
        try {
            try (var output=new BufferedOutputStream(Files.newOutputStream(temp))) {
                convert(args,input,output);
            }
            Files.move(temp,destination);
        } finally { Files.deleteIfExists(temp); }
    }

    private static void convert(String[] args,Path input,OutputStream output) throws IOException {
        switch (args[0]) {
            case "from-afp","from-groups" -> {
                int dpi=Integer.parseInt(args[3]);
                if (args[0].equals("from-groups")) {
                    // Index and render the same private snapshot, even if the original file changes.
                    var snapshot=Files.createTempFile("ppml-groups-",".bin");
                    try {
                        Files.write(snapshot,bytes(input,PpmlInput.TOTAL));
                        var ends=AfpGroups.scan(snapshot).stream().map(AfpGroups.Group::lastPage).toList();
                        PpmlConversions.proof(afp(snapshot),output,dpi,ends);
                    } finally { Files.deleteIfExists(snapshot); }
                } else PpmlConversions.proof(afp(input),output,dpi,List.of());
            }
            case "from-vt" -> PpmlPdfInput.convert(bytes(input,PpmlInput.TOTAL),output,Integer.parseInt(args[3]));
            case "pdf" -> DocumentJob.run(read(input).source(),new PdfDocument(output,null),DocumentJob.Limits.DEFAULT);
            case "pdfa" -> {
                byte[] id=new byte[16];
                new SecureRandom().nextBytes(id);
                var pdf=new PdfDocument(output,null,bytes(Path.of(args[3]),16<<20),id,256L<<20);
                DocumentJob.run(read(input).source(),pdf,DocumentJob.Limits.DEFAULT);
            }
            case "vt" -> PpmlConversions.vt1(read(input),new PpmlRenderer(144,null),
                    new CmykPress(bytes(Path.of(args[3]),16<<20)),
                    new PressPdf.Settings("PPML job",args[4],0,0),output,null,256L<<20);
            default -> throw new IllegalArgumentException(USAGE);
        }
    }

    static DocumentJob.Source source(Path file,int dpi) throws IOException {
        String name=file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".afp")) return afp(file);
        if (name.endsWith(".pdf")) return PpmlPdfInput.source(bytes(file,PpmlInput.TOTAL),dpi);
        if (name.endsWith(".ppml") || name.endsWith(".xml") || name.endsWith(".zip"))
            return read(file).source(new PpmlRenderer(dpi,null));
        throw new IOException("Expected AFP, PPML, ZIP or PDF");
    }

    static DocumentJob.Source afp(Path path) {
        return sink->{
            var reader=new AfpPageReader(new FontResource("Monospaced",Charset.forName("IBM500"),10,Map.of()));
            try (var in=new BufferedInputStream(Files.newInputStream(path))) { reader.source(in).emit(sink); }
        };
    }

    static PpmlJob read(Path path) throws IOException {
        try (var in=Files.newInputStream(path)) { return PpmlJob.read(in); }
    }

    static byte[] bytes(Path path,int max) throws IOException {
        try (var input=Files.newInputStream(path)) {
            var bytes=input.readNBytes(max+1);
            if (bytes.length>max) throw new IOException("Input exceeds byte limit");
            return bytes;
        }
    }
}
