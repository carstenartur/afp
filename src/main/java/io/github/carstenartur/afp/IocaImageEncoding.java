package io.github.carstenartur.afp;

import java.io.IOException;

/** Raw encoding descriptor; unsupported encodings are never silently decoded as raw pixels. */
public record IocaImageEncoding(int compression,int recording) {
    public static IocaImageEncoding read(byte[] body) throws IOException {
        if(body.length!=2) throw new IOException("Unsupported IOCA encoding descriptor length");
        return new IocaImageEncoding(Byte.toUnsignedInt(body[0]),Byte.toUnsignedInt(body[1]));
    }
    public void requireUncompressedRowAligned() throws IOException {
        if(compression!=0x03 || recording!=0x01)
            throw new IOException("Unsupported IOCA compression or recording: "+compression+"/"+recording);
    }
}
