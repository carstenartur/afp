package io.github.carstenartur.afp;

import io.github.carstenartur.afp.model.DocumentBudget;
import io.github.carstenartur.document.raster.PortableJpegDecoder;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/** One IOCA tile, with four ordered uncompressed or grayscale JPEG bands. */
final class CmykTile {
    private static final int[] ORDER = {0x95,0x96,0x98,0x9b};
    private final int width,height;
    private final DocumentBudget budget;
    private final ByteArrayOutputStream encoded = new ByteArrayOutputStream();
    private final byte[][] planes = new byte[4][];
    private int step, band;
    private boolean closed,raw;
    private final boolean allowRaw;

    CmykTile(int width,int height,DocumentBudget budget,boolean allowRaw) {
        this.allowRaw=allowRaw;
        this.width=width;
        this.height=height;
        this.budget = budget;
    }

    void accept(int id, byte[] body) throws IOException {
        if (closed) throw new IOException("Unexpected data after CMYK tile");
        if (step < ORDER.length) {
            if (id != ORDER[step]) throw new IOException("Missing or misplaced tile descriptor");
            switch (id) {
                case 0x95 -> {
                    raw=allowRaw && body.length==2 && body[0]==3;
                    require(body,raw ? 3 : 0x83,1);
                }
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
            if (encoded.size()+n>(raw ? width*height : 1_000_000)) throw new IOException("CMYK band too large");
            budget.reserveEncodedBytes(n);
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
        if (raw && data.length!=0) {
            if (data.length!=width*height) throw new IOException("Incomplete uncompressed CMYK band");
            planes[band-1]=data;
            return;
        }
        try {
            // An empty band denotes an all-zero plane (IOCA Band Image Data).
            planes[band-1]=data.length==0 ? new byte[width*height]
                    : new PortableJpegDecoder().decode(data,width,height,1,0);
        } catch (IllegalArgumentException | IllegalStateException e) {
            throw new IOException("Invalid JPEG in CMYK band "+band,e);
        }
    }

    boolean closed() { return closed; }

    /** Capture the decoded planes before any display transform can touch them. */
    void writeTo(int[] ink,int[] preview,int start,int stride,CmykTransform transform) throws IOException {
        if (!closed) throw new IOException("Unclosed CMYK tile");
        for (int y=0;y<height;y++) {
            for (int x=0;x<width;x++) {
                int i=y*width+x;
                ink[start+y*stride+x]=(planes[0][i]<<24) | ((planes[1][i]&255)<<16)
                        | ((planes[2][i]&255)<<8) | (planes[3][i]&255);
            }
        }
        if (transform==null) return;
        int[] rgb=transform.convert(planes,width,height);
        if (rgb.length!=width*height) throw new IOException("Invalid CMYK conversion size");
        for (int y=0;y<height;y++) System.arraycopy(rgb,y*width,preview,start+y*stride,width);
    }
}
