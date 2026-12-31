// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.AfpComposer;
import io.github.carstenartur.afp.AfpComparison;
import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.AfpEditor;
import io.github.carstenartur.afp.AfpReprint;
import io.github.carstenartur.afp.AfpScanner;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.document.desktop.PageComparison;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** Synthetic recipient data. Run with the AFP runtime class path and a new directory. */
public final class CreateLetters {
    public static void main(String[] args) throws IOException {
        if (args.length!=1) throw new IllegalArgumentException("Expected a new output directory");
        var dir=Files.createDirectory(Path.of(args[0]));
        var job=dir.resolve("letters.afp");
        AfpComposer.create(job,"MAIL",writer -> {
            for (int i=1;i<=2;i++) {
                writer.beginGroup("LETTER"+i).tag("Route","R"+i)
                        .page(360,216)
                        .text(24,36,"Hannover").rule(24,44,312,1)
                        .text(24,72,"Ticket "+i).endPage().endGroup();
            }
        });
        var input=AfpReprint.open(job);
        AfpReprint.write(dir.resolve("reordered.afp"),List.of(input.group(2),input.group(1)));
        var second=dir.resolve("letter-2.afp");
        input.group(2).write(second);
        // Select the first text command in this known producer's two-position-control layout.
        // On an unfamiliar job use the viewer to locate the exact TRN before editing.
        long[] trn={-1};
        try (var in=Files.newInputStream(second)) {
            AfpScanner.scan(in,AfpScanner.Mode.STRICT,e -> {
                if (e.field().identifier()==0xd3ee9b && trn[0]<0) trn[0]=e.offset()+9+10;
            },warning -> {});
        }
        new AfpEditor().text(trn[0],Charset.forName("IBM500"),"Hannover","Hamburg ")
                .write(second,dir.resolve("changed.afp"));
        var font=new FontResource("Monospaced",Charset.forName("IBM500"),10,Map.of());
        var comparison=AfpComparison.compare(second,dir.resolve("changed.afp"),
                new AfpPageReader(font),PageComparison.Options.DEFAULT);
        if (comparison.changedPairs()!=1 || comparison.pages().getFirst().difference().changedPixels()==0)
            throw new IOException("Expected one visible text change");
        System.out.println("Verified one visible change");
    }
}
