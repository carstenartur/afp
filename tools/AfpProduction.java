// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.*;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.desktop.PageComparison;
import io.github.carstenartur.document.pdf.PdfDocument;
import io.github.carstenartur.document.print.SheetPlan;
import java.io.*;
import java.nio.charset.Charset;
import java.nio.file.*;
import java.util.*;

/** Examples for trusted, stable local jobs with a declared IBM500 text fallback. */
public final class AfpProduction {
    private AfpProduction() {}
    private static final String USAGE = """
            compare left.afp right.afp [tolerance]
            check input.afp fallback.ttf
            split|split-a input.afp new-directory fallback.ttf [--nop-profile profile.properties] [TLE:name|NOP:name ...]
            sheets input.afp
            pcl input.afp new-file.pcl 300|600 [afpTray=pclSource ...]
            """;

    public static void main(String[] args) throws IOException {
        if (args.length<2) throw new IllegalArgumentException(USAGE);
        var charset = Charset.forName("IBM500");
        var reader = new AfpPageReader(new FontResource("Monospaced",charset,10,Map.of()));
        var path = Path.of(args[1]);
        switch (args[0]) {
            case "compare" -> {
                if (args.length<3 || args.length>4) throw new IllegalArgumentException(USAGE);
                int tolerance = args.length==4 ? Integer.parseInt(args[3]) : 0;
                var report = AfpComparison.compare(path,Path.of(args[2]),reader,
                        new PageComparison.Options(96,tolerance,List.of()));
                System.out.printf(Locale.ROOT,"Pages %d / %d, changed pairs %d, changed fields %s%n",
                        report.leftPages(),report.rightPages(),report.changedPairs(),report.changedFields());
                report.pages().forEach(System.out::println);
                if (!report.identical()) System.exit(1);
            }
            case "check" -> {
                if (args.length!=3) throw new IllegalArgumentException(USAGE);
                byte[] font = font(args[2]);
                var report = AfpPreflight.check(path,reader,AfpResourceLibrary.EMPTY,
                        out -> new PdfDocument(out,font),DocumentJob.Limits.DEFAULT);
                System.out.println(report.json());
                if (!report.ready()) System.exit(1);
            }
            case "split", "split-a" -> {
                if (args.length<4) throw new IllegalArgumentException(USAGE);
                var keys = new HashSet<String>();
                var profiles = new ArrayList<NopDecoder>();
                for (int i=4; i<args.length; i++) {
                    if (args[i].equals("--nop-profile")) {
                        if (++i==args.length) throw new IllegalArgumentException(USAGE);
                        try (var in = Files.newInputStream(Path.of(args[i]))) {
                            profiles.add(NopProfile.load(in).decoder());
                        }
                    } else keys.add(args[i]);
                }
                AfpBatch.split(path,Path.of(args[2]),reader,AfpResourceLibrary.EMPTY,
                        new AfpGroups.Selection(charset,keys,profiles),font(args[3]),args[0].equals("split-a"));
            }
            case "sheets" -> {
                if (args.length!=2) throw new IllegalArgumentException(USAGE);
                var plan = plan(path);
                System.out.println("front,back,sides,tray,copies");
                for (var s : plan.sheets()) System.out.println(s.front()+","+s.back()+","+s.sides()+","+s.tray()+","+s.copies());
            }
            case "pcl" -> {
                if (args.length<4) throw new IllegalArgumentException(USAGE);
                var trays = new HashMap<Integer,Integer>();
                for (int i=4;i<args.length;i++) {
                    var pair = args[i].split("=",-1);
                    if (pair.length!=2 || trays.putIfAbsent(Integer.valueOf(pair[0]),Integer.valueOf(pair[1]))!=null)
                        throw new IllegalArgumentException(USAGE);
                }
                var destination = Path.of(args[2]).toAbsolutePath();
                var temp = Files.createTempFile(destination.getParent(),".pcl-",".tmp");
                try {
                    try (var out = new BufferedOutputStream(Files.newOutputStream(temp))) {
                        AfpPcl.write(path,reader,out,Integer.parseInt(args[3]),trays);
                    }
                    Files.move(temp,destination);
                } finally {
                    Files.deleteIfExists(temp);
                }
            }
            default -> throw new IllegalArgumentException(USAGE);
        }
    }

    private static byte[] font(String name) throws IOException {
        try (var in = Files.newInputStream(Path.of(name))) { return in.readNBytes(16_777_217); }
    }

    private static SheetPlan plan(Path path) throws IOException {
        try (var in = new BufferedInputStream(Files.newInputStream(path))) {
            return AfpSheetPlanner.plan(in);
        }
    }
}
