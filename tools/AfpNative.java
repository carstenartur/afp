// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.*;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.document.desktop.PageComparison.Box;
import java.io.*;
import java.nio.charset.Charset;
import java.nio.file.*;
import java.util.*;

/** Trusted local jobs. The commands never send data to a printer. */
public final class AfpNative {
    private static final String USAGE="""
            copy input output
            resources|embed input output [library]
            pages|groups input output number[,number...] [library]
            verify-pages|verify-groups input existing-output number[,number...] [library]
            merge output input input...
            redact input output dpi page,x,y,width,height [page,x,y,width,height...]
            """;
    private AfpNative() {}

    public static void main(String[] args) throws IOException {
        if (args.length<3) throw new IllegalArgumentException(USAGE);
        var input=Path.of(args[1]);
        var output=Path.of(args[2]);
        AfpWriter.Receipt receipt;
        switch (args[0]) {
            case "copy" -> {
                if (args.length!=3) throw new IllegalArgumentException(USAGE);
                receipt=AfpWriter.copy(input,output);
            }
            case "resources","embed" -> {
                var resources=library(args,3);
                receipt=args[0].equals("embed") ? AfpResources.embed(input,resources,output)
                        : AfpResources.export(input,resources,output);
            }
            case "redact" -> {
                if (args.length<5 || args.length>32004) throw new IllegalArgumentException(USAGE);
                var masks=new HashMap<Integer,List<Box>>();
                for (int i=4;i<args.length;i++) {
                    int[] box=Arrays.stream(args[i].split(",",-1)).mapToInt(Integer::parseInt).toArray();
                    if (box.length!=5) throw new IllegalArgumentException(USAGE);
                    masks.computeIfAbsent(box[0],ignored->new ArrayList<>()).add(new Box(box[1],box[2],box[3],box[4]));
                }
                receipt=AfpRedaction.write(input,output,reader(),AfpResourceLibrary.EMPTY,
                        Integer.parseInt(args[3]),masks);
            }
            case "merge" -> {
                if (args.length<4 || args.length>66) throw new IllegalArgumentException(USAGE);
                var jobs=new AfpReprint[args.length-2];
                for (int i=0;i<jobs.length;i++) jobs[i]=AfpReprint.open(Path.of(args[i+2]));
                receipt=AfpReprint.merge(input,jobs);
            }
            case "pages","groups","verify-pages","verify-groups" -> {
                var job=AfpReprint.open(input,library(args,4));
                var order=new ArrayList<AfpReprint.Part>();
                for (String token:args[3].split(",",-1)) {
                    int n=Integer.parseInt(token);
                    order.add(args[0].endsWith("groups") ? job.group(n) : job.page(n));
                }
                if (args[0].startsWith("verify-")) {
                    System.out.println(AfpReprint.verify(output,order,reader(),96));
                    return;
                }
                receipt=AfpReprint.write(output,order);
            }
            default -> throw new IllegalArgumentException(USAGE);
        }
        System.out.println(receipt);
    }

    private static AfpPageReader reader() {
        return new AfpPageReader(new FontResource("Monospaced",Charset.forName("IBM500"),10,Map.of()));
    }

    private static AfpResourceLibrary library(String[] args,int index) throws IOException {
        if (args.length==index) return AfpResourceLibrary.EMPTY;
        if (args.length!=index+1) throw new IllegalArgumentException(USAGE);
        try (var in=Files.newInputStream(Path.of(args[index]))) { return AfpResourceLibrary.read(in); }
    }
}
