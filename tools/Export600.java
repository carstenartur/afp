import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.render.DocumentPage;
import io.github.carstenartur.document.Page;
import io.github.carstenartur.document.desktop.Jpeg;
import io.github.carstenartur.document.pdf.RasterExport;
import io.github.carstenartur.postscript.Interpreter;
import io.github.carstenartur.postscript.render.PostScriptPage;
import java.nio.file.*;
import java.util.*;

/** One pass over AFP pages or one EPS with an origin of (0,0) and explicit pixel extents. */
class Export600 {
    public static void main(String[] args)throws Exception{
        long start=System.nanoTime();
        var pages=new ArrayList<Page>();
        try(var stream=Files.newInputStream(Path.of(args[0]))){
            if(args.length==2 || args.length==3){
                var selected=args.length==3?Set.of(args[2].split(",")):Set.of();
                int[] index={0};
                var limits=new io.github.carstenartur.afp.model.DocumentLimits(100_000_000L,64_000_000L,
                        Integer.getInteger("benchmark.outlineSegments",1_000_000));
                new AfpPageReader(limits).read(stream,p->{
                    int number=++index[0];
                    pages.add(selected.isEmpty() || selected.contains(Integer.toString(number))?new DocumentPage(p):null);
                });
            }
            else pages.add(new PostScriptPage(new Interpreter(1_000_000).renderFirstPageStreaming(stream),
                    Integer.parseInt(args[2])*.12,Integer.parseInt(args[3])*.12));
        }
        System.out.println("parse ms "+(System.nanoTime()-start)/1e6);
        int n=0;
        for(var page:pages){
            n++;
            if(page==null)continue;
            int w=(int)Math.round(page.width()/.12),h=(int)Math.round(page.height()/.12);
            var encoder=new RasterExport(w,h,128,(data,x,y)->Jpeg.image(data,x,y,4000000)
                    .getRGB(0,0,x,y,null,0,x),null);
            for(String type:List.of("png","pdf")){
                start=System.nanoTime();
                try(var out=Files.newOutputStream(Path.of(args[1]+n+"."+type))){
                    if(type.equals("png"))encoder.png(page,out);
                    else encoder.pdf(page,out);
                }
                System.out.printf(Locale.ROOT,"%s %d %dx%d %.1f ms%n",type,n,w,h,(System.nanoTime()-start)/1e6);
            }
        }
    }
}
