// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.*;
import java.io.*;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Export only explicitly requested metadata. Existing files are never replaced. */
public final class AfpMetadataCli {
    public static void main(String[] args) throws IOException {
        if (args.length<3)
            throw new IllegalArgumentException("input.afp output json|csv [--charset NAME] [--mode MODE] [--nop-profile FILE] [--infoprint-xt]");
        var format=AfpMetadataExport.Format.valueOf(args[2].toUpperCase(Locale.ROOT));
        var mode=AfpScanner.Mode.COMPATIBLE;
        Charset charset=Charset.forName("IBM500");
        var profiles=new ArrayList<NopDecoder>();
        for (int i=3;i<args.length;i++) {
            if (!args[i].equals("--infoprint-xt") && i+1==args.length)
                throw new IllegalArgumentException("Expected option and value");
            switch (args[i]) {
                case "--mode" -> mode=AfpScanner.Mode.valueOf(args[++i].toUpperCase(Locale.ROOT));
                case "--charset" -> charset=Charset.forName(args[++i]);
                case "--infoprint-xt" -> profiles.add(NopProfile.infoPrintXt().decoder());
                case "--nop-profile" -> {
                    try (var source=Files.newInputStream(Path.of(args[++i]))) {
                        profiles.add(NopProfile.load(source).decoder());
                    }
                }
                default -> throw new IllegalArgumentException("Unknown option");
            }
        }
        Path dest=Path.of(args[1]).toAbsolutePath();
        Path tmp=Files.createTempFile(dest.getParent(),".metadata-",".tmp");
        int[] diagnostics={0};
        try {
            try (var in=Files.newInputStream(Path.of(args[0]));
                 var out=Files.newBufferedWriter(tmp,StandardCharsets.UTF_8)) {
                AfpMetadataExport.write(in,charset,profiles,mode,format,out,d->{
                    if (++diagnostics[0]<=20) System.err.println("Byte "+d.offset()+" ("+d.skippedBytes()
                            +" skipped) "+d.message());
                });
            }
            Files.move(tmp,dest);
            if (diagnostics[0]>0) System.err.println("Diagnostics reported "+diagnostics[0]);
        } finally { Files.deleteIfExists(tmp); }
    }
}
