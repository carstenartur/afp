// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import java.io.*;
import java.security.DigestOutputStream;
import java.util.*;

/** Merge complete, already resolved groups. Validate aliases again in the combined namespace. */
final class ResourceUnion {
    private final Set<String> seen = new HashSet<>();
    private final List<StructuredField> records = new ArrayList<>();
    private int remaining=32_000_000;
    private String defaultForm;

    void add(List<StructuredField> group) throws IOException {
        String form="";
        int begin=0;
        var hash=new DigestOutputStream(OutputStream.nullOutputStream(),AfpGroups.sha256());
        boolean map=false;
        for (int i=1;i<group.size()-1;i++) {
            var f=group.get(i);
            if (f.identifier()==0xd3a8ce) { begin=i; map=false; }
            if (f.identifier()==0xd3a8cd) map=true;
            f.write(hash);
            if (f.identifier()==0xd3a9ce) {
                String digest=HexFormat.of().formatHex(hash.getMessageDigest().digest());
                if (map) form=digest;
                if (seen.add(digest)) {
                    for (var item:group.subList(begin,i+1)) {
                        if ((remaining-=item.encodedLength())<34 || records.size()>=99_998)
                            throw new IOException("Combined resource limit");
                        records.add(item);
                    }
                }
            }
        }
        if (defaultForm!=null && !form.equals(defaultForm))
            throw new IOException("Incompatible default form maps");
        defaultForm=form;
    }

    List<StructuredField> finish() throws IOException {
        if (records.isEmpty()) return List.of();
        var index=new AfpResourceSet();
        byte[] name="RSRC0001".getBytes(java.nio.charset.Charset.forName("IBM037"));
        records.addFirst(new StructuredField(0xd3a8c6,0,0,name));
        records.add(new StructuredField(0xd3a9c6,0,0,name));
        for (var f:records) index.accept(f);
        return List.copyOf(records);
    }
}
