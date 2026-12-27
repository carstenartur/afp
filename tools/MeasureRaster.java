import io.github.carstenartur.afp.render.DocumentPage;
import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.document.Page;
import io.github.carstenartur.document.raster.RasterPage;
import io.github.carstenartur.postscript.Interpreter;
import io.github.carstenartur.postscript.render.PostScriptPage;
import java.util.*;
import java.util.zip.CRC32;
import java.lang.management.ManagementFactory;

/** Equivalent display lists at 600 dpi. Timings include a checksum, exclude parsing. */
class MeasureRaster {
    static final int WIDTH=4960, HEIGHT=7015;
    static long run(Page page,int rows) throws Exception {
        var crc=new CRC32();
        RasterPage.renderBands(page,WIDTH,HEIGHT,rows,(top,n,pixels)->{
            // The test page is grayscale and opaque.
            for(int i=0;i<WIDTH*n;i++)crc.update(pixels[i]);
        });
        return crc.getValue();
    }
    public static void main(String[] args) throws Exception {
        var marks=new ArrayList<PageModel.Mark>();
        var source=new StringBuilder("1.5 setlinewidth 1 setlinecap [10 5] 0 setdash ");
        for(int i=0;i<24;i++){
            int y=24+33*i;
            marks.add(new PageModel.Path(List.of(new PageModel.Move(40,y),
                    new PageModel.Cubic(120,y+30,430,y-30,550,y)),null,0xff000000,1.5,false,
                    new PageModel.Stroke(PageModel.Cap.ROUND,PageModel.Join.MITER,List.of(10.,5.))));
            source.append("40 "+(841.8-y)+" moveto 120 "+(841.8-y-30)+" 430 "+(841.8-y+30)+
                    " 550 "+(841.8-y)+" curveto stroke ");
        }
        var afp=new DocumentPage(new PageModel(595.2,841.8,marks));
        var ps=new PostScriptPage(new Interpreter(100000).renderPagesStreaming(source+"showpage").getFirst(),595.2,841.8);
        var bean=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
        long tid=Thread.currentThread().threadId(),expected=-1;
        for(String arg:args){
            int rows=Integer.parseInt(arg);
            for(Page page:List.of(afp,ps)){
                long[] ms=new long[5],allocated=new long[5];
                for(int i=-3;i<5;i++){
                    long before=bean.getThreadAllocatedBytes(tid),start=System.nanoTime();
                    long hash=run(page,rows);
                    if(i>=0){
                        ms[i]=(System.nanoTime()-start)/1000000;
                        allocated[i]=bean.getThreadAllocatedBytes(tid)-before;
                    }
                    if(expected==-1)expected=hash;
                    if(hash!=expected)throw new AssertionError(hash+" vs "+expected);
                }
                Arrays.sort(ms);Arrays.sort(allocated);
                System.out.printf(Locale.ROOT,"%s rows=%d %d ms %.2f MiB allocated CRC=%08x%n",
                        page.getClass().getSimpleName(),rows,ms[2],allocated[2]/1048576.,expected);
            }
        }
    }
}
