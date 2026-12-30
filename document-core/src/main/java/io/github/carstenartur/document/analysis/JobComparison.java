// SPDX-License-Identifier: MIT
package io.github.carstenartur.document.analysis;

import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.Page;
import io.github.carstenartur.document.desktop.PrintRaster;
import io.github.carstenartur.document.desktop.PageComparison.Box;
import io.github.carstenartur.document.structure.Structure;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.Executors;

/** One pass per input. Retains only geometry and display fingerprints, never borrowed pages. */
public final class JobComparison {
    private JobComparison() {}
    public enum Kind { SAME, MOVED, INSERTED, REMOVED, CHANGED }
    /** One-based numbers. Zero means absent. Repeated images cannot identify a recipient. */
    public record Match(int left,int right,Kind kind,boolean ambiguous) {}
    public record Report(int dpi,List<Match> matches) {
        public Report { matches=List.copyOf(matches); }
        public boolean identical() { return matches.stream().allMatch(m->m.kind()==Kind.SAME); }
    }

    /** Optional checks supplement the display raster. Exclusions apply only to pixels. */
    public record Options(int dpi,List<Box> ignore,boolean compareText,boolean compareResources) {
        public Options {
            ignore=List.copyOf(ignore);
            if (dpi<1 || dpi>1200 || ignore.size()>32)
                throw new IllegalArgumentException("Invalid comparison options");
        }
    }

    private record Key(double width,double height,String digest) {}

    private static void string(MessageDigest digest,String value) {
        byte[] encoded=value.getBytes(StandardCharsets.UTF_8);
        for (int i=24;i>=0;i-=8) digest.update((byte)(encoded.length>>>i));
        digest.update(encoded);
    }

    private static void text(MessageDigest digest,List<Structure.Node> nodes) {
        for (var node:nodes) {
            string(digest,node.role().name());
            string(digest,node.text());
            text(digest,node.children());
        }
        digest.update((byte)255);
    }

    private static void details(MessageDigest digest,Page page,Options options) throws IOException {
        if (options.compareText()) {
            var structure=page.structure();
            string(digest,structure.order().name());
            text(digest,structure.nodes());
        }
        if (options.compareResources()) {
            var inventory=new PageInventory();
            page.replay(inventory);
            var resources=inventory.resources(0);
            string(digest,Integer.toString(resources.images()));
            string(digest,Long.toString(resources.imagePixels()));
            for (var font:resources.fonts()) string(digest,font);
            for (var label:inventory.settings()) string(digest,label);
        }
    }

    /** Exact geometry and sRGB raster equality at the chosen resolution. No metadata comparison. */
    public static Report compare(DocumentJob.Source left,DocumentJob.Source right,int dpi) throws IOException {
        return compare(left,right,new Options(dpi,List.of(),false,false));
    }

    public static Report compare(DocumentJob.Source left,DocumentJob.Source right,Options options) throws IOException {
        return align(index(left,options),index(right,options),options);
    }

    /** For two independent inputs with their own streams, readers and resources.
     * Each source still delivers pages in order on just one thread. Use compare
     * for thread-confined readers or when the two sources share mutable state. */
    public static Report compareIndependent(DocumentJob.Source left,DocumentJob.Source right,Options options)
            throws IOException {
        var runtime=Runtime.getRuntime();
        if (left==right || runtime.availableProcessors()<2 || runtime.maxMemory()<(256L<<20))
            return compare(left,right,options);
        return parallel(left,right,options);
    }

    static Report parallel(DocumentJob.Source left,DocumentJob.Source right,Options options) throws IOException {
        try (var workers=Executors.newFixedThreadPool(2)) {
            var completed=new ExecutorCompletionService<List<Key>>(workers);
            try {
                var a=completed.submit(()->index(left,options));
                completed.submit(()->index(right,options));
                // Observe a failure from either input promptly. Alignment always uses source order.
                var first=completed.take();
                var x=first.get();
                var y=completed.take().get();
                return first==a ? align(x,y,options) : align(y,x,options);
            } catch (InterruptedException cancelled) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOException("Print comparison interrupted");
            } catch (ExecutionException failed) {
                var cause=failed.getCause();
                if (cause instanceof IOException io) throw io;
                if (cause instanceof IllegalArgumentException invalid) throw invalid;
                if (cause instanceof Error error) throw error;
                throw new IOException("Print comparison failed",cause);
            } finally {
                // Interrupt any unfinished peer. ExecutorService.close waits for both
                // workers before the caller can close streams or release resources.
                workers.shutdownNow();
            }
        }
    }

    private static Report align(List<Key> a,List<Key> b,Options options) {
        var positions=new HashMap<Key,Deque<Integer>>();
        var repeated=new HashSet<Key>();
        for (var input:List.of(a,b)) {
            var seen=new HashSet<Key>();
            for (var key:input) if (!seen.add(key)) repeated.add(key);
        }
        int[] pair=new int[a.size()];
        Arrays.fill(pair,-1);
        boolean[] used=new boolean[b.size()];
        // Anchor equal prefixes and suffixes first, including repeated cover or blank sheets.
        int first=0, end=a.size(), limit=b.size();
        while (first<Math.min(end,limit) && a.get(first).equals(b.get(first))) {
            pair[first]=first;
            used[first++]=true;
        }
        while (end>first && limit>first && a.get(end-1).equals(b.get(limit-1))) {
            pair[--end]=--limit;
            used[limit]=true;
        }
        for (int j=first;j<limit;j++) positions.computeIfAbsent(b.get(j),k->new ArrayDeque<>()).add(j);
        for (int i=first;i<end;i++) {
            var candidates=positions.get(a.get(i));
            if (candidates!=null && !candidates.isEmpty()) {
                pair[i]=candidates.removeFirst();
                used[pair[i]]=true;
            }
        }
        var stable=ordered(pair);
        var matches=new ArrayList<Match>();
        int i=0,j=0;
        for (int stop=0;stop<=a.size();stop++) {
            if (stop<a.size() && !stable.get(stop)) continue;
            int until=stop==a.size() ? b.size() : pair[stop];
            while (i<stop) {
                if (pair[i]>=0) {
                    matches.add(new Match(i+1,pair[i]+1,Kind.MOVED,repeated.contains(a.get(i))));
                } else {
                    while (j<until && used[j]) j++;
                    if (j<until) {
                        matches.add(new Match(i+1,j+1,Kind.CHANGED,true));
                        j++;
                    } else matches.add(new Match(i+1,0,Kind.REMOVED,repeated.contains(a.get(i))));
                }
                i++;
            }
            while (j<until) {
                if (!used[j]) matches.add(new Match(0,j+1,Kind.INSERTED,repeated.contains(b.get(j))));
                j++;
            }
            if (stop<a.size()) {
                matches.add(new Match(i+1,j+1,Kind.SAME,repeated.contains(a.get(i))));
                i++; j++;
            }
        }
        return new Report(options.dpi(),matches);
    }

    /** Longest increasing subsequence of matched right-hand page numbers in O(n log n). */
    private static BitSet ordered(int[] pair) {
        int[] tail=new int[pair.length],previous=new int[pair.length];
        int length=0;
        for (int i=0;i<pair.length;i++) {
            if (pair[i]<0) continue;
            int low=0, high=length;
            while (low<high) {
                int middle=(low+high)>>>1;
                if (pair[tail[middle]]<pair[i]) low=middle+1;
                else high=middle;
            }
            previous[i]=low==0 ? -1 : tail[low-1];
            tail[low]=i;
            if (low==length) length++;
        }
        var stable=new BitSet();
        if (length>0) for (int i=tail[length-1];i>=0;i=previous[i]) stable.set(i);
        return stable;
    }

    private static void checkInterrupted() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Print comparison interrupted");
    }

    private static List<Key> index(DocumentJob.Source source,Options options) throws IOException {
        int dpi=options.dpi();
        var keys=new ArrayList<Key>();
        var raster=new PrintRaster.Session();
        DocumentJob.run(source,new DocumentJob.Target() {
            long remaining=1_000_000_000L;
            @Override public DocumentJob.Capabilities capabilities() {
                return new DocumentJob.Capabilities(true,true,true,true,true);
            }
            @Override public void accept(Page page) throws IOException {
                checkInterrupted();
                int w=PrintRaster.pixels(page.width(),dpi), h=PrintRaster.pixels(page.height(),dpi);
                int rows=Math.min(128,h);
                if ((remaining-=(long)w*h)<0) throw new IOException("Job comparison pixel limit");
                final MessageDigest digest;
                try { digest=MessageDigest.getInstance("SHA-256"); }
                catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
                byte[] line=new byte[w*3];
                raster.read(page,w,h,rows,(y,count,pixels)->{
                    checkInterrupted();
                    for (int row=0;row<count;row++) {
                        for (int x=0;x<w;x++) {
                            int argb=pixels[row*w+x];
                            line[x*3]=(byte)(argb>>>16);
                            line[x*3+1]=(byte)(argb>>>8);
                            line[x*3+2]=(byte)argb;
                        }
                        for (Box box:options.ignore()) {
                            int offset=y+row-box.y();
                            if (offset>=0 && offset<box.height() && box.x()<w) {
                                int end=box.x()+Math.min(w-box.x(),box.width());
                                Arrays.fill(line,box.x()*3,end*3,(byte)255);
                            }
                        }
                        digest.update(line);
                    }
                });
                details(digest,page,options);
                keys.add(new Key(page.width(),page.height(),HexFormat.of().formatHex(digest.digest())));
            }
        },DocumentJob.Limits.DEFAULT);
        if (keys.isEmpty()) throw new IOException("Cannot compare empty job");
        return keys;
    }
}
