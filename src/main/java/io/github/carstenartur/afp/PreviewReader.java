package io.github.carstenartur.afp;

import io.github.carstenartur.afp.render.DocumentReader;
import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.afp.render.PageRenderer;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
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

    /** Explicit document profile. Unpaired fonts retain their native fixed width. */
    public interface Options {
        default int doubleBytePartner(int localId) { return 0; }
        default void label(PageModel.Positioned mark,String unicode) {}
    }

    public void read(InputStream input,PageRenderer receiver,PreviewIndex index,Options options) throws IOException {
        var listener=new AfpListener() {
            private final MatrixBarcode barcode=new MatrixBarcode();
            private FormResources.Page overlays;
            private PageEnvironment environment=new PageEnvironment();
            private final List<PageModel.Mark> marks=new ArrayList<>();
            private PreviewText text;
            private HashMap<Integer,PreviewIndex.Font> selected=new HashMap<>();
            private HashMap<Integer,FocaFace> raster=new HashMap<>();
            private ImageObjectReader image;
            private DocumentBudget budget;
            private PtxStream stream;
            private int depth,fields,controls;

            @Override public void beginPageGroup() {
                if (++depth>64) throw new UncheckedIOException(new IOException("Preview group nesting limit"));
            }
            @Override public void endPageGroup() { depth--; }
            @Override public void beginPage() {
                if (index!=null) overlays=index.forms.new Page();
                environment.beginPage();
                marks.clear();
                controls=0;
                selected.clear();
                raster.clear();
                budget=new DocumentBudget(4_000_000,12_000_000);
            }
            @Override public void field(StructuredField field) {
                try {
                    if (++fields>250000) throw new IOException("Preview field limit");
                    if (field.flags()!=0) throw new IOException("Unsupported field flags in preview");
                    if (barcode.accept(field,marks,budget)) return;
                    switch (field.identifier()) {
                        case 0xd3abd8 -> {
                            if (index==null) throw new IOException("Missing overlay index");
                            overlays.map(field.body());
                        }
                        case 0xd3afd8 -> {
                            if (index==null || !environment.ready()) throw new IOException("Missing overlay context");
                            var outer=environment;
                            var fonts=selected;
                            var strikes=raster;
                            environment=new PageEnvironment();
                            environment.beginPage();
                            selected=new HashMap<>();
                            raster=new HashMap<>();
                            for (var item:overlays.include(field.body())) field(item);
                            environment.endPage();
                            environment=outer;
                            selected=fonts;
                            raster=strikes;
                        }
                        case 0xd3a8c9 -> environment.beginEnvironment();
                        case 0xd3a6af -> environment.descriptor(field);
                        case 0xd3b19b -> environment.textDescriptor(field.body());
                        case 0xd3a9c9 -> environment.endEnvironment();
                        case 0xd3a89b -> {
                            if (!environment.ready()) throw new IOException("Missing preview page geometry");
                            text=new PreviewText(environment.textGeometry(),index,selected,raster,budget,options);
                            stream=new PtxStream(text);
                        }
                        case 0xd3ee9b -> {
                            byte[] data=field.body();
                            controls+=data.length;
                            if (controls>262144) throw new IOException("Preview page text limit");
                            stream.accept(data);
                        }
                        case 0xd3a99b -> {
                            stream.finish();
                            text.checkShift();
                            marks.addAll(text.resolvedMarks());
                            stream=null;
                            text=null;
                        }
                        case 0xd3ab8a -> {
                            if (index!=null) index.mapRaster(field.body(),raster,selected);
                        }
                        case 0xd3abc3 -> {
                            if (index==null) throw new IOException("Missing resource index");
                            index.map(field.body(),selected);
                            for (int id:raster.keySet()) if (selected.containsKey(id)) throw new IOException("Duplicate font ID");
                        }
                        case 0xd3a8fb -> image=index==null?PreviewIndex.image(budget,null):index.image(budget);
                        case 0xd3a9fb -> {
                            marks.add(image.finish());
                            image=null;
                        }
                        case 0xd3a8c7,0xd3a6c3,0xd3acc3,0xd3a66b,0xd3ac6b,0xd3abfb,0xd3a6fb,0xd3a9c7,0xd3eefb ->
                            image.field(field);
                        case 0xd3afc3 -> {
                            if (index==null || !environment.ready()) throw new IOException("Missing image context");
                            marks.add(index.include(field.body(),environment.geometry(),budget));
                        }
                        case 0xd3a8a8,0xd3a9a8,0xd3a8ad,0xd3a9ad,0xd3a8af,0xd3a9af -> { }
                        default -> throw new IOException("Unsupported preview field "+Integer.toHexString(field.identifier()));
                    }
                } catch (IOException e) { throw new UncheckedIOException(e); }
            }
            @Override public void endPage() {
                var geometry=environment.geometry();
                environment.endPage();
                try { receiver.render(new PageModel(geometry.width(),geometry.height(),marks)); }
                catch (IOException e) { throw new UncheckedIOException(e); }
            }
        };
        var parser=new AfpParser();
        if (index==null) parser.parse(input,listener);
        else parser.parsePage(input,listener);
    }

    private final class PreviewText extends TextPlacement {
        private final PreviewIndex index;
        private final java.util.Map<Integer,PreviewIndex.Font> selected;
        private PreviewIndex.Font active;
        private final java.util.Map<Integer,FocaFace> raster;
        private FocaFace strike,partner;
        private final Options options;
        private boolean shifted;
        private int lead=-1;
        private final DocumentBudget budget;
        PreviewText(PageGeometry geometry,PreviewIndex index,java.util.Map<Integer,PreviewIndex.Font> selected,
                java.util.Map<Integer,FocaFace> raster,DocumentBudget budget,Options options) {
            super(geometry.inlineScale(),geometry.baselineScale());
            this.index=index;
            this.selected=selected;
            this.raster=raster;
            this.budget=budget;
            this.options=options;
            dimensions(geometry.width(),geometry.height());
        }

        @Override public void selectFont(int id) throws IOException {
            checkShift();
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
            var mark=new PageModel.Text(x,baseline,isolated,vertical?"Vertical"+font.alias():font.alias(),font.size(),0xff000000,nominal);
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
                var mark=new PageModel.Positioned(glyph.mask(),io.github.carstenartur.afp.model.GraphicsState.INITIAL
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
                if (partner==null) {
                    for (int code:strike.codes(data)) place(strike,code);
                } else {
                    for (byte value:data) mixed(value&255);
                }
                return;
            }
            if (active!=null) { unicode(data,0,2,0,true); return; }
            var value=new StringBuilder(data.length);
            for (byte b:data) value.append(codePage.charAt(b&255));
            logicalText(value.toString(),"monospace",size,run->OptionalDouble.of(run.length()*advance));
        }
    }
}
