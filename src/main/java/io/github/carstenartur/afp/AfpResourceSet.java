// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.Charset;
import java.util.*;

/**
 * Dependency closure for the supported AFP print-file resources. Names are
 * interpreted in the same namespaces as the readers. The caller supplies
 * structurally checked fields and discards this instance on a scan error.
 * Only library fields and distinct references are retained across pages.
 */
final class AfpResourceSet {
    private static final int BRG=0xd3a8c6, ERG=0xd3a9c6, BRS=0xd3a8ce, ERS=0xd3a9ce;
    private static final int IMAGE=6, SET=0x40, CODE_PAGE=0x41, CODED=0x42, OBJECT=0x92,
            SEGMENT=0xfb, OVERLAY=0xfc, FORM=0xfe, MEMBER=256, MEDIUM=257;
    private static final Charset NAMES=Charset.forName("IBM037");
    private record Key(int type,String name) {}
    private static final class Resource {
        final List<StructuredField> fields=new ArrayList<>();
        final Set<Key> dependencies=new LinkedHashSet<>();
    }

    private final Map<Key,Resource> index=new HashMap<>();
    private final List<Resource> resources=new ArrayList<>();
    private final Set<Key> roots=new LinkedHashSet<>();
    private int remainingBytes=32_000_000, remainingFields=100_000, remainingLinks=100_000;
    private ResourceGroupName group;
    private Resource current;
    private int bareEnd;
    private Resource form;
    private ByteArrayOutputStream tagFragments;

    void add(AfpResourceLibrary library) throws IOException {
        complete();
        library.apply(new AfpListener() {
            @Override public void field(StructuredField f) {
                try { read(f,true); }
                catch (IOException e) { throw new UncheckedIOException(e); }
            }
        });
        complete();
    }

    void accept(StructuredField f) throws IOException { read(f,false); }

    private void complete() throws IOException {
        if (group!=null || current!=null) throw new IOException("Incomplete AFP resource group");
        if (tagFragments!=null) throw new IOException("Incomplete TLE");
    }

    private void read(StructuredField f,boolean external) throws IOException {
        int id=f.identifier();
        if (id==0xd3a090) localTag(f);
        else if (tagFragments!=null) throw new IOException("Interrupted TLE");
        if (id==0xd3eeee && current==null) return;
        if (f.flags()!=0 && !f.isNonPrinting()) throw new IOException("Unsupported resource scan flags");
        if (id==BRG) {
            complete();
            group=new ResourceGroupName(f.body());
        } else if (id==ERG) {
            if (group==null || current!=null) throw new IOException("Unexpected ERG");
            group.checkEnd(f.body());
            group=null;
        } else if (id==BRS) {
            if (group==null || current!=null) throw new IOException("Unexpected BRS");
            current=new Resource();
            append(f);
        } else if (id==ERS) {
            if (current==null || bareEnd!=0) throw new IOException("Unexpected ERS");
            append(f);
            register();
        } else if (current!=null) {
            append(f);
            if (id==bareEnd && bareEnd!=0) {
                append(new StructuredField(ERS,0,0,Arrays.copyOf(current.fields.getFirst().body(),8)));
                bareEnd=0;
                register();
            }
        } else if (external || group!=null) {
            // AfpResourceLibrary already wraps standalone FOCA objects.
            int type=switch (id) {
                case 0xd3a8df -> OVERLAY;
                case 0xd3a85f -> SEGMENT;
                case 0xd3a8cd -> FORM;
                default -> throw new IOException("Unsupported unwrapped AFP resource");
            };
            byte[] body=f.body();
            if (body.length<8 && !(type==FORM && body.length==0)) throw new IOException("Missing resource name");
            byte[] header=Arrays.copyOf(body.length==0 ? "FORM0001".getBytes(NAMES) : Arrays.copyOf(body,8),20);
            header[10]=10; header[11]=0x21; header[12]=(byte)type;
            current=new Resource();
            bareEnd=id+0x100;
            append(new StructuredField(BRS,0,0,header));
            append(f);
        } else {
            references(f,roots);
        }
    }

    private void append(StructuredField f) throws IOException {
        if (--remainingFields<2 || (remainingBytes-=f.encodedLength())<34)
            throw new IOException("AFP resource field or byte limit");
        current.fields.add(f);
    }

    private void bind(int type,String name) throws IOException {
        if (index.size()>=100_000 || index.putIfAbsent(new Key(type,name),current)!=null)
            throw new IOException("Duplicate AFP resource name or name limit");
    }

    private void register() throws IOException {
        var fields=current.fields;
        byte[] header=fields.getFirst().body();
        if (fields.size()<4 || header.length<20 || header[8]!=0 || header[9]!=0)
            throw new IOException("Incomplete AFP resource");
        int kind=-1, position=-1;
        for (int p=10;p<header.length;) {
            int n=header[p]&255;
            if (n<2 || n>header.length-p) throw new IOException("Invalid BRS triplet");
            if (header[p+1]==0x21) {
                if (kind!=-1 || n!=10) throw new IOException("Invalid BRS type");
                kind=header[p+2]&255;
                position=p;
            }
            p+=n;
        }
        byte[] end=fields.getLast().body();
        if (end.length!=0 && !FormResources.key(header,0).equals(FormResources.key(end,0)))
            throw new IOException("Mismatched resource wrapper");
        int begin=switch (kind) {
            case SET -> 0xd3a889;
            case CODE_PAGE -> 0xd3a887;
            case CODED -> 0xd3a88a;
            case IMAGE -> 0xd3a8fb;
            case OBJECT -> 0xd3a892;
            case SEGMENT -> 0xd3a85f;
            case OVERLAY -> 0xd3a8df;
            case FORM -> 0xd3a8cd;
            default -> throw new IOException("Unsupported BRS type");
        };
        int i=1;
        while (fields.get(i).identifier()==0xd3eeee) i++;
        if (fields.get(i).identifier()!=begin) throw new IOException("BRS type and resource disagree");
        if (kind==FORM) {
            // First medium map is the document default, even with no IMM.
            if (form!=null) throw new IOException("Ambiguous default form map");
            form=current;
            for (var item:fields) if (item.identifier()==0xd3a8cc) bind(MEDIUM,FormResources.key(item.body(),0));
        } else if (kind==OBJECT && !(position==10 && JpegResources.descriptor(header,20))) {
            if (position!=10) {
                System.arraycopy(header,10,header,20,position-10);
            }
            var reference=FontTriplets.parse(header,20,header.length,1);
            for (var member:reference.links().entrySet()) {
                bind(MEMBER,FontLibrary.key(member.getKey()));
                for (String link:member.getValue()) need(current.dependencies,MEMBER,FontLibrary.key(link));
            }
        } else {
            bind(kind,kind==SEGMENT || kind==OVERLAY ? FormResources.key(header,0) : ImageInclude.name(header));
        }
        for (var item:fields) references(item,current.dependencies);
        resources.add(current);
        current=null;
    }

    private void need(Set<Key> target,int type,String name) throws IOException {
        if (target.add(new Key(type,name)) && --remainingLinks<0)
            throw new IOException("AFP dependency limit");
    }

    private void references(StructuredField f,Set<Key> target) throws IOException {
        int id=f.identifier();
        switch (id) {
            case 0xd3abcc -> need(target,MEDIUM,FormResources.key(f.body(),0));
            case 0xd3afd8 -> need(target,OVERLAY,FormResources.key(f.body(),0));
            case 0xd3af5f -> need(target,SEGMENT,FormResources.key(f.body(),0));
            case 0xd3afc3 -> {
                // Reuse the renderer's closed IOB profile. Unit scale suffices here:
                // the placement is discarded and no image pixels are decoded.
                var include=ImageInclude.read(f.body(),new PageGeometry(1,1,1,1));
                need(target,include.jpeg() ? OBJECT : IMAGE,include.name());
            }
            case 0xd3abd8 -> overlays(f.body(),target);
            case 0xd3b15f -> {
                byte[] b=f.body();
                if (b.length<4 || (b.length-4)%12!=0 || b[0]!=12) throw new IOException("Invalid MPS");
                for (int p=4;p<b.length;p+=12) need(target,SEGMENT,FormResources.key(b,p+4));
            }
            case 0xd3ab8a -> {
                for (var ref:CodedFontMapping.readReferences(f.body(),NAMES).values()) {
                    if (ref instanceof CodedFontMapping.CodedFontReference coded) need(target,CODED,coded.name());
                    else if (ref instanceof CodedFontMapping.CharacterSetReference pair) {
                        need(target,SET,pair.characterSet());
                        need(target,CODE_PAGE,pair.codePage());
                    }
                }
            }
            case 0xd38c8a -> {
                byte[] b=f.body();
                if (b.length==0 || b.length%25!=0 || b.length>190*25) throw new IOException("Unsupported CFI");
                for (int p=0;p<b.length;p+=25) {
                    need(target,SET,FocaRasterFont.name(b,p));
                    need(target,CODE_PAGE,FocaRasterFont.name(b,p+8));
                }
            }
            case 0xd3abc3 -> {
                byte[] b=f.body();
                if (b.length==0) throw new IOException("Empty MDR");
                for (int p=0;p<b.length;) {
                    if (b.length-p<2) throw new IOException("Short MDR");
                    int n=FontTriplets.u16(b,p);
                    if (n<2 || n>b.length-p) throw new IOException("Invalid MDR length");
                    need(target,MEMBER,FontLibrary.key(FontTriplets.parse(b,p+2,p+n,0xde).name()));
                    p+=n;
                }
            }
            case 0xd3afaf,0xd3abaf,0xd3adc3,0xd3b18a,0xd3b1df,0xd3ab88,0xd3abcd,0xd3abea,
                 0xd3a088,0xd3a7af,0xd3b288,0xd3b2a7,0xd3b490 ->
                throw new IOException("Unsupported AFP cross-reference: "+Integer.toHexString(id));
            default -> {
                if (AfpParser.token(id)==io.github.carstenartur.afp.internal.ModcaParser.OTHER)
                    throw new IOException("Unknown AFP resource semantics: "+Integer.toHexString(id));
            }
        }
    }

    // MO:DCA pp. 342–343. Retain the attribute and optional process name.
    // Page and page-group target FQNs require the original document index.
    // Check raw triplets without decoding private values or guessing their CCSID.
    private void localTag(StructuredField field) throws IOException {
        byte[] b=field.payload();
        boolean more=(field.flags()&0x20)!=0;
        if (more || tagFragments!=null) {
            if (tagFragments==null) tagFragments=new ByteArrayOutputStream();
            if (b.length>65_527-tagFragments.size()) throw new IOException("TLE inspection limit");
            tagFragments.writeBytes(b);
            if (more) return;
            b=tagFragments.toByteArray();
            tagFragments=null;
        }
        for (int p=0;p<b.length;) {
            int n=b[p]&255;
            if (n<3 || n==255 || n>b.length-p) throw new IOException("Invalid TLE triplet length");
            switch (b[p+1]&255) {
                case 0x01,0x36,0x80 -> { }
                case 0x02 -> {
                    if (n<5 || b[p+2]!=0x0b && b[p+2]!=0x0c)
                        throw new IOException("Unsupported TLE reference outside the selection");
                }
                default -> throw new IOException("Unsupported TLE triplet");
            }
            p+=n;
        }
    }

    private void overlays(byte[] b,Set<Key> target) throws IOException {
        if (b.length==0 || b.length%18!=0 || b.length>254*18) throw new IOException("Invalid MPO");
        for (int p=0;p<b.length;p+=18) {
            int local=b[p+2]==4 ? p+2 : p+14;
            int fqn=local==p+2 ? p+6 : p+2;
            if (FontTriplets.u16(b,p)!=18 || b[local]!=4 || b[local+1]!=0x24 || b[local+2]!=2
                    || b[fqn]!=12 || b[fqn+1]!=2 || b[fqn+2]!=(byte)0x84 || b[fqn+3]!=0)
                throw new IOException("Unsupported MPO reference");
            need(target,OVERLAY,FormResources.key(b,fqn+4));
        }
    }

    private Resource resolve(Key key) throws IOException {
        Resource result=index.get(key);
        if (result==null) throw new IOException("Missing AFP resource, type "+Integer.toHexString(key.type()));
        return result;
    }

    private void visit(Resource resource,Set<Resource> selected,Set<Resource> path) throws IOException {
        if (selected.contains(resource)) return;
        if (path.size()>=64 || !path.add(resource)) throw new IOException("AFP resource cycle or depth limit");
        for (Key key:resource.dependencies) {
            Resource next=resolve(key);
            // Members of one collection share a physical resource.
            if (next!=resource || key.type()!=MEMBER) visit(next,selected,path);
        }
        path.remove(resource);
        selected.add(resource);
    }

    /** One fresh group in source order. Never copy unrelated group comments or document names. */
    List<StructuredField> required() throws IOException {
        complete();
        Set<Resource> selected=new HashSet<>(), path=new HashSet<>();
        if (form!=null) visit(form,selected,path);
        for (var root:roots) visit(resolve(root),selected,path);
        if (selected.isEmpty()) return List.of();
        var output=new ArrayList<StructuredField>();
        byte[] name="RSRC0001".getBytes(NAMES);
        output.add(new StructuredField(BRG,0,0,name));
        for (var item:resources) if (selected.contains(item)) output.addAll(item.fields);
        output.add(new StructuredField(ERG,0,0,name));
        return List.copyOf(output);
    }
}
