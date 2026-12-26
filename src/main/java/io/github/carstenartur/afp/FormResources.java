package io.github.carstenartur.afp;

import io.github.carstenartur.afp.model.DocumentBudget;
import java.io.IOException;
import io.github.carstenartur.afp.model.Transform;
import java.util.*;

/** Print-file scope. Retain overlays until their fonts have been indexed. */
final class FormResources {
    private final Map<String,List<StructuredField>> overlays=new HashMap<>();
    private final Set<String> media=new HashSet<>();
    private final DocumentBudget budget;
    private String current,medium;
    private boolean form;
    private List<StructuredField> content;
    private byte[] resource;

    FormResources(DocumentBudget budget) { this.budget=budget; }

    static String key(byte[] b,int at) throws IOException {
        if (b.length-at<8) throw new IOException("Missing resource identifier");
        var name=new StringBuilder(8);
        for (int i=at;i<at+8;i++) name.append((char)(b[i]&255));
        return name.toString();
    }

    // Normalize only the envelope for existing readers. Source offsets stay unchanged.
    StructuredField route(StructuredField field) throws IOException {
        int id=field.identifier();
        if (id==0xd3abcc) {
            if (!media.contains(key(field.body(),0))) throw new IOException("Unknown medium map");
            return null;
        }
        if (id==0xd3a8ce) {
            byte[] b=field.body();
            resource=Arrays.copyOf(b,8);
            int type=-1;
            for (int p=10;p<b.length;) {
                int n=b[p]&255;
                if (n<2 || n>b.length-p) throw new IOException("Bad resource triplet");
                if (b[p+1]==0x21) {
                    if (type>=0 || n!=10) throw new IOException("Invalid resource type");
                    type=b[p+2]&255;
                    if (type==0xfe || type==0xfc || type==0x92)
                        for (int i=p+3;i<p+n;i++) if (b[i]!=0) throw new IOException("Unsupported resource attributes");
                    if (p!=10 && type==0x92) {
                        System.arraycopy(b,10,b,20,p-10);
                        Arrays.fill(b,10,20,(byte)0);
                        b[10]=10; b[11]=0x21; b[12]=(byte)type;
                        field=new StructuredField(id,field.flags(),field.reserved(),b);
                    }
                }
                p+=n;
            }
            if (type==0xfe || type==0xfc) {
                if (overlays.size()+media.size()>=4096) throw new IOException("Form resource limit");
                if (b.length!=20 || b[8]!=0 || b[9]!=0) throw new IOException("Unsupported form attributes");
                current=key(b,0);
                form=type==0xfe;
                content=new ArrayList<>();
            }
        }
        if (id==0xd3a9ce && resource!=null) {
            byte[] b=field.body();
            if (b.length==0) field=new StructuredField(id,0,field.reserved(),resource);
            else if (!key(b,0).equals(key(resource,0))) throw new IOException("Resource name mismatch");
            resource=null;
        }
        if (current==null) return field;
        budget.reserveEncodedBytes(field.encodedLength());
        if (id==0xd3a9ce) {
            if (!form && (content.isEmpty() || overlays.putIfAbsent(current,List.copyOf(content))!=null))
                throw new IOException("Duplicate overlay");
            current=null;
            content=null;
        } else if (id!=0xd3a8ce) {
            byte[] b=field.body();
            if (form) {
                switch (id) {
                    case 0xd3a8cd,0xd3a9cd,0xd3a8c4,0xd3a9c4,0xd3a688,0xd3a288,0xd3a788 -> { }
                    case 0xd3b1af -> {
                        if (b.length!=11 || b[0]!=1 || b[1]!=10) throw new IOException("Unsupported page group position");
                        for (int i=2;i<b.length;i++) if (b[i]!=0) throw new IOException("Non-default page position");
                    }
                    case 0xd3a8cc -> {
                        if (media.size()>=4096) throw new IOException("Medium map limit");
                        medium=key(b,0);
                    }
                    case 0xd3a9cc -> {
                        if ((b.length!=0 && !key(b,0).equals(medium)) || !media.add(medium)) throw new IOException("Invalid medium map");
                    }
                    default -> throw new IOException("Unexpected form map content");
                }
            } else if (id==0xd3a8df || id==0xd3a9df) {
                if ((id==0xd3a8df || b.length!=0) && !current.equals(key(b,0))) throw new IOException("Overlay name mismatch");
            } else {
                if (content.isEmpty() && id!=0xd3a8c9) throw new IOException("Expected overlay environment");
                if (content.size()>=4096) throw new IOException("Overlay field limit");
                content.add(field);
            }
        }
        return null;
    }

    record Inclusion(List<StructuredField> fields, Transform placement) {}

    private static int offset(byte[] data, int p) throws IOException {
        int value = (data[p] << 16) | FontTriplets.u16(data, p + 1);
        if (value < -32768 || value > 32767 || value == -1)
            throw new IOException("Invalid overlay origin");
        return value;
    }

    final class Page {
        private final Map<Integer,String> mapped = new HashMap<>();
        private int remaining = 262144;

        void map(byte[] b) throws IOException {
            if (b.length == 0 || b.length % 18 != 0 || b.length > 254 * 18)
                throw new IOException("Invalid overlay mapping length");
            for (int p = 0; p < b.length; p += 18) {
                if (FontTriplets.u16(b, p) != 18) throw new IOException("Unsupported overlay group");
                int local = b[p+2] == 4 ? p+2 : p+14;
                int fqn = local == p+2 ? p+6 : p+2;
                if (b[local] != 4 || b[local+1] != 0x24 || b[local+2] != 2
                        || b[local+3] == 0 || b[local+3] == -1 || b[fqn] != 12
                        || b[fqn+1] != 2 || b[fqn+2] != (byte)0x84 || b[fqn+3] != 0)
                    throw new IOException("Unsupported overlay mapping");
                String name = key(b, fqn+4);
                if (!overlays.containsKey(name) || mapped.putIfAbsent(b[local+3]&255, name) != null)
                    throw new IOException("Unknown or duplicate overlay mapping");
            }
        }

        Inclusion include(byte[] b, PageGeometry page) throws IOException {
            String name = key(b, 0);
            if ((b.length != 14 && b.length != 16) || !mapped.containsValue(name))
                throw new IOException("Unmapped overlay or unsupported include");
            int orientation = b.length == 14 ? 0 : FontTriplets.u16(b, 14);
            if (orientation % 0x2d00 != 0 || orientation > 0x8700)
                throw new IOException("Invalid overlay orientation");
            double x = offset(b, 8) * page.inlineScale();
            double y = offset(b, 11) * page.baselineScale();
            var placement = new Transform(1, 0, 0, 1, x, y);
            if (orientation != 0)
                placement = placement.compose(Transform.rotation(90 * (orientation / 0x2d00), 0, 0));
            var fields = overlays.get(name);
            for (var field : fields) if ((remaining -= field.encodedLength()) < 0)
                throw new IOException("Overlay expansion limit");
            return new Inclusion(fields, placement);
        }
    }
}
