package io.github.carstenartur.afp;

import io.github.carstenartur.afp.model.DocumentBudget;
import io.github.carstenartur.afp.model.ObjectArea;
import io.github.carstenartur.afp.model.RasterLimits;
import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.document.raster.PortableJpegDecoder;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/** One origin-aligned IOCA tile covering the IDD, with four ordered grayscale JPEG bands. */
final class CmykTile {
    private static final int[] ORDER = {0x8c,0xb5,0xb6,0x95,0x96,0x98,0x9b};
    private final IocaImageSize space;
    private final RasterLimits limits;
    private final DocumentBudget budget;
    private final ByteArrayOutputStream encoded = new ByteArrayOutputStream();
    private final byte[][] planes = new byte[4][];
    private int step, width, height, band, total;
    private boolean closed;

    CmykTile(IocaImageSize space, RasterLimits limits, DocumentBudget budget) {
        this.space = space;
        this.limits = limits;
        this.budget = budget;
    }

    void accept(int id, byte[] body) throws IOException {
        if (closed) throw new IOException("Unexpected data after CMYK tile");
        if (step < ORDER.length) {
            if (id != ORDER[step]) throw new IOException("Missing or misplaced tile descriptor");
            switch (id) {
                case 0x8c -> require(body);
                case 0xb5 -> require(body,0,0,0,0,0,0,0,0);
                case 0xb6 -> {
                    if (body.length != 9 || body[0]!=0 || body[1]!=0 || body[4]!=0 || body[5]!=0)
                        throw new IOException("Unsupported tile dimensions");
                    width = FontTriplets.u16(body,2);
                    height = FontTriplets.u16(body,6);
                    int scale = body[8];
                    if ((scale!=1 && scale!=2) || width*scale!=space.width() || height*scale!=space.height()
                            || (long)width*height > 1_000_000)
                        throw new IOException("Expected one full-coverage JPEG tile");
                    limits.checkDimensions(width,height);
                    budget.reserveRaster(width,height);
                }
                case 0x95 -> require(body,0x83,1);
                case 0x96 -> require(body,32);
                case 0x98 -> require(body,4,8,8,8,8);
                case 0x9b -> require(body,0,4,0,0,0,8,8,8,8);
            }
            step++;
        } else if (id==0xfe9c) {
            if (body.length<3 || body[1]!=0 || body[2]!=0 || body[0]<1 || body[0]>4)
                throw new IOException("Invalid CMYK band header");
            int next = body[0];
            if (next==band+1) {
                if (band!=0) finishBand();
                band=next;
            } else if (next!=band || encoded.size()==0 || body.length==3) {
                throw new IOException("Invalid CMYK band sequence");
            }
            int n=body.length-3;
            limits.checkAppend(total,n);
            if (encoded.size()+n>1_000_000) throw new IOException("JPEG band too large");
            budget.reserveEncodedBytes(n);
            total+=n;
            encoded.write(body,3,n);
        } else if (id==0x8d && band==4 && body.length==0) {
            finishBand();
            closed=true;
        } else throw new IOException("Incomplete or unexpected CMYK tile");
    }

    private static void require(byte[] body, int... values) throws IOException {
        if (body.length!=values.length) throw new IOException("Invalid tile parameter length");
        for (int i=0;i<values.length;i++) if ((body[i]&255)!=values[i])
            throw new IOException("Unsupported tile parameter");
    }

    private void finishBand() throws IOException {
        byte[] data=encoded.toByteArray();
        encoded.reset();
        try {
            // An empty band denotes an all-zero plane (IOCA Band Image Data).
            planes[band-1]=data.length==0 ? new byte[width*height]
                    : new PortableJpegDecoder().decode(data,width,height,1,0);
        } catch (IllegalArgumentException | IllegalStateException e) {
            throw new IOException("Invalid JPEG in CMYK band "+band,e);
        }
    }

    boolean closed() { return closed; }

    PageModel.Image render(ObjectArea area) throws IOException {
        if (!closed) throw new IOException("Unclosed CMYK tile");
        int[] pixels=new int[width*height];
        // Device CMYK preview without an output profile.
        for (int i=0;i<pixels.length;i++) {
            int white=255-(planes[3][i]&255);
            int rgb=0xff;
            for (int c=0;c<3;c++) rgb=(rgb<<8) | ((255-(planes[c][i]&255))*white+127)/255;
            pixels[i]=rgb;
        }
        return new PageModel.Image(area.x(),area.y(),area.width(),area.height(),width,height,pixels);
    }
}
