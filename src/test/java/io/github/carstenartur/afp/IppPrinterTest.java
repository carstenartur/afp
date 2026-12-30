// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;
import io.github.carstenartur.document.print.IppPrinter;
import io.github.carstenartur.document.print.PwgRaster;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class IppPrinterTest {
    @TempDir Path temp;
    private HttpServer server;
    private URI endpoint;
    private final List<byte[]> requests = new CopyOnWriteArrayList<>();
    private volatile String mode = "ok";

    @BeforeEach void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        endpoint = URI.create("ipp://127.0.0.1:"+server.getAddress().getPort()+"/ipp/print");
        server.createContext("/ipp/print", exchange -> {
            try (exchange) {
                byte[] request = exchange.getRequestBody().readAllBytes();
                requests.add(request);
                if (!"POST".equals(exchange.getRequestMethod()) ||
                        !"application/ipp".equals(exchange.getRequestHeaders().getFirst("Content-Type"))) {
                    exchange.sendResponseHeaders(400,-1);
                    return;
                }
                if (mode.equals("redirect")) {
                    exchange.getResponseHeaders().set("Location","/ipp/print");
                    exchange.sendResponseHeaders(307,-1);
                    return;
                }
                byte[] result = response(request);
                exchange.getResponseHeaders().set("Content-Type",mode.equals("mime") ? "text/html" : "application/ipp");
                exchange.sendResponseHeaders(200,result.length);
                exchange.getResponseBody().write(result);
            }
        });
        server.start();
    }

    @AfterEach void stop() { server.stop(0); }

    private byte[] response(byte[] request) throws IOException {
        var header = ByteBuffer.wrap(request);
        boolean printing = header.getShort(2) == 2;
        var bytes = new ByteArrayOutputStream();
        var out = new DataOutputStream(bytes);
        out.writeShort(0x0200);
        out.writeShort(mode.equals("rejected") ? 0x0400 : 0);
        out.writeInt(header.getInt(4) + (mode.equals("wrong-id") ? 1 : 0));
        out.writeByte(1);
        out.writeByte(0x47); out.writeUTF("attributes-charset"); out.writeUTF("utf-8");
        out.writeByte(0x48); out.writeUTF("attributes-natural-language"); out.writeUTF("en");
        if (printing) {
            out.writeByte(2);
            out.writeByte(0x21); out.writeUTF("job-id"); out.writeShort(4); out.writeInt(71);
            out.writeByte(0x23); out.writeUTF("job-state"); out.writeShort(4); out.writeInt(3);
            out.writeByte(0x45); out.writeUTF("job-uri"); out.writeUTF(endpoint+"/71");
        } else {
            out.writeByte(mode.equals("group") ? 5 : 4);
            out.writeByte(0x22); out.writeUTF("printer-is-accepting-jobs"); out.writeShort(1);
            out.writeBoolean(!mode.equals("offline"));
            out.writeByte(0x23); out.writeUTF("operations-supported"); out.writeShort(4); out.writeInt(2);
            out.writeByte(0x49); out.writeUTF("document-format-supported"); out.writeUTF("image/pwg-raster");
            if (!mode.equals("no-pdf")) {
                out.writeByte(0x49); out.writeUTF(""); out.writeUTF("application/pdf");
            }
            out.writeByte(0x44); out.writeUTF("pwg-raster-document-type-supported"); out.writeUTF("srgb_8");
            out.writeByte(0x32); out.writeUTF("pwg-raster-document-resolution-supported"); out.writeShort(9);
            out.writeInt(mode.equals("dpi") ? 600 : 72); out.writeInt(72); out.writeByte(3);
            out.writeByte(0x44); out.writeUTF("sides-supported"); out.writeUTF("one-sided");
        }
        if (!printing || !mode.equals("truncated-job")) out.writeByte(3);
        if (mode.equals("large")) out.write(new byte[300000]);
        return bytes.toByteArray();
    }

    private static String text(ByteBuffer input) {
        byte[] part = new byte[input.getShort()];
        input.get(part);
        return new String(part,StandardCharsets.US_ASCII);
    }

    @Test void negotiateThenSendEachDocumentOnce() throws Exception {
        var printer = new IppPrinter(endpoint);
        Path path = temp.resolve("private-name");
        for (var format : IppPrinter.Format.values()) {
            requests.clear();
            byte[] data = format == IppPrinter.Format.PDF ?
                    "%PDF-1.7\n...".getBytes(StandardCharsets.US_ASCII) : PwgRasterTest.encode(PwgRaster.Color.SRGB);
            Files.write(path,data);
            var receipt = printer.print(path,format);
            assertEquals(71,receipt.jobId());
            assertEquals(3,receipt.jobState());
            assertEquals(2,requests.size());
            var get = ByteBuffer.wrap(requests.getFirst());
            assertEquals(0x0200,get.getShort());
            assertEquals(11,get.getShort());
            assertTrue(new String(get.array(),StandardCharsets.US_ASCII).contains("document-format-supported"));
            var print = ByteBuffer.wrap(requests.getLast());
            assertEquals(0x0200,print.getShort());
            assertEquals(2,print.getShort());
            assertNotEquals(get.getInt(),print.getInt());
            List<String> attrs = new ArrayList<>();
            assertEquals(1,print.get());
            for (int tag = print.get(); tag != 3; tag = print.get()) {
                if (tag != 2) attrs.add(text(print)+"="+text(print));
            }
            assertEquals("attributes-charset=utf-8",attrs.get(0));
            assertEquals("attributes-natural-language=en",attrs.get(1));
            assertEquals("printer-uri="+endpoint,attrs.get(2));
            assertTrue(attrs.contains("document-format="+(format == IppPrinter.Format.PDF ?
                    "application/pdf" : "image/pwg-raster")));
            assertTrue(attrs.contains("sides=one-sided"));
            assertFalse(attrs.toString().contains("private-name"));
            assertArrayEquals(data,Arrays.copyOfRange(print.array(),print.position(),print.limit()));
        }
    }

    @Test void failClosedBeforeSendingPayload() throws IOException {
        var printer = new IppPrinter(endpoint);
        Path path = Files.writeString(temp.resolve("doc"),"%PDF-1.7\nprivate");
        for (String behavior : List.of("no-pdf","redirect","wrong-id","group","rejected","offline","large","mime")) {
            mode = behavior;
            requests.clear();
            assertThrows(IOException.class, () -> printer.print(path,IppPrinter.Format.PDF),behavior);
            assertEquals(1,requests.size(),behavior);
            assertEquals(11,ByteBuffer.wrap(requests.getFirst()).getShort(2));
        }
        mode = "ok";
        byte[] raster = PwgRasterTest.encode(PwgRaster.Color.SGRAY);
        Files.write(path,raster);
        requests.clear();
        assertThrows(IOException.class, () -> printer.print(path,IppPrinter.Format.PWG_RASTER));
        assertEquals(1,requests.size());
        mode = "dpi";
        Files.write(path,PwgRasterTest.encode(PwgRaster.Color.SRGB));
        requests.clear();
        assertThrows(IOException.class, () -> printer.print(path,IppPrinter.Format.PWG_RASTER));
        assertEquals(1,requests.size());
        mode = "ok";
        Files.write(path,Arrays.copyOf(raster,raster.length-1));
        requests.clear();
        assertThrows(IOException.class, () -> printer.print(path,IppPrinter.Format.PWG_RASTER));
        assertTrue(requests.isEmpty());
    }

    @Test void noReplayWhenJobResponseIsIncomplete() throws IOException {
        mode = "truncated-job";
        Path path = Files.writeString(temp.resolve("input"),"%PDF-1.7");
        assertThrows(IOException.class, () -> new IppPrinter(endpoint).print(path,IppPrinter.Format.PDF));
        assertEquals(2,requests.size());
    }

    @Test void onlyExplicitPrinterUris() {
        for (String bad : List.of("ipp://printer.test/ipp","https://printer.test/ipp","ipps://user@printer.test/ipp",
                "ipp://127.0.0.1.test/a","ipps://printer.test/ipp?x","ipps://printer.test/ipp#job",
                "ipps://printer.test:65536/ipp","ipp:/missing"))
            assertThrows(IllegalArgumentException.class, () -> new IppPrinter(URI.create(bad)),bad);
        assertDoesNotThrow(() -> new IppPrinter(URI.create("ipps://printer.test/ipp/print")));
        assertTrue(requests.isEmpty());
    }
}
