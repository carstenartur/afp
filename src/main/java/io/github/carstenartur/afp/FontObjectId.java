package io.github.carstenartur.afp;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** MO:DCA Reference 09, pp. 637–638. Protocol identifier only, never a trust decision. */
final class FontObjectId {
    private FontObjectId() {}

    static String of(byte[] bytes) {
        try {
            return encode(MessageDigest.getInstance("MD5").digest(bytes),bytes.length);
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    static String encode(byte[] fingerprint,int length) {
        var body=new ByteArrayOutputStream();
        body.writeBytes(HexFormat.of().parseHex("2b1200040105"));
        component(body,new BigInteger(1,fingerprint));
        component(body,BigInteger.valueOf(length));
        body.writeBytes(new byte[3]);
        return "06"+HexFormat.of().toHexDigits((byte)body.size())+HexFormat.of().formatHex(body.toByteArray());
    }

    private static void component(ByteArrayOutputStream body,BigInteger value) {
        for (int i=Math.max(0,(value.bitLength()-1)/7);i>=0;i--)
            body.write((value.shiftRight(i*7).intValue()&127) | (i==0 ? 0 : 128));
    }
}
