package io.github.carstenartur.afp;

import java.io.IOException;
import java.util.Arrays;

/** Bytewise BRG/ERG identity for the supported character-string name subset (AFPC-0004-10, pp. 159, 191). */
final class ResourceGroupName {
    private final byte[] name;

    ResourceGroupName(byte[] body) throws IOException {
        name=read(body,true);
    }

    void checkEnd(byte[] body) throws IOException {
        byte[] end=read(body,false);
        if (end.length==0 || end.length>=2 && end[0]==-1 && end[1]==-1) return;
        if (!Arrays.equals(name,end)) throw new IOException("Mismatched resource group");
    }

    private static byte[] read(byte[] b,boolean begin) throws IOException {
        if (b.length==0) return b;
        if (b.length<8) throw new IOException("Truncated resource group name");
        byte[] replacement=null;
        boolean stamp=false, encoding=false;
        for (int p=8;p<b.length;) {
            int n=b[p]&255;
            if (n<2 || n>b.length-p) throw new IOException("Invalid resource group triplet");
            switch (b[p+1]&255) {
                case 0x01 -> {
                    if (!begin || encoding || n!=6) throw new IOException("Invalid group character set");
                    encoding=true;
                }
                case 0x65 -> {
                    if (!begin || n>254) throw new IOException("Invalid group comment");
                    // Unarchitected comment data is preserved by StructuredField.
                }
                case 0x02 -> {
                    if (n<5 || n>254 || b[p+3]!=0) throw new IOException("Unsupported resource group name format");
                    if (b[p+2]==1 && replacement==null)
                        replacement=Arrays.copyOfRange(b,p+4,p+n);
                    else if (!begin || (b[p+2]&255)!=0x83)
                        throw new IOException("Invalid resource group name type or duplicate name");
                    // X'83' lists referencing documents. It never replaces the group name.
                }
                case 0x62 -> {
                    if (!begin || stamp || n!=17) throw new IOException("Invalid resource group timestamp");
                    checkTimestamp(b,p);
                    stamp=true;
                }
                default -> throw new IOException("Unsupported resource group triplet");
            }
            p+=n;
        }
        byte[] name=replacement==null ? Arrays.copyOf(b,8) : replacement;
        for (byte value:name) if (value!=0x40) return name;
        throw new IOException("Empty resource group name");
    }

    // Local date/time, including the retired stamp type 1 (AFPC-0004-10, p. 407).
    private static void checkTimestamp(byte[] b,int p) throws IOException {
        int type=b[p+2]&255;
        if (type!=0 && type!=1 && type!=3) throw new IOException("Invalid local timestamp type");
        for (int i=3;i<17;i++) {
            if (i==3 && b[p+i]==0x40) continue;
            int value=b[p+i]&255;
            if (value<0xf0 || value>0xf9) throw new IOException("Invalid timestamp digit");
        }
        int day=100*(b[p+6]&15)+pair(b,p+7);
        if (day<1 || day>366 || pair(b,p+9)>23 || pair(b,p+11)>59 || pair(b,p+13)>59)
            throw new IOException("Invalid local date or time");
    }

    private static int pair(byte[] b,int p) {
        return 10*(b[p]&15)+(b[p+1]&15);
    }
}
