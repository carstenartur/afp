package io.github.carstenartur.afp;

/** Explicit OpenType Script and LangSys tags for Unicode text. */
record OpenTypeLanguage(int script,int language,boolean harfBuzz,java.util.Map<String,Integer> features,
        java.util.Map<String,Double> variations,int palette) {
    OpenTypeLanguage(int script,int language,boolean enabled,java.util.Map<String,Integer> features) {
        this(script,language,enabled,features,java.util.Map.of(),-1);
    }
    boolean customPaint() { return !variations.isEmpty() || palette>=0; }
    OpenTypeLanguage {
        variations=java.util.Map.copyOf(variations);
        if (variations.size()>64 || palette< -1 || palette>65535)
            throw new IllegalArgumentException("Invalid font instance");
        variations.forEach((key,value)->{
            if (key.length()!=4 || !Double.isFinite(value) || value< -32768 || value>=32768)
                throw new IllegalArgumentException("Expected a four-byte axis tag and finite design coordinate");
            tag(key);
        });
        features=java.util.Map.copyOf(features);
        if (features.size()>64) throw new IllegalArgumentException("Too many OpenType features");
        features.forEach((key,value)->{
            if (key.length()!=4 || value<0) throw new IllegalArgumentException("Expected a four-byte tag and nonnegative value");
            tag(key);
        });
    }
    OpenTypeLanguage(int script,int language,boolean enabled) { this(script,language,enabled,java.util.Map.of()); }
    OpenTypeLanguage(int script,int language) { this(script,language,false); }
    static final OpenTypeLanguage DEFAULT=new OpenTypeLanguage(0,0);
    static int tag(String value) {
        if (value.length()<1 || value.length()>4 || !value.chars().allMatch(c->c>=32 && c<=126))
            throw new IllegalArgumentException("Expected a printable OpenType tag of 1–4 characters");
        int tag=0;
        for (int i=0;i<4;i++) tag=(tag<<8) | (i<value.length() ? value.charAt(i) : 32);
        return tag;
    }
}
