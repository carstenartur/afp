// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import io.github.carstenartur.document.*;
import io.github.carstenartur.document.desktop.SrgbProfile;
import io.github.carstenartur.document.pdf.PdfDocument;
import java.awt.color.*;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** Stream the entire source once after indexing so that group PDFs resolve shared resources. */
public final class AfpBatch {
    private AfpBatch() {}

    /** Use a trusted private parent directory. The destination must not already exist. */
    public static void split(Path source, Path destination, AfpPageReader reader,
                             AfpResourceLibrary resources, AfpGroups.Selection selection,
                             byte[] font, boolean archival) throws IOException {
        Path out = destination.toAbsolutePath().normalize();
        if (Files.exists(out,LinkOption.NOFOLLOW_LINKS)) throw new FileAlreadyExistsException(out.toString());
        var index = AfpGroups.index(source,selection);
        byte[] profile = archival ? SrgbProfile.verified(ICC_Profile.getInstance(ColorSpace.CS_sRGB).getData()) : null;
        Path stage = Files.createTempDirectory(out.getParent(),".afp-batch-");
        try {
            try (var input = AfpGroups.open(source);
                 var json = Files.newBufferedWriter(stage.resolve("index.json"));
                 var csv = Files.newBufferedWriter(stage.resolve("index.csv"))) {
                var target = new Parts(index.groups(),stage,font,profile,json,csv);
                DocumentJob.run(reader.source(input,resources,0),target,DocumentJob.Limits.DEFAULT);
                index.verify(input);
            }
            Files.move(stage,out);
        } catch (IOException | RuntimeException | Error failure) {
            try {
                try (var children = Files.newDirectoryStream(stage)) {
                    for (var child : children) Files.delete(child);
                }
                Files.delete(stage);
            } catch (IOException cleanup) { failure.addSuppressed(cleanup); }
            throw failure;
        }
    }

    private static final class Parts implements DocumentJob.Target {
        final List<AfpGroups.Group> groups;
        final Path stage;
        final byte[] font, profile;
        final Writer json, csv;
        final SecureRandom random = new SecureRandom();
        int page, part;
        String file;
        DigestOutputStream output;
        PdfDocument pdf;

        Parts(List<AfpGroups.Group> groups, Path stage, byte[] font, byte[] profile, Writer json, Writer csv) {
            this.groups = groups;
            this.stage = stage;
            this.font = font;
            this.profile = profile;
            this.json = json;
            this.csv = csv;
        }

        @Override public void begin(DocumentJob.Limits limits) throws IOException {
            json.write("[");
            csv.write("file,document,group,firstPage,lastPage,sha256\r\n");
        }

        @Override public DocumentJob.Capabilities capabilities() { return pdf.capabilities(); }

        @Override public void accept(Page value) throws IOException {
            if (part >= groups.size()) throw new IOException("Unexpected additional page");
            var group = groups.get(part);
            if (++page == group.firstPage()) {
                file = String.format(Locale.ROOT,"part-%06d.pdf",part+1);
                var stream = Files.newOutputStream(stage.resolve(file),StandardOpenOption.CREATE_NEW);
                output = new DigestOutputStream(new BufferedOutputStream(stream),AfpGroups.sha256());
                byte[] id = new byte[16];
                random.nextBytes(id);
                pdf = new PdfDocument(output,font,profile,id,512L<<20);
            }
            pdf.accept(value);
            if (page != group.lastPage()) return;
            pdf.finish();
            output.close();
            String sha = HexFormat.of().formatHex(output.getMessageDigest().digest());
            output = null;
            pdf = null;
            if (part++ > 0) json.write(",");
            var row = new StringBuilder("{\"file\":\"").append(file).append("\",\"document\":")
                    .append(group.document()).append(",\"group\":").append(group.group())
                    .append(",\"firstPage\":").append(group.firstPage()).append(",\"lastPage\":")
                    .append(group.lastPage()).append(",\"sha256\":\"").append(sha).append("\",\"attributes\":{");
            boolean comma = false;
            for (var attr : new TreeMap<>(group.attributes()).entrySet()) {
                if (comma) row.append(',');
                AfpMetadataExport.quote(row,attr.getKey());
                row.append(':');
                AfpMetadataExport.quote(row,attr.getValue());
                comma = true;
            }
            json.write(row.append("}}").toString());
            csv.write(file+","+group.document()+","+group.group()+","+group.firstPage()+","+group.lastPage()+","+sha+"\r\n");
        }

        @Override public void abort() throws IOException {
            if (output != null) output.close();
        }

        @Override public void finish() throws IOException {
            if (part != groups.size() || pdf!=null) throw new IOException("Incomplete page ranges");
            json.write("]\n");
        }
    }
}
