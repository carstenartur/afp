package io.github.carstenartur.afp;


/** Strict initial IOCA content reader. Only explicitly registered encodings are accepted. */
public final class IocaImageReader extends IocaDecoder {
    public IocaImageReader(int maxPixels,boolean oneIsBlack) {
        this(maxPixels,oneIsBlack,null);
    }
    IocaImageReader(int maxPixels,boolean oneIsBlack,IocaImageSize supplied) {
        this(new io.github.carstenartur.afp.model.RasterLimits(maxPixels,maxPixels),
                new io.github.carstenartur.afp.model.RasterCodecRegistry<>(java.util.Map.of(
                new IocaImageEncoding(3,1),io.github.carstenartur.afp.model.BilevelRaster.codec(oneIsBlack),
                new IocaImageEncoding(0x80,1),new io.github.carstenartur.afp.model.CcittGroup3Codec(oneIsBlack,false,false),
                new IocaImageEncoding(0x81,1),new io.github.carstenartur.afp.model.CcittGroup3Codec(oneIsBlack,true,false),
                new IocaImageEncoding(0x82,1),new io.github.carstenartur.afp.model.CcittGroup4Codec(oneIsBlack),
                new IocaImageEncoding(0x83,1),new io.github.carstenartur.afp.model.JpegRasterCodec())));
        suppliedSize(supplied);
    }
    public IocaImageReader(io.github.carstenartur.afp.model.RasterLimits limits,
            io.github.carstenartur.afp.model.RasterCodecRegistry<IocaImageEncoding> codecs) {
        super(limits,codecs);
    }
}
