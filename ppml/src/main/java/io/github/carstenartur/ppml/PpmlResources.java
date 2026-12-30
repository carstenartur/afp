// SPDX-License-Identifier: MIT
package io.github.carstenartur.ppml;

import io.github.carstenartur.ppml.PpmlInput.Node;
import java.io.*;
import java.net.URI;
import java.security.*;
import java.util.*;
import static io.github.carstenartur.ppml.PpmlProfile.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Binds references once in document order. Forward, cyclic and cross-job references fail closed. */
final class PpmlResources {
    private final PpmlJob job;
    private final Map<String,byte[]> files;
    private final Map<String,Data> shared = new HashMap<>();
    private final Deque<Scope> scopes = new ArrayDeque<>();
    private final Map<Node,Integer> costs = new IdentityHashMap<>();
    private record Scope(String name, Map<String,PpmlJob.Occurrence> names) {}
    private record Data(String format,byte[] bytes) {}
    private int documents, visits, copied, deepest;
    private final Map<Node,Integer> depths = new IdentityHashMap<>();
    private long checked;

    PpmlResources(PpmlJob job, Map<String,byte[]> files) { this.job=job; this.files=files; }

    void resolve(Node root) throws IOException { walk(root,null,null); }

    private void walk(Node n, double[] trim, String document) throws IOException {
        String kind=switch (n.name()) {
            case "DOCUMENT_SET","JOB" -> "DocSet";
            case "DOCUMENT" -> "Document";
            case "PAGE" -> "Page";
            default -> "PPML";
        };
        scopes.push(new Scope(kind,new HashMap<>()));
        if (kind.equals("Document")) {
            documents++;
            job.documents=documents;
            document=n.attrs().getOrDefault("Label","");
        }
        int count=0;
        for (var c:n.children()) {
            switch(c.name()) {
                case "CONFORMANCE" -> { /* Producer declaration only. Apply our own checks regardless. */ }
                case "PAGE_DESIGN" -> trim=numbers(c,"TrimBox",4);
                case "DOCUMENT_SET","JOB","DOCUMENT","PAGE" -> walk(c,trim,document);
                case "REUSABLE_INTERNAL_DATA" -> {
                    var value=new Data(need(c,"Format"),decode(c));
                    if (shared.putIfAbsent(need(c,"Name"),value)!=null)
                        throw c.error("7.19","duplicate internal data name");
                }
                case "REUSABLE_OBJECT" -> define(c);
                case "MARK" -> {
                    int cost=bind(c,0);
                    visits+=cost;
                    count+=cost;
                    if (visits>200_000) throw c.error("6.5","expanded job exceeds source limit");
                }
                default -> throw c.error(section(c),"unexpected instruction");
            }
        }
        if (kind.equals("Page")) {
            var info=new PpmlJob.PageInfo(documents,document,n.attrs().getOrDefault("Label",""),
                    trim[2]-trim[0],trim[3]-trim[1],count);
            job.sheets.add(new PpmlJob.Sheet(n,trim,info));
        }
        scopes.pop();
    }

    private void define(Node n) throws IOException {
        deepest=0;
        int cost=bind(n,0);
        depths.put(n,deepest);
        costs.put(n,cost);
        for (Node occ:n.children().getLast().children()) {
            String name=need(occ,"Name");
            String requested=occ.attrs().getOrDefault("Scope",scopes.getFirst().name());
            String scope=requested.equals("Job") ? "DocSet" : requested;
            Scope owner=scopes.stream().filter(s -> s.name().equals(scope)).findFirst()
                    .orElseThrow(() -> occ.error("7.23","Scope must name an enclosing local scope"));
            var entry=new PpmlJob.Occurrence(n,occ);
            if (owner.names().putIfAbsent(name,entry)!=null)
                throw occ.error("7.23","duplicate occurrence in "+scope);
        }
    }

    private int bind(Node n,int depth) throws IOException {
        deepest=Math.max(deepest,depth);
        int cost=0;
        for (Node c:n.children()) {
            switch(c.name()) {
                case "SOURCE" -> { job.assets.put(c,source(c)); cost++; }
                case "MARK","OBJECT" -> cost+=bind(c,depth+1);
                case "OCCURRENCE_REF" -> {
                    String ref=need(c,"Ref");
                    var occ=scopes.stream().map(s -> s.names().get(ref)).filter(Objects::nonNull).findFirst()
                            .orElseThrow(() -> c.error("7.24","expected a preceding visible OCCURRENCE"));
                    job.references.put(c,occ);
                    cost+=costs.get(occ.content());
                    int nesting=depth+1+depths.get(occ.content());
                    if (nesting>48) throw c.error("7.24","occurrence nesting exceeds limit");
                    deepest=Math.max(deepest,nesting);
                }
                default -> { /* VIEW and OCCURRENCE_LIST have no source data */ }
            }
            if (cost>100_000) throw c.error("6.5","expanded content exceeds source limit");
        }
        return cost;
    }

    private byte[] source(Node n) throws IOException {
        var parts=new ArrayList<byte[]>();
        int size=0;
        for (Node c:n.children()) {
            byte[] part=switch(c.name()) {
                case "EXTERNAL_DATA" -> external(c);
                case "INTERNAL_DATA" -> decode(c);
                case "INTERNAL_DATA_REF" -> {
                    var data=shared.get(need(c,"Ref"));
                    if (data==null || !data.format().equals(need(n,"Format")))
                        throw c.error("7.20","expected previous data with matching Format");
                    yield data.bytes();
                }
                default -> throw c.error("7.14","unexpected source data");
            };
            size+=part.length;
            if (size>PpmlInput.FILE) throw n.error("7.14","combined source too large");
            parts.add(part);
        }
        if (parts.size()==1) return parts.getFirst();
        copied+=size;
        if (copied>PpmlInput.TOTAL) throw n.error("7.14","source concatenation budget exceeded");
        byte[] all=new byte[size];
        int offset=0;
        for (byte[] part:parts) {
            System.arraycopy(part,0,all,offset,part.length);
            offset+=part.length;
        }
        return all;
    }

    private static byte[] decode(Node n) throws IOException {
        String enc=n.attrs().getOrDefault("Encoding","None");
        if (enc.equals("None")) return n.text().getBytes(UTF_8);
        if (!enc.equalsIgnoreCase("base64")) throw n.error(section(n),"expected None or Base64 encoding");
        try { return Base64.getDecoder().decode(n.text().replaceAll("\\s","")); }
        catch (IllegalArgumentException ex) { throw n.error(section(n),"invalid Base64 data"); }
    }

    private byte[] external(Node n) throws IOException {
        URI uri;
        try { uri=URI.create(need(n,"Src")); }
        catch (IllegalArgumentException e) { throw n.error("7.16","invalid relative URI"); }
        if (uri.isAbsolute() || uri.getRawAuthority()!=null || uri.getRawQuery()!=null || uri.getRawFragment()!=null)
            throw n.error("7.16","expected local package path without query or fragment");
        String path=uri.getPath();
        if (path.startsWith("./")) path=path.substring(2);
        if (!PpmlInput.safe(path)) throw n.error("7.16","unsafe resource path");
        byte[] bytes=files.get(path);
        if (bytes==null) throw n.error("7.16","missing local resource, check name and case");
        if (n.attrs().containsKey("Checksum") || n.attrs().containsKey("ChecksumType")) {
            String algorithm=n.attrs().getOrDefault("ChecksumType","MD5");
            if (!Set.of("MD5","SHA-256").contains(algorithm) || (checked+=bytes.length)>128L<<20)
                throw n.error("7.16","unsupported checksum or checksum budget exceeded");
            try {
                String actual=HexFormat.of().formatHex(MessageDigest.getInstance(algorithm).digest(bytes));
                if (!actual.equalsIgnoreCase(need(n,"Checksum"))) throw n.error("7.16","checksum mismatch");
            } catch (NoSuchAlgorithmException e) { throw new IOException(e); }
        }
        return bytes;
    }
}
