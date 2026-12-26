package io.github.carstenartur.afp;

import java.io.IOException;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Parsed fixed-width resource; usage flags and default glyph are retained, not applied. */
public record FocaCodePageResource(FocaCodePageControl control,
                                   Map<Integer, FocaCodePageIndex.Entry> entries) {
    public FocaCodePageResource {
        Objects.requireNonNull(control);
        entries = Map.copyOf(entries);
    }

    public Optional<FocaCodePageIndex.Entry> lookup(int code) {
        if (code < 0 || code > (control.codeWidth()==2?65535:255)) throw new IllegalArgumentException("Invalid code");
        return Optional.ofNullable(entries.get(code));
    }

    /** A zero count explicitly leaves this code unmapped. Defaults apply only to absent codes. */
    public String unicode(int code) {
        var entry=lookup(code).orElse(null);
        return entry==null ? control.defaultUnicode() : entry.unicode();
    }

    int[] codes(byte[] data) throws IOException {
        return decode(data,control.codeWidth());
    }

    static int[] decode(byte[] data,int width) throws IOException {
        if (data.length%width!=0) throw new IOException("Truncated double-byte FOCA character");
        int[] values=new int[data.length/width];
        for (int i=0,p=0;i<values.length;i++) {
            int code=data[p++]&255;
            if (width==2) code=(code<<8)|(data[p++]&255);
            values[i]=code;
        }
        return values;
    }

    public static final class Builder {
        private FocaCodePageControl control;
        private final FocaCodePageIndex.Builder index = new FocaCodePageIndex.Builder();

        public void control(byte[] body) throws IOException {
            if (control != null) throw new IOException("Duplicate CPC");
            control = FocaCodePageControl.parse(body);
        }

        public void index(byte[] body) throws IOException {
            if (control == null) throw new IOException("CPI before CPC");
            index.add(body, control.groupLength());
        }

        public FocaCodePageResource finish() throws IOException {
            if (control == null || index.snapshot().isEmpty())
                throw new IOException("Incomplete code page resource");
            return new FocaCodePageResource(control, index.snapshot());
        }
    }
}
