package io.github.carstenartur.afp;

import java.io.IOException;
import io.github.carstenartur.afp.render.PageModel;

/** Strict initial IOCA content reader. Only explicitly registered encodings are accepted. */
class IocaDecoder implements IocaParameterReader.Listener {
    private final io.github.carstenartur.afp.model.RasterLimits limits;
    private final io.github.carstenartur.afp.model.RasterCodecRegistry<IocaImageEncoding> codecs;
    private io.github.carstenartur.afp.model.DocumentBudget budget;
    private IocaImageSize size, presentation;
    private CmykTiles tile;
    private long offset;
    private CmykTransform transform;
    void cmyk(CmykTransform value) { transform=value; }
    void presentation(IocaImageSize descriptor) { presentation=descriptor; }
    private IocaImageEncoding encoding;
    private IocaImageContent content;
    private enum State { INITIAL, SEGMENT, CONTENT, CONTENT_ENDED, SEGMENT_ENDED }
    private State state=State.INITIAL;
    private boolean ideSeen;
    private int ideSize=1;
    private byte[] ideStructure;
    IocaImageSize imageSize() { return size; }
    IocaDecoder(io.github.carstenartur.afp.model.RasterLimits limits,
            io.github.carstenartur.afp.model.RasterCodecRegistry<IocaImageEncoding> codecs) {
        this.limits=java.util.Objects.requireNonNull(limits);
        this.codecs=java.util.Objects.requireNonNull(codecs);
    }
    void suppliedSize(IocaImageSize supplied) {
        size=supplied;
        if (supplied!=null) encoding=new IocaImageEncoding(3,1);
    }
    void documentBudget(io.github.carstenartur.afp.model.DocumentBudget budget) {
        if(state!=State.INITIAL) throw new IllegalStateException("Image already started");
        this.budget=java.util.Objects.requireNonNull(budget);
    }
    @Override public void parameter(int id,byte[] body) throws IOException {
        long start=offset;
        offset+=body.length+(id>255?4L:2L);
        if (tile!=null && state==State.CONTENT && id!=0x93) {
            tile.accept(id,body,start);
            return;
        }
        switch(id) {
            case 0xfebb -> {
                if (state!=State.CONTENT || size!=null || encoding!=null || ideSeen || ideStructure!=null
                        || presentation==null || budget==null)
                    throw new IOException("Unsupported tile table");
                size=presentation;
                tile=new CmykTiles(body,size,limits,budget,transform);
            }
            case 0x70 -> {
                if(state!=State.INITIAL || body.length>4) throw new IOException("Unexpected begin segment");
                state=State.SEGMENT;
            }
            case 0x71 -> {
                if(state!=State.CONTENT_ENDED || body.length!=0) throw new IOException("Unexpected end segment");
                state=State.SEGMENT_ENDED;
            }
            case 0x96 -> {
                if(state!=State.CONTENT || ideSeen || content!=null || body.length!=1 || (body[0]!=1 && body[0]!=8 && body[0]!=24)) throw new IOException("Unsupported IDE size");
                ideSeen=true; ideSize=Byte.toUnsignedInt(body[0]);
            }
            case 0x9b -> {
                if(state!=State.CONTENT || ideStructure!=null || content!=null || body.length<6 || body.length>9)
                    throw new IOException("Invalid IDE structure");
                ideStructure=body.clone();
            }
            case 0x91 -> {
                if(state!=State.SEGMENT || body.length!=1 || body[0]!=(byte)0xff) throw new IOException("Unexpected begin image content");
                state=State.CONTENT;
            }
            case 0x94 -> {
                if(state!=State.CONTENT || size!=null || content!=null) throw new IOException("Unexpected image size");
                size=IocaImageSize.read(body);
            }
            case 0x97 -> {
                if (state!=State.CONTENT || content!=null || body.length!=1 || body[0]!=0)
                    throw new IOException("Unsupported retired image LUT identifier");
            }
            case 0x95 -> {
                if(state!=State.CONTENT || encoding!=null || content!=null) throw new IOException("Unexpected image encoding");
                encoding=IocaImageEncoding.read(body);
                codecs.require(encoding);
            }
            case 0xfe92 -> {
                if (body.length==0) throw new IOException("Empty IOCA image data parameter");
                if(state!=State.CONTENT || size==null || encoding==null) throw new IOException("Missing image descriptors");
                if((encoding.compression()==0x80 || encoding.compression()==0x81 || encoding.compression()==0x82) && ideSize!=1) throw new IOException("Unsupported raw IDE size");
                if(encoding.compression()==0x83 && (!ideSeen || (ideSize!=8 && ideSize!=24)))
                    throw new IOException("Unsupported JPEG IDE size");
                if(content==null) {
                    limits.checkDimensions(size.width(),size.height());
                    if(budget!=null) budget.reserveRaster(size.width(),size.height());
                    var codec=codecs.require(encoding);
                    boolean raw=encoding.equals(new IocaImageEncoding(3,1));
                    if(raw && ideSize!=1) codec=rawSampleCodec();
                    else if(ideStructure!=null && raw) throw new IOException("Unsupported bilevel IDE structure");
                    else if(ideStructure!=null && encoding.compression()==0x83) {
                        rawSampleCodec(); // validate description
                        if((ideStructure[0]&0x80)!=0) throw new IOException("Unsupported subtractive JPEG");
                    } else if(ideStructure!=null) throw new IOException("Unsupported compressed IDE structure");
                    content=new IocaImageContent(size.width(),size.height(),codec,limits,raw && ideSize==1);
                }
                if(budget!=null) budget.reserveEncodedBytes(body.length);
                content.append(body);
            }
            case 0x93 -> {
                if(state!=State.CONTENT || (tile==null ? content==null : !tile.closed()) || body.length!=0) throw new IOException("Unexpected end image content");
                state=State.CONTENT_ENDED;
            }
            default -> throw new IOException("Unsupported IOCA parameter: "+Integer.toHexString(id));
        }
    }
    private io.github.carstenartur.afp.model.RasterCodec rawSampleCodec() throws IOException {
        boolean subtractive=false;
        if(ideStructure==null) {
            if(ideSize!=8) throw new IOException("RGB requires explicit IDE structure");
        } else {
            int flags=Byte.toUnsignedInt(ideStructure[0]);
            if((flags & 0x7f)!=0 || ideStructure[2]!=0 || ideStructure[3]!=0 || ideStructure[4]!=0)
                throw new IOException("Unsupported IDE flags");
            subtractive=(flags & 0x80)!=0;
            int model=Byte.toUnsignedInt(ideStructure[1]);
            if(ideSize==8 && (model==0x02 || model==0x12) && ideStructure.length==6
                    && ideStructure[5]==8) { /* Y only */ }
            else if(ideSize==24 && model==1 && ideStructure.length==8
                    && ideStructure[5]==8 && ideStructure[6]==8 && ideStructure[7]==8) { /* RGB */ }
            else throw new IOException("Unsupported IDE color model or component sizes");
        }
        return io.github.carstenartur.afp.model.RawSampleRaster.codec(ideSize/8,subtractive);
    }
    public PageModel.Image finish(double x,double y) throws IOException {
        if(state!=State.SEGMENT_ENDED) throw new IOException("Unclosed image segment");
        return finish(new io.github.carstenartur.afp.model.ObjectArea(x,y,size.pointWidth(),size.pointHeight()));
    }
    public PageModel.Image finish(io.github.carstenartur.afp.model.ObjectArea area) throws IOException {
        if(state!=State.SEGMENT_ENDED) throw new IOException("Unclosed image segment");
        if (tile!=null) return tile.render(area);
        return content.finish(area.x(),area.y(),area.width(),area.height());
    }
}
