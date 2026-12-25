package io.github.carstenartur.afp;

import java.io.IOException;
import java.util.Objects;

/** IOCA short and extended parameter framing, without image semantics. */
public final class IocaParameterReader {
    private IocaParameterReader() {}
    @FunctionalInterface
    public interface Listener {
        void parameter(int identifier,byte[] body) throws IOException;
    }
    public static void read(byte[] bytes,Listener listener) throws IOException {
        var stream=new Stream(listener);
        stream.accept(bytes);
        stream.finish();
    }

    /** Reassembles parameters partitioned at arbitrary IPD structured-field boundaries.
     * At most one parameter (65535 bytes) is buffered; completed parameters are dispatched immediately.
     */
    public static final class Stream {
        private final Listener listener;
        private final byte[] header=new byte[4];
        private int headerLength,headerSize=2,bodyLength,identifier;
        private byte[] body;
        private boolean finished;
        public Stream(Listener listener) { this.listener=Objects.requireNonNull(listener); }

        public void accept(byte[] bytes) throws IOException {
            Objects.requireNonNull(bytes);
            if(finished) throw new IOException("IOCA parameter stream closed");
            int p=0;
            while(p<bytes.length) {
                if(body==null) {
                    if(headerLength==0) {
                        headerSize=Byte.toUnsignedInt(bytes[p])==0xfe?4:2;
                    }
                    int n=Math.min(headerSize-headerLength,bytes.length-p);
                    System.arraycopy(bytes,p,header,headerLength,n);
                    p+=n; headerLength+=n;
                    if(headerLength<headerSize) continue;
                    identifier=Byte.toUnsignedInt(header[0]);
                    int size=Byte.toUnsignedInt(header[1]);
                    if(headerSize==4) {
                        identifier=identifier<<8|size;
                        size=Byte.toUnsignedInt(header[2])<<8|Byte.toUnsignedInt(header[3]);
                    }
                    body=new byte[size];
                }
                int n=Math.min(body.length-bodyLength,bytes.length-p);
                System.arraycopy(bytes,p,body,bodyLength,n);
                p+=n; bodyLength+=n;
                if(bodyLength==body.length) {
                    listener.parameter(identifier,body);
                    body=null; bodyLength=0; headerLength=0;
                }
            }
        }

        public void finish() throws IOException {
            if(finished || headerLength!=0 || body!=null)
                throw new IOException("Truncated or closed IOCA parameter stream");
            finished=true;
        }
    }
}
