package io.github.carstenartur.afp;

import io.github.carstenartur.afp.render.DocumentReader;
import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.afp.render.PageRenderer;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.HashMap;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import io.github.carstenartur.afp.model.DocumentBudget;
import java.util.OptionalDouble;

/** Portable diagnostic preview. Indexed browser reads can additionally resolve embedded resources. */
public record PreviewReader(String codePage, double size, double advance) implements DocumentReader {
    public PreviewReader {
        if (codePage.length()!=256 || !Double.isFinite(size) || size<=0 || !Double.isFinite(advance) || advance<=0)
            throw new IllegalArgumentException("Expected 256 characters and positive font metrics");
    }

    @Override public void read(InputStream input, PageRenderer receiver) throws IOException {
        read(input,receiver,null);
    }

    public void read(InputStream input, PageRenderer receiver,PreviewIndex index) throws IOException {
        read(input,receiver,index,new Options() {});
    }

    /** Physical field offset from the beginning of the input, plus an optional control and font mapping. */
    public record Source(long field, int command, int function, int font, long mapping, String encoding) {
        Source(long field) { this(field,-1,-1,-1,-1,""); }
    }

    /** Explicit document profile. Unpaired fonts retain their native fixed width. */
    public interface Options {
        default double gocaNormalWidthPt() { return 0; }
        default int doubleBytePartner(int localId) { return 0; }
        default void relocated(PageModel.Positioned original, PageModel.Positioned placed) {}
        default void label(PageModel.Positioned mark,String unicode) {}
        /** Called with the first zero-based mark of each source range. Disabled by default. */
        default java.util.function.BiConsumer<Integer,Source> sources() { return null; }
    }

    public void read(InputStream input,PageRenderer receiver,PreviewIndex index,Options options) throws IOException {
        double normalWidth=options.gocaNormalWidthPt();
        GocaReader.checkWidth(normalWidth);
        var sources=options.sources();
        var listener=new AfpListener() {
            private long offset, object;
            private boolean replaying;
            private void replay(StructuredField resource) {
                boolean previous=replaying;
                replaying=true;
                try { field(resource); }
                finally { replaying=previous; }
            }

            private PageInterpreter<Bindings> page;
            private PreviewText text;
            private DocumentBudget budget;
            private PtxStream stream;
            private int depth,fields,controls;

            @Override public void beginPageGroup() {
                if (++depth>64) throw new UncheckedIOException(new IOException("Preview group nesting limit"));
            }
            @Override public void endPageGroup() { depth--; }
            @Override public void beginPage() {
                controls=0;
                budget=new DocumentBudget(4_000_000,12_000_000);
                page = new PageInterpreter<>(index == null ? null : index.forms, budget, normalWidth,
                        (id,data,start,length)->{
                            if (id!=0) throw new IOException("Unresolved GOCA character set "+id);
                            var text=new StringBuilder(length);
                            for (int i=start;i<start+length;i++) text.append(codePage.charAt(data[i]&255));
                            return new GocaText.Run(text.toString(),"monospace",size,advance);
                        }, Bindings::new, () -> index == null ? PreviewIndex.image(budget,null) : index.image(budget),
                        options::relocated);
            }
            @Override public void field(StructuredField field) {
                // Count physical fields only. An overlay or segment points to its inclusion on this page.
                long at=offset;
                if (!replaying) offset+=field.encodedLength();
                int before=page==null?0:page.marks.size();
                if (field.identifier()==0xd3a8fb || field.identifier()==0xd3a8bb) object=at;
                try {
                    if (++fields>250000) throw new IOException("Preview field limit");
                    if (field.isNonPrinting()) return;
                    if (field.flags()!=0) throw new IOException("Unsupported field flags in preview");
                    if (page != null && page.accept(field, this::replay)) return;
                    switch (field.identifier()) {
                        case 0xd3a89b -> {
                            if (!page.environment.ready()) throw new IOException("Missing preview page geometry");
                            text=new PreviewText(page.environment.textGeometry(),index,page.fonts,budget,options,
                                    before,replaying?null:sources);
                            stream=new PtxStream(text);
                        }
                        case 0xd3ee9b -> {
                            byte[] data=field.body();
                            controls+=data.length;
                            if (controls>262144) throw new IOException("Preview page text limit");
                            text.payload(at,data.length);
                            stream.accept(data);
                        }
                        case 0xd3a99b -> {
                            stream.finish();
                            text.checkShift();
                            page.marks.addAll(text.resolvedMarks());
                            stream=null;
                            text=null;
                        }
                        case 0xd3ab8a -> {
                            if (index!=null) index.mapRaster(field.body(),page.fonts.raster,page.fonts.selected);
                            if (sources!=null) page.fonts.remember(page.fonts.raster,at);
                        }
                        case 0xd3abc3 -> {
                            if (index==null) throw new IOException("Missing resource index");
                            index.map(field.body(),page.fonts.selected);
                            if (sources!=null) page.fonts.remember(page.fonts.selected,at);
                            for (int id:page.fonts.raster.keySet()) if (page.fonts.selected.containsKey(id)) throw new IOException("Duplicate font ID");
                        }
                        case 0xd3afc3 -> {
                            if (index==null || !page.environment.ready()) throw new IOException("Missing image context");
                            page.marks.add(index.include(field.body(),page.environment.geometry(),budget));
                        }
                        case 0xd3a8a8,0xd3a9a8,0xd3a8ad,0xd3a9ad,0xd3a8af,0xd3a9af,0xd3eeee,0xd3a090 -> { }
                        default -> throw new IOException("Unsupported preview field "+Integer.toHexString(field.identifier()));
                    }
                } catch (IOException e) { throw new UncheckedIOException(e); }
                finally {
                    if (sources!=null && !replaying && page!=null && before<page.marks.size()
                            && field.identifier()!=0xd3a99b) {
                        long origin=switch(field.identifier()) {
                            case 0xd3a9fb,0xd3a9bb -> object;
                            default -> at;
                        };
                        sources.accept(before,new Source(origin));
                    }
                }
            }
            @Override public void endPage() {
                try { receiver.render(page.finish()); }
                catch (IOException e) { throw new UncheckedIOException(e); }
                page = null;
            }
        };
        var parser=new AfpParser();
        if (index==null) parser.parse(input,listener);
        else parser.parsePage(input,listener);
    }

    private static final class Bindings {
        final HashMap<Integer,PreviewIndex.Font> selected = new HashMap<>();
        final HashMap<Integer,FocaFace> raster = new HashMap<>();
        final HashMap<Integer,Long> mappings = new HashMap<>();
        void remember(java.util.Map<Integer,?> fonts,long at) {
            for (int id:fonts.keySet()) mappings.putIfAbsent(id,at);
        }
    }

    private final class PreviewText extends TextPlacement implements PtocaReader.Trace {
        private record Span(long field,int start) {}
        private final java.util.ArrayList<Span> spans=new java.util.ArrayList<>();
        private final java.util.function.BiConsumer<Integer,Source> sources;
        private final Bindings bindings;
        private final int first;
        private int emitted,bytes,span,localId=-1;
        private String encoding="";

        void payload(long at,int length) {
            if (sources==null || length==0) return;
            spans.add(new Span(at,bytes));
            bytes+=length;
        }

        @Override public void painted(int at,int function) {
            if (sources==null || emitted==resolved.size()) return;
            while (span+1<spans.size() && spans.get(span+1).start()<=at) span++;
            var input=spans.get(span);
            boolean rule=function==0xe4 || function==0xe6;
            sources.accept(first+emitted,new Source(input.field(),at-input.start(),function,
                    rule?-1:localId,rule?-1:bindings.mappings.getOrDefault(localId,-1L),
                    rule?"":function==0x6c?"Glyph IDs":encoding));
            emitted=resolved.size();
        }

        private final PreviewIndex index;
        private final java.util.Map<Integer,PreviewIndex.Font> selected;
        private PreviewIndex.Font active;
        private final java.util.Map<Integer,FocaFace> raster;
        private FocaFace strike,partner;
        private final Options options;
        private boolean shifted;
        private int lead=-1;
        private final DocumentBudget budget;
        PreviewText(PageGeometry geometry,PreviewIndex index,Bindings bindings,DocumentBudget budget,Options options,
                    int first,java.util.function.BiConsumer<Integer,Source> sources) {
            super(geometry.inlineScale(),geometry.baselineScale());
            this.index=index;
            this.bindings=bindings;
            this.sources=sources;
            this.first=first;
            this.selected=bindings.selected;
            this.raster=bindings.raster;
            this.budget=budget;
            this.options=options;
            dimensions(geometry.width(),geometry.height());
        }

        @Override public void selectFont(int id) throws IOException {
            checkShift();
            localId=id;
            active=selected.get(id);
            strike=raster.get(id);
            int other=options.doubleBytePartner(id);
            partner=other==0?null:raster.get(other);
            if (other!=0 && (strike==null || strike.doubleByte() || partner==null || !partner.doubleByte()))
                throw new IOException("Invalid mixed FOCA font pair");
            if (active==null && !raster.containsKey(id) && (!selected.isEmpty() || !raster.isEmpty())) throw new IOException("Unresolved Unicode font ID");
        }

        private String previousOid,previousName;

        @Override public void glyphChain(GlyphChain chain) throws IOException {
            if (inline==null || baseline==null || active==null) throw new IOException("GLC requires positioned Unicode font");
            String oid=chain.oid()==null?previousOid:chain.oid();
            String name=chain.oid()==null?previousName:chain.fontName();
            if (oid==null) throw new IOException("Missing initial GLC identifier");
            String alias=index.physical(active,oid,name);
            for (var p:chain.placements()) {
                var layers=index.glyph(alias,p.glyph(),active,budget);
                if (layers.isEmpty()) continue;
                double x=inline+p.inline()*inlineScale,y=baseline-p.offset()*baselineScale;
                var move=new io.github.carstenartur.afp.model.Transform(1,0,0,1,x,y);
                var turn=io.github.carstenartur.afp.model.Transform.rotation(active.rotation(),0,0);
                for (var layer:layers) resolved.add(new PageModel.Positioned(layer,io.github.carstenartur.afp.model.GraphicsState.INITIAL
                        .concatenate(glyphTransform(y).compose(move).compose(turn))));
            }
            previousOid=oid;
            previousName=name;
            inline+=chain.advance()*inlineScale;
        }

        private Boolean paragraphRtl;

        @Override public void complexText(int flags,int bidi,int glyphs,int alternate,byte[] data) throws IOException {
            if (data.length==0) {
                if ((flags&8)!=0) paragraphRtl=null;
                return;
            }
            if (bidi==32 && glyphs==32) { transparentData(data); return; }
            if (glyphs!=1 || strike!=null || index==null) throw new IOException("UCT requires indexed Unicode text");
            unicode(data,flags,bidi,alternate,false);
        }

        private void unicode(byte[] data,int flags,int bidi,int alternate,boolean transparent) throws IOException {
            if (inline==null || baseline==null) throw new IOException("Missing Unicode position");
            encoding="UTF-16BE";
            String run=StandardCharsets.UTF_16BE.newDecoder().decode(ByteBuffer.wrap(data)).toString();
            if ((flags&128)==0) run=index.normalize(run);
            boolean rtl=switch (bidi) {
                case 2 -> index.rtl(run);
                case 0x12 -> paragraphRtl!=null?paragraphRtl:index.rtl(run);
                case 4 -> false;
                case 5 -> true;
                default -> throw new IOException("Unsupported UCT paragraph direction");
            };
            var font=active==null?new PreviewIndex.Font("sans-serif",size,0):active;
            // Keep the entire run intact for native bidi resolution, substitutions and mark placement.
            String isolated=(rtl?"\u2067":"\u2066")+run+"\u2069";
            // TRN uses nominal advances. Keep complex and vertical runs intact.
            boolean nominal=transparent && font.rotation()==0 && run.length()<=128;
            for (int i=0;nominal && i<run.length();i++) nominal=run.charAt(i)>=32 && run.charAt(i)<=126;
            double width=0;
            if (nominal) {
                for (int i=0;i<run.length();i++) width+=index.measure(font,run.substring(i,i+1));
            } else width=index.measure(font,isolated);
            if (!Double.isFinite(width) || width<0) throw new IOException("Invalid browser advance");
            boolean useAlternate=rtl && (flags&64)!=0;
            if (useAlternate && (flags&32)==0 && alternate<0) throw new IOException("Invalid absolute UCT position");
            double target=useAlternate?alternate*inlineScale+((flags&32)!=0?inline:0):inline;
            double x=useAlternate?target-width:target;
            boolean vertical=font.rotation()%180!=0;
            if (font.rotation()==90 || font.rotation()==180) x+=width;
            var mark=text(x,baseline,isolated,vertical?"Vertical"+font.alias():font.alias(),font.size(),nominal);
            if (font.rotation()==0) addMark(mark);
            else {
                var rotation=io.github.carstenartur.afp.model.Transform.rotation(font.rotation(),x,baseline);
                var state=io.github.carstenartur.afp.model.GraphicsState.INITIAL.concatenate(glyphTransform(baseline).compose(rotation));
                resolved.add(new PageModel.Positioned(mark,state));
            }
            if ((flags&16)==0) inline=useAlternate?target:target+width;
            paragraphRtl=rtl;
        }

        @Override public void endTransparentRun() throws IOException {
            if (lead>=0) throw new IOException("Incomplete mixed FOCA character");
        }

        void checkShift() throws IOException {
            if (shifted) throw new IOException(lead<0?"Missing FOCA shift-in":"Incomplete mixed FOCA character");
        }

        private void mixed(int value) throws IOException {
            if (value==14 || value==15) {
                if (lead>=0 || shifted==(value==14)) throw new IOException("Invalid FOCA shift sequence");
                shifted=value==14;
            } else if (!shifted) place(strike,value);
            else if (lead<0) lead=value;
            else {
                place(partner,(lead<<8)|value);
                lead=-1;
            }
        }

        private void place(FocaFace face,int code) throws IOException {
            var glyph=face.resolve(code,spaceSet?variableSpaceIncrement:null);
            if (glyph.mask()!=null) {
                if (glyph.mask() instanceof PageModel.Image image) budget.reserveRaster(image.pixelWidth(),image.pixelHeight());
                if (glyph.mask() instanceof PageModel.Path path) budget.reserveOutlineSegments(path.segments().size());
                var move=new io.github.carstenartur.afp.model.Transform(1,0,0,1,inline,baseline);
                var mark=new PageModel.Positioned(tint(glyph,0),io.github.carstenartur.afp.model.GraphicsState.INITIAL
                        .concatenate(glyphTransform(baseline).compose(move)));
                String unicode=face.unicode(code);
                if (!unicode.isEmpty()) {
                    budget.reserveEncodedBytes(4*unicode.length());
                    options.label(mark,unicode);
                }
                resolved.add(mark);
            }
            inline+=glyph.advance();
        }

        @Override public void transparentData(byte[] data) throws IOException {
            if (inline==null || baseline==null) throw new IOException("Missing preview text position");
            if (strike!=null) {
                encoding="FOCA (code page unknown)";
                if (partner==null) {
                    for (int code:strike.codes(data)) place(strike,code);
                } else {
                    for (byte value:data) mixed(value&255);
                }
                return;
            }
            if (active!=null) { unicode(data,0,2,0,true); return; }
            encoding="fallback";
            var value=new StringBuilder(data.length);
            for (byte b:data) value.append(codePage.charAt(b&255));
            logicalText(value.toString(),"monospace",size,run->OptionalDouble.of(run.length()*advance));
        }
    }
}
