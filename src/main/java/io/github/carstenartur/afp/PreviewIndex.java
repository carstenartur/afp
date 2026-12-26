package io.github.carstenartur.afp;

import io.github.carstenartur.afp.model.*;
import io.github.carstenartur.afp.render.PageModel;
import java.io.*;
import java.util.*;

/** One structural pass. Retains page offsets and shared resources, never page display lists. */
public final class PreviewIndex {
    public interface Fonts {
        void register(String alias,byte[] sfnt) throws IOException;
        double measure(String alias,double size,String text);
    }
    public record Range(int start,int length) {}
    record Font(String alias,double size) {}
    private final Fonts fonts;
    private final Map<String,String> aliases=new HashMap<>();
    private final Map<String,PageModel.Image> images=new HashMap<>();
    private final List<Range> pages=new ArrayList<>();

    private PreviewIndex(Fonts fonts) { this.fonts=fonts; }
    public int count() { return pages.size(); }
    public Range page(int index) { return pages.get(index); }

    static ImageObjectReader image(DocumentBudget budget) {
        return new ImageObjectReader(budget,new IocaDecoder(new RasterLimits(12_000_000,4_000_000),
                new RasterCodecRegistry<>(Map.of(new IocaImageEncoding(3,1),BilevelRaster.codec(true)))));
    }

    private static String key(byte[] b) throws IOException {
        if (b.length<8) throw new IOException("Missing resource name");
        var name=new StringBuilder(8);
        for (int i=0;i<8;i++) name.append((char)(b[i]&255));
        return name.toString();
    }

    PageModel.Image include(byte[] b,PageGeometry geometry,DocumentBudget budget) throws IOException {
        var include=ImageInclude.read(b,geometry,key(b));
        var source=images.get(include.name());
        if (source==null) throw new IOException("Unknown image resource");
        budget.reserveRaster(source.pixelWidth(),source.pixelHeight());
        return include.place(source);
    }

    void map(byte[] body,Map<Integer,Font> selected) throws IOException {
        if (body.length==0) throw new IOException("Empty MDR");
        for (int p=0;p<body.length;) {
            if (body.length-p<2) throw new IOException("Truncated MDR");
            int n=FontTriplets.u16(body,p);
            if (n<2 || n>body.length-p) throw new IOException("Invalid MDR length");
            var ref=FontTriplets.parse(body,p+2,p+n,0xde);
            var alias=aliases.get(ref.name());
            if (alias==null || ref.rotation()!=0 || ref.collection())
                throw new IOException("Unresolved or unsupported browser font");
            if (selected.putIfAbsent(ref.id(),new Font(alias,ref.size()/20.0))!=null)
                throw new IOException("Duplicate font ID");
            p+=n;
        }
    }

    double measure(Font font,String run) { return fonts.measure(font.alias(),font.size(),run); }

    public static PreviewIndex read(InputStream input,Fonts fonts) throws IOException {
        var result=new PreviewIndex(fonts);
        new AfpParser().parse(input,result.new Scanner());
        if (result.count()==0) throw new IOException("No pages in input");
        return result;
    }

    private final class Scanner implements AfpListener {
        private final DocumentBudget budget=new DocumentBudget(8_000_000,32_000_000);
        private int offset,start,depth,fields;
        private String resource,base,container,group;
        private ImageObjectReader reader;
        private ByteArrayOutputStream data;

        @Override public void beginPageGroup() {
            if (++depth>64) throw new UncheckedIOException(new IOException("Preview group nesting limit"));
        }
        @Override public void endPageGroup() { depth--; }
        @Override public void field(StructuredField field) {
            try {
                if (++fields>4_000_000 || offset>Integer.MAX_VALUE-field.encodedLength())
                    throw new IOException("Preview index limit");
                if (field.flags()!=0) throw new IOException("Unsupported preview field flags");
                int id=field.identifier();
                if (id==0xd3a8af) start=offset;
                offset+=field.encodedLength();
                if (id==0xd3a9af) {
                    if (pages.size()>=100000 || offset-start>16*1024*1024) throw new IOException("Preview page limit");
                    pages.add(new Range(start,offset-start));
                }
                if (id==0xd3a8c6 || group!=null) resourceField(field);
            } catch (IOException e) { throw new UncheckedIOException(e); }
        }

        private void resourceField(StructuredField field) throws IOException {
            byte[] b=field.body();
            switch (field.identifier()) {
                case 0xd3a8c6 -> group=key(b);
                case 0xd3a9c6 -> {
                    if (!key(b).equals(group)) throw new IOException("Resource group mismatch");
                    group=null;
                }
                case 0xd3a8ce -> {
                    resource=key(b);
                    if (b.length<20 || b[8]!=0 || b[9]!=0 || b[10]!=10 || b[11]!=0x21)
                        throw new IOException("Invalid resource type");
                    if (b[12]==(byte)0x92) {
                        var ref=FontTriplets.parse(b,20,b.length,1);
                        if (ref.collection() || !ref.links().get(ref.name()).isEmpty() || aliases.size()>=64)
                            throw new IOException("Unsupported collection, linked font or font count");
                        base=ref.name();
                    } else if (b[12]!=6) throw new IOException("Unsupported resource type");
                }
                case 0xd3a892 -> {
                    if (base==null || FontTriplets.parse(b,8,b.length,0).collection())
                        throw new IOException("Expected a single embedded font");
                    container=key(b);
                    data=new ByteArrayOutputStream();
                }
                case 0xd3ee92 -> {
                    budget.reserveEncodedBytes(b.length);
                    data.write(b,0,b.length);
                }
                case 0xd3a992 -> {
                    if (!key(b).equals(container) || data.size()<12) throw new IOException("Invalid font container");
                    String alias="AFPEmbedded"+aliases.size();
                    if (aliases.putIfAbsent(base,alias)!=null) throw new IOException("Duplicate font");
                    fonts.register(alias,data.toByteArray());
                    data=null;
                    base=null;
                }
                case 0xd3a8fb -> {
                    if (base!=null) throw new IOException("Incorrect image type");
                    container=key(b);
                    reader=image(budget);
                }
                case 0xd3a9fb -> {
                    if (!key(b).equals(container) || images.putIfAbsent(resource,reader.finish())!=null)
                        throw new IOException("Duplicate or mismatched image");
                    reader=null;
                }
                case 0xd3a9ce -> {
                    if (!key(b).equals(resource)) throw new IOException("Resource mismatch");
                    resource=null;
                }
                default -> {
                    if (reader==null) throw new IOException("Unsupported preview resource");
                    reader.field(field);
                }
            }
        }
    }
}
