package io.github.carstenartur.afp;

import java.io.IOException;

/** FOCA Reference 06, CPC D3A787, pp. 134–137. FE and FF are format tags. */
public record FocaCodePageControl(String defaultGlyphId, int defaultFlags,
                                  int groupLength, int spaceSection,
                                  int spaceCode, int useFlags, String defaultUnicode) {
    public FocaCodePageControl(String id,int flags,int format,int section,int space,int use) {
        this(id,flags,format,section,space,use,"");
    }

    public int codeWidth() { return groupLength==11 || groupLength==255 ? 2 : 1; }

    static int scalar(byte[] b,int p) throws IOException {
        int value=(b[p]<<24)|((b[p+1]&255)<<16)|((b[p+2]&255)<<8)|(b[p+3]&255);
        if (value<0 || value>0x10ffff || value>=0xd800 && value<=0xdfff)
            throw new IOException("Invalid FOCA Unicode scalar");
        return value;
    }

    public static FocaCodePageControl parse(byte[] body) throws IOException {
        if (body.length!=13 && body.length!=17) throw new IOException("Unsupported CPC length");
        int format=body[9]&255;
        if (format!=254 && format!=255 && (body.length!=13 || format!=10 && format!=11))
            throw new IOException("Unsupported CPC format");
        String id = FocaNames.decode(body,0,8);
        if (id.isBlank() || id.codePoints().anyMatch(Character::isISOControl))
            throw new IOException("Invalid default glyph identifier");
        String unicode=body.length==17?new StringBuilder().appendCodePoint(scalar(body,13)).toString():"";
        return new FocaCodePageControl(id, body[8]&255, format, body[10]&255,body[11]&255,body[12]&255,unicode);
    }
}
