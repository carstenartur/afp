// SPDX-License-Identifier: MIT
package io.github.carstenartur.ppml;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;
import java.util.zip.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.zip.ZipInputStream.*;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

final class PpmlInputTest {
    static final String HEAD = "<PPML Version='3.0' xmlns='urn://www.podi.org/ppml/ppml3'>";
    static final String EMPTY = HEAD + "</PPML>";

    static byte[] zip(String... names) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var z = new ZipOutputStream(out)) {
            for (String name : names) {
                z.putNextEntry(new ZipEntry(name));
                z.write(EMPTY.getBytes(UTF_8));
                z.closeEntry();
            }
        }
        return out.toByteArray();
    }
    static PpmlInput read(byte[] b) throws IOException {
        return PpmlInput.read(new ByteArrayInputStream(b), Map.of());
    }

    @Test void xmlAndArchive() throws Exception {
        assertEquals("3.0", read(EMPTY.getBytes(UTF_8)).root().attrs().get("Version"));
        assertEquals(1, read(zip("job.ppml","media/photo.jpg")).files().size());
        for (String path : List.of("../bad","/bad","x\\y","https:evil","a/../b","x.ppml","JOB.PPML"))
            assertThrows(IOException.class, () -> read(zip("job.ppml",path)),path);
        byte[] zip = zip("job.ppml");
        assertThrows(IOException.class, () -> read(Arrays.copyOf(zip,zip.length-10)));
    }

    @Test void directoryNamesAreConsistentAcrossFilesAndAttachments() throws Exception {
        for (String[] entries : new String[][]{{"Media/a","media/b"},{"file","file/b"},{"file/a","file"}})
            assertThrows(IOException.class, () -> read(zip("job.ppml",entries[0],entries[1])));
        assertThrows(IOException.class, () -> PpmlInput.read(
                new ByteArrayInputStream(zip("job.ppml","media/a")),Map.of("MEDIA/b",new byte[0])));
        assertEquals(2, read(zip("job.ppml","media/a","media/b")).files().size());
    }

    @Test void archiveDirectoryMustDescribeTheSameFiles() throws Exception {
        byte[] archive=zip("job.ppml","asset.jpg");
        int end=archive.length-ENDHDR;
        int directory=ByteBuffer.wrap(archive).order(ByteOrder.LITTLE_ENDIAN).getInt(end+ENDOFF);
        for (int offset : new int[]{end+4,end+ENDSUB,end+ENDSIZ,end+ENDOFF,directory,
                directory+CENFLG,directory+CENHOW,directory+CENCRC,directory+CENSIZ,directory+CENLEN,
                directory+CENNAM,directory+CENDSK,directory+CENOFF,directory+CENHDR}) {
            byte[] changed=archive.clone();
            changed[offset]^=1;
            assertThrows(IOException.class, () -> read(changed),"offset "+offset);
        }
    }

    @Test void rejectUnixLinkInsteadOfRegularFile() throws Exception {
        byte[] archive=zip("job.ppml");
        var data=ByteBuffer.wrap(archive).order(ByteOrder.LITTLE_ENDIAN);
        int directory=data.getInt(archive.length-ENDHDR+ENDOFF);
        data.put(directory+CENVEM+1,(byte)3);
        data.putInt(directory+CENATX,0100644<<16);
        assertEquals("PPML",read(archive).root().name());
        data.putInt(directory+CENATX,0120777<<16);
        assertThrows(IOException.class, () -> read(archive));
    }

    @Test void storedEntriesAndDirectoryMarkers() throws Exception {
        var buffer=new ByteArrayOutputStream();
        try (var zip=new ZipOutputStream(buffer)) {
            zip.putNextEntry(new ZipEntry("media/"));
            zip.closeEntry();
            var entry=new ZipEntry("job.ppml");
            entry.setMethod(ZipEntry.STORED);
            byte[] data=EMPTY.getBytes(UTF_8);
            var checksum=new CRC32();
            checksum.update(data);
            entry.setCrc(checksum.getValue());
            entry.setSize(data.length);
            zip.putNextEntry(entry);
            zip.write(data);
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("media/image.jpg"));
            zip.write(1);
        }
        assertTrue(read(buffer.toByteArray()).files().containsKey("media/image.jpg"));
    }

    @Test void noEntitiesOrExcessiveDepth() {
        for (String body : List.of("<!DOCTYPE PPML>" + EMPTY,
                "<!DOCTYPE PPML [<!ENTITY x SYSTEM 'file:///etc/hosts'>]>" + HEAD + "&x;</PPML>",
                HEAD + "<a>".repeat(50) + "</a>".repeat(50) + "</PPML>", EMPTY + EMPTY))
            assertThrows(IOException.class, () -> read(body.getBytes(UTF_8)));
    }
}
