package io.github.carstenartur.afp;

/** Explicit OpenType Script and LangSys tags for Unicode TRN data. */
record OpenTypeLanguage(int script,int language) {
    static final OpenTypeLanguage DEFAULT=new OpenTypeLanguage(0,0);
    static int tag(String value) {
        if (value.length()<1 || value.length()>4 || !value.chars().allMatch(c->c>=32 && c<=126))
            throw new IllegalArgumentException("Expected a printable OpenType tag of 1–4 characters");
        int tag=0;
        for (int i=0;i<4;i++) tag=(tag<<8) | (i<value.length() ? value.charAt(i) : 32);
        return tag;
    }
}
