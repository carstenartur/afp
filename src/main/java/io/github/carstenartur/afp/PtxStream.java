package io.github.carstenartur.afp;

import java.io.IOException;
import java.util.Arrays;

/** Frame complete chains across PTX fields without replaying earlier controls. */
final class PtxStream {
    private static final int LIMIT=1<<20;
    private byte[] pending=new byte[256];
    private int size,control=2,consumed;
    private final PtocaReader.Runs runs=new PtocaReader.Runs();
    private final PtocaReader.Listener listener;

    PtxStream(PtocaReader.Listener listener) { this.listener=listener; }

    void accept(byte[] bytes) throws IOException {
        for (byte value:bytes) {
            if (size==LIMIT) throw new IOException("PTOCA chain exceeds 1 MiB");
            if (size==pending.length) pending=Arrays.copyOf(pending,size*2);
            pending[size++]=value;
            if (size==2 && (pending[0]!=0x2b || pending[1]!=(byte)0xd3))
                throw new IOException("Missing PTOCA prefix");
            if (size<control+2) continue;
            int n=Byte.toUnsignedInt(pending[control]);
            int type=Byte.toUnsignedInt(pending[control+1]);
            if (n<2) throw new IOException("Invalid PTOCA length");
            int end=control+n;
            if (size<end) continue;
            if (type==0x6a) {
                if (n!=16) throw new IOException("Invalid UCT length");
                end+=Byte.toUnsignedInt(pending[control+4])*256+Byte.toUnsignedInt(pending[control+5]);
                if (size<end) continue;
            }
            if ((type&1)!=0) control=end;
            else {
                PtocaReader.read(Arrays.copyOf(pending,size),listener,runs,consumed);
                consumed+=size;
                size=0;
                control=2;
            }
        }
    }

    void finish() throws IOException {
        if (size!=0) throw new IOException("Incomplete PTOCA chain at EPT");
        runs.flush(listener);
    }
}
