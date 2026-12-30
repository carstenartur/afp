package io.github.carstenartur.afp;

import io.github.carstenartur.afp.model.*;
import io.github.carstenartur.afp.render.PageModel;
import java.io.*;
import java.util.*;

/** One structural pass. Retains page offsets and shared resources, never page display lists. */
public final class PreviewIndex {
    public interface Fonts {
        void register(String alias,byte[] sfnt) throws IOException;
        default String identifier(byte[] source) { return ""; }
        default List<PageModel.Mark> glyph(String alias,int id,String label,double size,boolean vertical,DocumentBudget budget) throws IOException {
            throw new IOException("Missing glyph engine");
        }
        default boolean rtl(String text) {
            return !new java.text.Bidi(text,java.text.Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT).baseIsLeftToRight();
        }
        default String normalize(String text) { return java.text.Normalizer.normalize(text,java.text.Normalizer.Form.NFC); }
        double measure(String alias,double size,String text);
    }
    public record Range(int start,int length) {}
    record Font(String alias,double size,int rotation) {}
    private final Fonts fonts;
    private final DocumentBudget resources=new DocumentBudget(8_000_000,32_000_000);
    final FormResources forms=new FormResources(resources);
    private final JpegResources photos=new JpegResources(new DocumentBudget(32_000_000,32_000_000));
    private final InlineFonts inline=new InlineFonts(resources,this::outline);
    private int outlines;
    private FocaFace outline(InputStream input,FocaCodePageResource page,DocumentBudget budget,int height) throws IOException {
        return FocaOutline.read(input,page,height,(pfb,points)->{
            if (++outlines>64) throw new IOException("Type 1 face limit");
            budget.reserveEncodedBytes(pfb.length);
            String alias="PFB"+outlines;
            fonts.register(alias,pfb);
            return label->{
                var marks=fonts.glyph(alias,-1,label,points,false,budget);
                return marks.isEmpty()?null:marks.getFirst();
            };
        });
    }

    private record Member(String name,String oid,boolean collection) {}
    private final Map<String,Member> members=new HashMap<>();
    String physical(Font font,String oid,String name) throws IOException {
        for (String alias:font.alias().split(",")) {
            var member=members.get(alias);
            if (member.oid().equals(oid) && (name==null?!member.collection():member.name().equalsIgnoreCase(name)))
                return alias;
        }
        throw new IOException("GLC font identifier or name mismatch");
    }
    List<PageModel.Mark> glyph(String alias,int id,Font font,DocumentBudget budget) throws IOException {
        return fonts.glyph(alias,id,null,font.size(),font.rotation()%180!=0,budget);
    }
    private final Map<String,List<String>> links=new HashMap<>();
    private final Map<String,String> aliases=new HashMap<>();
    private final Map<String,PageModel.Image> images=new HashMap<>();
    // Two primitive words per page. Allocate a Range only on random access.
    private int[] offsets=new int[128];
    private int pageCount;

    private final RasterCodec jpeg;
    private final CmykTransform cmyk;
    private PreviewIndex(Fonts fonts,RasterCodec jpeg,CmykTransform cmyk) {
        this.fonts=fonts;
        this.jpeg=jpeg;
        this.cmyk=cmyk;
    }
    public int count() { return pageCount; }
    public Range page(int index) {
        if (index<0 || index>=pageCount) throw new IndexOutOfBoundsException();
        return new Range(offsets[index*2],offsets[index*2+1]);
    }

    static ImageObjectReader image(DocumentBudget budget,RasterCodec jpeg) {
        return image(budget,jpeg,null);
    }

    private static ImageObjectReader image(DocumentBudget budget,RasterCodec jpeg,CmykTransform cmyk) {
        var codecs=new HashMap<IocaImageEncoding,RasterCodec>();
        codecs.put(new IocaImageEncoding(3,1),BilevelRaster.codec(true));
        codecs.put(new IocaImageEncoding(0x80,1),new FaxDecoder(FaxDecoder.Mode.GROUP3));
        codecs.put(new IocaImageEncoding(0x81,1),new FaxDecoder(FaxDecoder.Mode.MIXED));
        codecs.put(new IocaImageEncoding(0x82,1),new FaxDecoder(FaxDecoder.Mode.GROUP4));
        if (jpeg!=null) codecs.put(new IocaImageEncoding(0x83,1),jpeg);
        var decoder=new IocaDecoder(new RasterLimits(12_000_000,4_000_000),
                new RasterCodecRegistry<>(codecs));
        decoder.cmyk(cmyk);
        return new ImageObjectReader(budget,decoder);
    }

    ImageObjectReader image(DocumentBudget budget) { return image(budget,jpeg,cmyk); }

    private static String key(byte[] b) throws IOException {
        if (b.length<8) throw new IOException("Missing resource name");
        var name=new StringBuilder(8);
        for (int i=0;i<8;i++) name.append((char)(b[i]&255));
        return name.toString();
    }

    PageModel.Mark include(byte[] b,PageGeometry geometry,DocumentBudget budget) throws IOException {
        var include=ImageInclude.read(b,geometry,key(b));
        if (include.jpeg()) return photos.place(include,budget);
        var source=images.get(include.name());
        if (source==null) throw new IOException("Unknown image resource");
        budget.reserveRaster(source.pixelWidth(),source.pixelHeight());
        return include.place(source);
    }

    void mapRaster(byte[] body,Map<Integer,FocaFace> raster,Map<Integer,Font> unicode) throws IOException {
        for (var entry:CodedFontMapping.parse(body,null).entrySet()) {
            var ref=entry.getValue();
            String key=switch (ref) {
                case CodedFontMapping.CodedFontReference coded -> coded.name();
                case CodedFontMapping.CharacterSetReference pair -> pair.characterSet()+"/"+pair.codePage();
            };
            var face=inline.resolve(key,entry.getValue() instanceof CodedFontMapping.CharacterSetReference pair ? pair.height() : 0);
            int angle=ref.rotation()==null?0:ref.rotation();
            if (unicode.containsKey(entry.getKey()) || raster.containsKey(entry.getKey()))
                throw new IOException("Duplicate font identifier");
            if (face==null && angle!=0) throw new IOException("Missing rotated raster font");
            raster.put(entry.getKey(),face==null?null:face.atRotation(angle));
        }
    }

    void map(byte[] body,Map<Integer,Font> selected) throws IOException {
        if (body.length==0) throw new IOException("Empty MDR");
        for (int p=0;p<body.length;) {
            if (body.length-p<2) throw new IOException("Truncated MDR");
            int n=FontTriplets.u16(body,p);
            if (n<2 || n>body.length-p) throw new IOException("Invalid MDR length");
            var ref=FontTriplets.parse(body,p+2,p+n,0xde);
            var alias=aliases.get(ref.name());
            if (alias==null)
                throw new IOException("Unresolved or unsupported browser font");
            var families=new LinkedHashSet<String>();
            expand(ref.name(),families,new HashSet<>());
            alias=String.join(",",families);
            if (selected.putIfAbsent(ref.id(),new Font(alias,ref.size()/20.0,ref.rotation()))!=null)
                throw new IOException("Duplicate font ID");
            p+=n;
        }
    }

    private void expand(String name,Set<String> families,Set<String> visiting) throws IOException {
        String alias=aliases.get(name);
        if (alias==null || !visiting.add(name)) throw new IOException("Missing or cyclic font link");
        if (families.add(alias))
            for (String link:links.get(name)) expand(link,families,visiting);
        visiting.remove(name);
    }

    boolean rtl(String run) { return fonts.rtl(run); }
    String normalize(String run) { return fonts.normalize(run); }
    double measure(Font font,String run) { return fonts.measure(font.rotation()%180==0?font.alias():"Vertical"+font.alias(),font.size(),run); }

    public static PreviewIndex read(InputStream input,Fonts fonts) throws IOException {
        return read(input,fonts,null);
    }

    public static PreviewIndex read(InputStream input,Fonts fonts,RasterCodec jpeg) throws IOException {
        return read(input, fonts, jpeg, AfpResourceLibrary.EMPTY);
    }

    public static PreviewIndex read(InputStream input, Fonts fonts, RasterCodec jpeg,
                                    AfpResourceLibrary external) throws IOException {
        return read(input,fonts,jpeg,external,null);
    }

    /** Use the same optional CMYK conversion for external resources and page images. */
    public static PreviewIndex read(InputStream input, Fonts fonts, RasterCodec jpeg,
                                    AfpResourceLibrary external,CmykTransform cmyk) throws IOException {
        var result=new PreviewIndex(fonts,jpeg,cmyk);
        // Keep document seek offsets independent of external resource byte counts.
        var scanner=result.new Scanner();
        external.apply(scanner);
        scanner.offset=0;
        new AfpParser().parse(input,scanner);
        if (result.count()==0) throw new IOException("No pages in input");
        return result;
    }

    private final class Scanner implements AfpListener {
        private final DocumentBudget budget=resources;
        private boolean foca;
        private int offset,start,depth,fields;
        private String resource,container;
        private ResourceGroupName group;
        private FontTriplets.Reference font;
        private int remaining=32_000_000;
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
                if (field.flags()!=0 && !field.isNonPrinting())
                    throw new IOException("Unsupported preview field flags");
                int id=field.identifier();
                if (id==0xd3a8af) start=offset;
                offset+=field.encodedLength();
                if (field.isNonPrinting()) return;
                if (id==0xd3a9af) {
                    if (pageCount>=100000 || offset-start>16*1024*1024) throw new IOException("Preview page limit");
                    if (pageCount*2==offsets.length)
                        offsets=Arrays.copyOf(offsets,Math.min(200000,offsets.length*2));
                    offsets[pageCount*2]=start;
                    offsets[pageCount*2+1]=offset-start;
                    pageCount++;
                }
                field=forms.route(field);
                if (field!=null && (id==0xd3a8c6 || group!=null)) resourceField(field);
            } catch (IOException e) { throw new UncheckedIOException(e); }
        }

        private void resourceField(StructuredField field) throws IOException {
            byte[] b=field.body();
            if (photos.accept(field,field.identifier()==0xd3a8ce || field.identifier()==0xd3a9ce ? key(b) : null)) return;
            if (foca && field.identifier()!=0xd3a9ce) {
                inline.append(field);
                return;
            }
            switch (field.identifier()) {
                case 0xd3a8c6 -> group=new ResourceGroupName(b);
                case 0xd3a9c6 -> {
                    group.checkEnd(b);
                    group=null;
                }
                case 0xd3a8ce -> {
                    resource=key(b);
                    if (b.length<20 || b[8]!=0 || b[9]!=0 || b[10]!=10 || b[11]!=0x21)
                        throw new IOException("Invalid resource type");
                    if (b[12]==(byte)0x92) {
                        var ref=FontTriplets.parse(b,20,b.length,1);
                        if (ref.links().size()>64-aliases.size()) throw new IOException("Too many embedded fonts");
                        font=ref;
                    } else if (b[12]!=6) {
                        inline.begin(b[12]&255,FocaRasterFont.name(b,0));
                        foca=true;
                    }
                }
                case 0xd3a892 -> {
                    if (font==null || FontTriplets.parse(b,8,b.length,0).collection()!=font.collection())
                        throw new IOException("Mismatched embedded font class");
                    container=key(b);
                    data=new ByteArrayOutputStream();
                }
                case 0xd3ee92 -> {
                    budget.reserveEncodedBytes(b.length);
                    data.write(b,0,b.length);
                }
                case 0xd3a992 -> {
                    if (!key(b).equals(container) || data.size()<12) throw new IOException("Invalid font container");
                    var source=data.toByteArray();
                    var oid=fonts.identifier(source);
                    var collection=font.collection()?new CollectionFaces(source):null;
                    for (var entry:font.links().entrySet()) {
                        String name=entry.getKey(),alias="AFPEmbedded"+aliases.size();
                        if (aliases.putIfAbsent(name,alias)!=null) throw new IOException("Duplicate font");
                        byte[] face=collection==null?source:collection.extract(name,remaining);
                        if ((remaining-=face.length)<0) throw new IOException("Font expansion limit");
                        links.put(name,entry.getValue());
                        members.put(alias,new Member(name,oid,collection!=null));
                        fonts.register(alias,face);
                    }
                    data=null;
                    font=null;
                }
                case 0xd3a8fb -> {
                    if (font!=null) throw new IOException("Incorrect image type");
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
                    if (foca) { inline.end(); foca=false; }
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
