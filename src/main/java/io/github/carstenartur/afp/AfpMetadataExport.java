// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import java.io.*;
import java.nio.charset.Charset;
import java.util.List;
import java.util.function.Consumer;

/** Export decoded attributes in source order. Never includes opaque bytes.
 * Use a private destination and discard partial streams after an error. */
public final class AfpMetadataExport {
    private AfpMetadataExport() {}
    public enum Format { JSON, CSV }

    private static final String[] KEYS = {
        "source","name","value","profile","offset","ordinal","document","groups","page","index",
        "charset","indexName","documentReference","targetKind","targetName","process","sequence","level",
        "element","byteOffset","byteExtent","fieldOffset","fieldExtent","mediumMap"
    };

    private static Object[] values(AfpMetadata.Item item) {
        if (item.name()==null) throw new IllegalArgumentException("Opaque field");
        var entry=item.entry();
        var scope=entry.scope();
        var tag=item.tag();
        var element=item.element();
        var ref=tag!=null ? tag.reference() : element!=null ? element.reference() : null;
        var q=tag==null ? null : tag.qualifier();
        return new Object[]{item.source(),item.name(),item.value(),item.profile(),entry.offset(),entry.ordinal(),
                scope.document(),scope.groups(),scope.page(),scope.index(),
                tag==null || tag.valueCharset()==null ? null : tag.valueCharset().name(),
                item.indexName(),item.documentReference(),ref==null ? null : ref.kind(),ref==null ? null : ref.name(),
                tag==null ? null : tag.process(),q==null ? null : q.sequence(),q==null ? null : q.level(),
                element==null ? null : element.name(),element==null ? null : element.byteOffset(),
                element==null ? null : element.byteExtent(),element==null ? null : element.fieldOffset(),
                element==null ? null : element.fieldExtent(),element==null ? null : element.mediumMap()};
    }

    private static void quote(StringBuilder out,String text) {
        out.append('"');
        for (int i=0;i<text.length();i++) {
            char c=text.charAt(i);
            if (c=='"' || c=='\\') out.append('\\').append(c);
            else if (c<32 || c>=0xfffe || Character.isSurrogate(c)) out.append("\\u").append(Integer.toHexString(c|0x10000),1,5);
            else out.append(c);
        }
        out.append('"');
    }

    /** One object. Index offsets and extents use decimal strings to avoid lost 64-bit precision. */
    public static String json(AfpMetadata.Item item) {
        Object[] values=values(item);
        var out=new StringBuilder("{");
        for (int i=0;i<KEYS.length;i++) {
            if (i!=0) out.append(',');
            quote(out,KEYS[i]);
            out.append(':');
            Object v=values[i];
            if (v==null || v instanceof Integer || v instanceof Long || v instanceof List<?>) out.append(v);
            else quote(out,v.toString());
        }
        return out.append('}').toString();
    }

    private static String csv(AfpMetadata.Item item) {
        var row=new StringBuilder();
        for (Object value : values(item)) {
            if (!row.isEmpty()) row.append(',');
            row.append('"');
            if (value!=null) {
                String text=value.toString();
                String stripped=text.stripLeading();
                if ((!stripped.isEmpty() && "=+-@".indexOf(stripped.charAt(0))>=0)
                        || (!text.isEmpty() && "\r\n\t".indexOf(text.charAt(0))>=0)) row.append('\'');
                row.append(text.replace("\"","\"\""));
            }
            row.append('"');
        }
        return row.append("\r\n").toString();
    }

    /** Incremental output. Neither input nor output is closed or flushed. */
    public static void write(InputStream in, Charset fallback, List<NopDecoder> profiles,
                             AfpScanner.Mode mode, Format format, Writer output,
                             Consumer<AfpScanner.Diagnostic> report) throws IOException {
        boolean json=switch (format) { case JSON -> true; case CSV -> false; };
        output.write(json ? "[" : String.join(",",KEYS)+"\r\n");
        boolean[] first={true};
        AfpMetadata.read(in,mode,fallback,profiles,item->{
            if (item.name()==null) return;
            if (json && !first[0]) output.write(",");
            first[0]=false;
            output.write(json ? json(item) : csv(item));
        },report);
        if (json) output.write("]");
    }

    /** Bounded representation for embedding. For diagnostics use write instead. */
    public static String json(InputStream input,Charset fallback,List<NopDecoder> profiles,int maxChars)
            throws IOException {
        if (maxChars<2) throw new IllegalArgumentException("Metadata limit must allow an empty array");
        var result=new StringBuilder();
        var writer=new Writer() {
            @Override public void write(char[] data,int at,int len) throws IOException {
                if (len>maxChars-result.length()) throw new IOException("Metadata size limit");
                result.append(data,at,len);
            }
            @Override public void flush() {}
            @Override public void close() {}
        };
        write(input,fallback,profiles,AfpScanner.Mode.COMPATIBLE,Format.JSON,writer,d->{});
        return result.toString();
    }
}
