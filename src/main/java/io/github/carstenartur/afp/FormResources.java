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
    private String current,medium,overlayName,formEnvironment,formName,segmentName;
    private final Map<String,List<StructuredField>> segments = new HashMap<>();
    private boolean form, segment, standalone, checkBegin, comment;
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
        if (checkBegin) {
            if (id != (form ? 0xd3a8cd : segment ? 0xd3a85f : 0xd3a8df))
                throw new IOException("Wrong resource object type");
            checkBegin = false;
        }
        if (id==0xd3abcc) {
            if (!media.contains(key(field.body(),0))) throw new IOException("Unknown medium map");
            return null;
        }
        if (current == null && id == 0xd3a8cd) {
            if (resource != null) throw new IOException("Incorrect form map wrapper");
            var name = field.body();
            if (name.length != 0 && name.length != 8) throw new IOException("Invalid form map name");
            start(name.length == 0 ? "" : key(name,0), 0xfe);
            standalone = true;
        }
        if (current == null && (id == 0xd3a85f || id == 0xd3a8df)) {
            if (resource != null) throw new IOException("Incorrect resource wrapper");
            start(key(field.body(),0), id == 0xd3a85f ? 0xfb : 0xfc);
            standalone = true;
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
                    if (type==0xfe || type==0xfc || type==0xfb || type==0x92)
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
            if (type==0xfe || type==0xfc || type==0xfb) {
                if (b[8]!=0 || b[9]!=0 || b[11]!=0x21 || type!=0xfb && b.length!=20)
                    throw new IOException("Unsupported form attributes");
                start(key(b,0), type);
                if (segment) comment=comments(b,20);
                checkBegin = true;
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
            finish();
        } else if (id!=0xd3a8ce) {
            byte[] b=field.body();
            if (segment) {
                if (id == 0xd3a85f) {
                    segmentName=key(b,0);
                    comment |= comments(b,8);
                } else if (id == 0xd3a95f) {
                    boolean any = (b.length == 2 || b.length == 8) && b[0] == -1 && b[1] == -1;
                    if (b.length != 0 && !any && (b.length != 8 || !key(b,0).equals(segmentName)))
                        throw new IOException("Page segment name mismatch");
                    if (standalone) finish();
                } else if (id != 0xd3eeee) {
                    if (content.size() >= 4096) throw new IOException("Page segment field limit");
                    content.add(field);
                }
            } else if (form) {
                switch (id) {
                    case 0xd3a8c4,0xd3a9c4,0xd3a688,0xd3a288,0xd3a788 -> { }
                    case 0xd3a8cd -> {
                        if (b.length!=0 && b.length!=8) throw new IOException("Invalid form map name");
                        formName=b.length==0 ? "" : key(b,0);
                    }
                    case 0xd3a9cd -> {
                        if (b.length!=0 && (b.length!=8 || !(b[0]==-1 && b[1]==-1)
                                && !key(b,0).equals(formName)))
                            throw new IOException("Mismatched form map name");
                        if (standalone) finish();
                    }
                    // AFPC-0004-10, pp. 555 and 600. Only the default origin is supported.
                    case 0xd3a6c5 -> {
                        if (!Arrays.equals(b,new byte[]{0,1,0,-1})) throw new IOException("Invalid FGD constant");
                    }
                    case 0xd3acaf -> {
                        if (!Arrays.equals(b,new byte[6])) throw new IOException("Unsupported PGP-1 offset");
                    }
                    // Obsolete BFG/EFG envelope (AFPC-0004-10, pp. 554–555).
                    case 0xd3a8c5 -> {
                        if (b.length!=0 && b.length!=8) throw new IOException("Invalid form environment name");
                        formEnvironment=b.length==0 ? "" : key(b,0);
                    }
                    case 0xd3a9c5 -> {
                        if (b.length!=0 && (b.length!=8 || !(b[0]==-1 && b[1]==-1)
                                && !key(b,0).equals(formEnvironment)))
                            throw new IOException("Mismatched form environment name");
                        formEnvironment=null;
                    }
                    case 0xd3b1af -> {
                        if (b.length==21 && b[0]==0 && b[1]==10 && b[11]==10 && b[20]==1) {
                            for (int i=2;i<20;i++) if (i!=11 && b[i]!=0) throw new IOException("Non-default duplex position");
                            break;
                        }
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
                // Map by the wrapper name but validate EMO against its own BMO.
                if (id==0xd3a8df) overlayName=key(b,0);
                else if (b.length!=0 && !key(b,0).equals(overlayName)) throw new IOException("Overlay name mismatch");
                if (standalone && id==0xd3a9df) finish();
            } else {
                if (content.isEmpty() && id!=0xd3a8c9) throw new IOException("Expected overlay environment");
                if (content.size()>=4096) throw new IOException("Overlay field limit");
                content.add(field);
            }
        }
        return null;
    }

    // Only metadata that cannot affect placement may accompany an empty segment.
    private static boolean comments(byte[] b, int p) throws IOException {
        boolean found=false, encoding=false;
        while (p<b.length) {
            int n=b[p]&255;
            if (n<2 || n>254 || n>b.length-p) throw new IOException("Invalid segment metadata");
            if (b[p+1]==0x65) found=true;
            else if (b[p+1]==1 && n==6 && !encoding) encoding=true;
            else throw new IOException("Unsupported segment metadata");
            p+=n;
        }
        return found;
    }

    private void start(String name, int type) throws IOException {
        if (overlays.size()+segments.size()+media.size()>=4096) throw new IOException("Form resource limit");
        current = name;
        segment = type == 0xfb;
        form = type == 0xfe;
        content = new ArrayList<>();
    }

    private void finish() throws IOException {
        var table = segment ? segments : overlays;
        if (!form && (content.isEmpty() && !(segment && comment) || table.putIfAbsent(current,List.copyOf(content))!=null))
            throw new IOException("Empty or duplicate form resource");
        current = null;
        comment = false;
        segmentName = formName = overlayName = null;
        content = null;
        standalone = false;
    }

    record Inclusion(List<StructuredField> fields, Transform placement) {}

    private static int offset(byte[] data, int p) throws IOException {
        int value = (data[p] << 16) | FontTriplets.u16(data, p + 1);
        if (value < -32768 || value > 32767 || value == -1)
            throw new IOException("Invalid resource origin");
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

        void mapSegments(byte[] b) throws IOException {
            if (b.length < 4 || b.length > 4+127*12 || (b.length-4)%12 != 0 || b[0] != 12)
                throw new IOException("Invalid page segment mapping");
            for (int p=4; p<b.length; p+=12)
                if (!segments.containsKey(key(b,p+4))) throw new IOException("Unknown mapped page segment");
        }

        Inclusion segment(byte[] b, PageGeometry page) throws IOException {
            if (b.length != 14) throw new IOException("Unsupported page segment include");
            var fields = segments.get(key(b,0));
            if (fields == null) throw new IOException("Unknown page segment");
            return expand(fields, new Transform(1,0,0,1,
                    offset(b,8)*page.inlineScale(), offset(b,11)*page.baselineScale()));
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
            return expand(overlays.get(name), placement);
        }

        private Inclusion expand(List<StructuredField> fields, Transform placement) throws IOException {
            for (var field : fields) if ((remaining -= field.encodedLength()) < 0)
                throw new IOException("Resource expansion limit");
            return new Inclusion(fields, placement);
        }
    }
}
