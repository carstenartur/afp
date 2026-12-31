// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static javax.imageio.plugins.tiff.BaselineTIFFTagSet.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.plugins.tiff.BaselineTIFFTagSet;
import javax.imageio.plugins.tiff.TIFFDirectory;
import javax.imageio.plugins.tiff.TIFFField;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/** Host codecs. At most one bounded input band is converted at a time. */
final class IocaCompression {
    private IocaCompression() {}

    static byte[] encode(BufferedImage image,boolean fax,float quality) throws IOException {
        var codecs=ImageIO.getImageWritersByFormatName(fax ? "TIFF" : "JPEG");
        while (codecs.hasNext()) {
            ImageWriter codec=codecs.next();
            try {
                // TIFF strip layout and the native TIFF metadata API are JDK-specific.
                if (codec.getClass().getModule()!=ImageIO.class.getModule()) continue;
                var param=codec.getDefaultWriteParam();
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionType(fax ? "CCITT T.6" : "JPEG");
                if (!fax) {
                    param.setCompressionQuality(quality);
                    // IOCA Reference 6.1 p.95 note 3 restricts baseline DCT to 8 bits per IDE.
                    if (image.getType()==BufferedImage.TYPE_INT_RGB)
                        param.setProgressiveMode(ImageWriteParam.MODE_DEFAULT);
                }
                IIOMetadata metadata=null;
                if (fax) {
                    var type=ImageTypeSpecifier.createFromRenderedImage(image);
                    var directory=TIFFDirectory.createFromMetadata(codec.getDefaultImageMetadata(type,param));
                    var tag=BaselineTIFFTagSet.getInstance().getTag(TAG_ROWS_PER_STRIP);
                    directory.addTIFFField(new TIFFField(tag,image.getHeight()));
                    metadata=directory.getAsMetadata();
                }
                var bytes=new ByteArrayOutputStream();
                try (var stream=new MemoryCacheImageOutputStream(bytes)) {
                    codec.setOutput(stream);
                    codec.write(null,new IIOImage(image,null,metadata),param);
                }
                byte[] compressed=bytes.toByteArray();
                return fax ? strip(compressed) : compressed;
            } finally { codec.dispose(); }
        }
        throw new IOException("Missing JDK image encoder");
    }

    /** Extract one continuous Group 4 stream. IOCA does not include TIFF headers. */
    private static byte[] strip(byte[] tiff) throws IOException {
        var readers=ImageIO.getImageReadersByFormatName("TIFF");
        while (readers.hasNext()) {
            var reader=readers.next();
            try (var stream=new MemoryCacheImageInputStream(new ByteArrayInputStream(tiff))) {
                if (reader.getClass().getModule()!=ImageIO.class.getModule()) continue;
                reader.setInput(stream);
                var dir=TIFFDirectory.createFromMetadata(reader.getImageMetadata(0));
                var offsets=dir.getTIFFField(TAG_STRIP_OFFSETS);
                var lengths=dir.getTIFFField(TAG_STRIP_BYTE_COUNTS);
                if (offsets==null || lengths==null || offsets.getCount()!=1 || lengths.getCount()!=1
                        || dir.getTIFFField(TAG_COMPRESSION).getAsInt(0)!=COMPRESSION_CCITT_T_6
                        || dir.getTIFFField(TAG_PHOTOMETRIC_INTERPRETATION).getAsInt(0)!=PHOTOMETRIC_INTERPRETATION_WHITE_IS_ZERO
                        || dir.containsTIFFField(TAG_FILL_ORDER) && dir.getTIFFField(TAG_FILL_ORDER).getAsInt(0)!=1)
                    throw new IOException("Expected one MSB-first Group 4 strip with white at zero");
                int first=offsets.getAsInt(0), length=lengths.getAsInt(0);
                if (first<0 || length<=0 || length>tiff.length-first) throw new IOException("Invalid TIFF strip");
                return Arrays.copyOfRange(tiff,first,first+length);
            } finally { reader.dispose(); }
        }
        throw new IOException("Missing JDK TIFF reader");
    }
}
