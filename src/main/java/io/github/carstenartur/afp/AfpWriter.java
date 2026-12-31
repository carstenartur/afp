// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import java.io.*;
import java.nio.file.*;
import java.security.DigestOutputStream;
import java.util.HexFormat;
import java.util.Objects;

/**
 * Streaming, physical MO:DCA writer. No character conversion, normalization or
 * recovery. Caller-owned streams can contain a prefix on failure. Use the Path
 * methods to publish only completed output in a trusted, private directory.
 */
public final class AfpWriter {
    private final OutputStream output;
    private long fields;
    private long bytes;

    public AfpWriter(OutputStream output) { this.output = Objects.requireNonNull(output); }
    public long fields() { return fields; }
    public long bytes() { return bytes; }

    public void write(StructuredField field) throws IOException {
        field.write(output);
        fields++;
        bytes += field.encodedLength();
    }

    /** Preserve even unsupported identifiers and flags. Checks framing only. */
    public void copy(InputStream input) throws IOException {
        for (StructuredField f; (f = StructuredField.read(input)) != null;) write(f);
    }

    public record Receipt(long fields, long bytes, String sha256) {}
    @FunctionalInterface public interface Job { void write(AfpWriter writer) throws IOException; }
    @FunctionalInterface interface Verification { void check(Path staged) throws IOException; }

    public static Receipt copy(Path input, Path output) throws IOException {
        return publish(output, writer -> {
            try (var in = new BufferedInputStream(Files.newInputStream(input))) { writer.copy(in); }
        }, staged -> {
            if (Files.mismatch(input,staged) != -1) throw new IOException("AFP source changed during copy");
        });
    }

    public static Receipt create(Path output, Job job) throws IOException {
        return publish(output, job, staged -> {});
    }

    static Receipt publish(Path output, Job job, Verification verification) throws IOException {
        Path target = output.toAbsolutePath();
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) throw new FileAlreadyExistsException(target.toString());
        Path staged = Files.createTempFile(target.getParent(),".afp-", ".part");
        try {
            var digest = AfpGroups.sha256();
            AfpWriter writer;
            try (var out = new BufferedOutputStream(new DigestOutputStream(Files.newOutputStream(staged),digest))) {
                writer = new AfpWriter(out);
                job.write(writer);
            }
            verification.check(staged);
            var receipt = new Receipt(writer.fields, writer.bytes, HexFormat.of().formatHex(digest.digest()));
            Files.move(staged,target);
            return receipt;
        } finally {
            Files.deleteIfExists(staged);
        }
    }
}
