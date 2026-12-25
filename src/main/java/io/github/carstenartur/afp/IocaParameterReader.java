package io.github.carstenartur.afp;

import java.io.IOException;
import java.util.Arrays;
import java.util.Objects;

/** IOCA short and extended parameter framing, without image semantics. */
public final class IocaParameterReader {
    private IocaParameterReader() {}
    @FunctionalInterface
    public interface Listener {
        void parameter(int identifier,byte[] body) throws IOException;
    }
    public static void read(byte[] bytes,Listener listener) throws IOException {
        Objects.requireNonNull(bytes);
        Objects.requireNonNull(listener);
        int p=0;
        while(p<bytes.length) {
            int id=Byte.toUnsignedInt(bytes[p++]);
            int length;
            if(id==0xfe) {
                if(bytes.length-p<3) throw new IOException("Truncated extended IOCA header");
                id=(id<<8)|Byte.toUnsignedInt(bytes[p++]);
                length=(Byte.toUnsignedInt(bytes[p++])<<8)|Byte.toUnsignedInt(bytes[p++]);
            } else {
                if(p==bytes.length) throw new IOException("Truncated IOCA header");
                length=Byte.toUnsignedInt(bytes[p++]);
            }
            if(length>bytes.length-p) throw new IOException("Truncated IOCA parameter");
            listener.parameter(id,Arrays.copyOfRange(bytes,p,p+length));
            p+=length;
        }
    }
}
