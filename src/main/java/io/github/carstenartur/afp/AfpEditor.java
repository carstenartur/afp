// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import java.io.*;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.file.*;
import java.util.*;

/**
 * Targeted changes to a stable, strictly framed job. All offsets are zero-based
 * positions in the original file. This editor deliberately preserves other data,
 * including private data. Use a separate raster proof for irreversible redaction.
 */
public final class AfpEditor {
    private static final int TLE=0xd3a090, NOP=0xd3eeee, PTX=0xd3ee9b;
    private final NavigableMap<Long,Change> edits=new TreeMap<>();
    private boolean text, tags;

    @FunctionalInterface private interface Change {
        StructuredField apply(StructuredField field,int offset,TagDecoder.Encodings encodings) throws IOException;
    }

    /** Target the length byte of a complete TRN, as shown by the object inspector. */
    public AfpEditor text(long command,Charset encoding,String before,String after) {
        var change=add(command,(f,p,encodings) -> {
            if (f.identifier()!=PTX || p<0) throw new IOException("Expected a TRN control");
            var bytes=f.body();
            var controls=new Controls();
            PtocaReader.read(bytes,controls);
            if (!controls.transparent.get(p)) throw new IOException("No complete TRN at the requested byte");
            replace(bytes,p+2,(bytes[p]&255)-2,encoding,before,after);
            return new StructuredField(PTX,0,f.reserved(),bytes);
        });
        text=true;
        return change;
    }

    /** Target the 5A marker of one inline TLE, using the producer's fallback code page. */
    public AfpEditor tag(long field,Charset fallback,String name,String before,String after) {
        var change=add(field,(f,p,encodings) -> {
            if (f.identifier()!=TLE || p!=-9) throw new IOException("Expected a TLE boundary");
            byte[] data=f.body();
            var tag=TagDecoder.decode(data,encodings.current(fallback));
            if (!tag.name().equals(name) || tag.reference()!=null || !before.equals(tag.value()))
                throw new IOException("Local tag or expected value differs");
            for (int at=0;at<data.length;at+=data[at]&255) {
                if (data[at+1]!=0x36) continue;
                replace(data,at+4,(data[at]&255)-4,tag.valueCharset(),before,after);
                return new StructuredField(TLE,0,f.reserved(),data);
            }
            throw new IOException("No tag value");
        });
        tags=true;
        return change;
    }

    public AfpEditor removeNote(long field) {
        return add(field,(f,p,encodings) -> {
            if (f.identifier()!=NOP || p!=-9) throw new IOException("Expected a NOP boundary");
            return null;
        });
    }

    private AfpEditor add(long offset,Change change) {
        if (offset<0 || edits.size()>=10_000 || edits.putIfAbsent(offset,change)!=null)
            throw new IllegalArgumentException("Invalid, excessive or duplicate edit position");
        return this;
    }

    public AfpWriter.Receipt write(Path input,Path output) throws IOException {
        if (edits.isEmpty()) throw new IllegalArgumentException("Empty edit list");
        return AfpWriter.publish(output,writer -> {
            var pending=new TreeMap<>(edits);
            class Editor implements AfpScanner.Sink {
                final TagDecoder.Encodings encodings=new TagDecoder.Encodings();
                boolean continued;
                @Override public void field(AfpScanner.Entry e) throws IOException {
                    var f=e.field();
                    int id=f.identifier();
                    if (e.scope().index()!=0 || id==0xd3afaf || id==0xd3abaf)
                        throw new IOException("Editing indexed jobs or page references is unsupported");
                    if (tags) encodings.field(f);
                    boolean partial=continued || f.flags()!=0;
                    continued=(f.flags()&32)!=0;
                    // A marker inside a split TRN must never be treated as a new control.
                    if (text && id==PTX) {
                        if (partial) throw new IOException("Unsupported PTX envelope");
                        PtocaReader.read(f.body(),new Controls());
                    }
                    long end=e.offset()+f.encodedLength();
                    while (!pending.isEmpty() && pending.firstKey()<end) {
                        if (f==null || partial || e.scope().domains().contains(0xd3a8c6))
                            throw new IOException("Cannot edit a removed, wrapped, segmented or shared field");
                        var target=pending.pollFirstEntry();
                        f=target.getValue().apply(f,(int)(target.getKey()-e.offset())-9,encodings);
                    }
                    if (f!=null) writer.write(f);
                }
            }
            try (var in=new BufferedInputStream(Files.newInputStream(input))) {
                AfpScanner.scan(in,AfpScanner.Mode.STRICT,new Editor(),warning -> {});
            }
            if (!pending.isEmpty()) throw new IOException("Edit position past end of input");
        },AfpResources::validate);
    }

    private static void replace(byte[] bytes,int start,int length,Charset encoding,String before,String after)
            throws IOException {
        var old=encoding.newEncoder().encode(CharBuffer.wrap(before));
        var replacement=encoding.newEncoder().encode(CharBuffer.wrap(after));
        if (length==0 || length!=old.remaining() || length!=replacement.remaining()
                || !old.equals(java.nio.ByteBuffer.wrap(bytes,start,length)))
            throw new IOException("Expected bytes or encoded length differ");
        replacement.get(bytes,start,length);
    }

    private static final class Controls implements PtocaReader.Listener, PtocaReader.Trace {
        final BitSet transparent=new BitSet();
        @Override public void painted(int at,int function) { if (function==0xda) transparent.set(at); }
        @Override public void rule(boolean inline,int length,double width) {}
        @Override public void selectFont(int id) {}
        @Override public void relativeInline(int value) {}
        @Override public void relativeBaseline(int value) {}
        @Override public void baselineIncrement(int value) {}
        @Override public void inlineMargin(int value) {}
        @Override public void nextLine() {}
        @Override public void variableSpaceIncrement(int value) {}
        @Override public void textOrientation(int inline,int baseline) {}
    }
}
