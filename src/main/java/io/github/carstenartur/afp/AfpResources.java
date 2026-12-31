// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import java.io.*;
import java.nio.file.*;
import java.security.DigestInputStream;
import java.util.*;

/** Collect the referenced print resources. Names are never resolved on the network or filesystem. */
public final class AfpResources {
    private AfpResources() {}

    public static AfpWriter.Receipt export(Path source, AfpResourceLibrary library, Path output) throws IOException {
        var set = collect(source,library);
        if (set.fields.isEmpty()) throw new IOException("Job uses no named resources");
        return AfpWriter.create(output, writer -> {
            for (var field : set.fields) writer.write(field);
        });
    }

    /** Replace the file resource group with the dependency closure, preserving all document bytes. */
    public static AfpWriter.Receipt embed(Path source, AfpResourceLibrary library, Path output) throws IOException {
        var set = collect(source,library);
        return AfpWriter.publish(output, writer -> {
            try (var in = AfpGroups.open(source)) {
                boolean inserted = false;
                for (StructuredField f; (f=StructuredField.read(in))!=null;) {
                    if (f.identifier()==0xd3a8c6) {
                        do { f = StructuredField.read(in); }
                        while (f!=null && f.identifier()!=0xd3a9c6);
                        if (f==null) throw new EOFException("Unclosed resource group");
                        continue;
                    }
                    if (!inserted && f.identifier()==0xd3a8a8) {
                        for (var item : set.fields) writer.write(item);
                        inserted = true;
                    }
                    writer.write(f);
                }
                check(in,set.digest);
            }
        }, AfpResources::validate);
    }

    static void validate(Path staged) throws IOException {
        try (var in = new BufferedInputStream(Files.newInputStream(staged))) {
            AfpScanner.scan(in,AfpScanner.Mode.STRICT,e -> {},warning -> {});
        }
    }

    static void check(DigestInputStream in, byte[] digest) throws IOException {
        if (in.read()!=-1 || !Arrays.equals(in.getMessageDigest().digest(),digest))
            throw new IOException("AFP source changed between passes");
    }

    private record Collected(List<StructuredField> fields, byte[] digest) {}
    private static Collected collect(Path source, AfpResourceLibrary library) throws IOException {
        var resources = new AfpResourceSet();
        resources.add(library);
        try (var in = AfpGroups.open(source)) {
            AfpScanner.scan(in,AfpScanner.Mode.STRICT,e -> {
                if (e.scope().index()!=0) throw new IOException("Rebuild document indexes before moving resource data");
                resources.accept(e.field());
            },warning -> {});
            return new Collected(resources.required(),in.getMessageDigest().digest());
        }
    }
}
