import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.document.raster.RasterPage;
import java.util.ArrayList;
import java.util.List;
import io.github.carstenartur.afp.PreviewReader;
import io.github.carstenartur.afp.PreviewIndex;
import io.github.carstenartur.afp.AfpResourceLibrary;
import io.github.carstenartur.afp.render.SvgWriter;
import io.github.carstenartur.afp.model.RasterPixels;
import java.io.*;
import org.teavm.interop.Async;
import org.teavm.interop.AsyncCallback;
import org.teavm.jso.JSFunctor;
import org.teavm.jso.JSObject;
import org.teavm.jso.JSExport;
import org.teavm.jso.typedarrays.Uint8Array;

/** One indexed file per dedicated worker. */
public class Preview {
    @JSFunctor public interface ResourceSlice extends JSObject { Uint8Array read(int index,int start,int length); }
    @JSFunctor public interface Slice extends JSObject { Uint8Array read(int start,int length); }
    @JSFunctor public interface Register extends JSObject { String add(String alias,Uint8Array data); }
    @JSFunctor public interface Measure extends JSObject { double width(String alias,double size,String text); }

    @JSFunctor public interface Glyph extends JSObject { void paint(String alias,int id,String label,int pixels,boolean vertical,Pixels result); }
    @Async private static native Uint8Array paint(Glyph painter,String alias,int id,String label,int pixels,boolean vertical);
    private static void paint(Glyph painter,String alias,int id,String label,int pixels,boolean vertical,AsyncCallback<Uint8Array> reply) {
        painter.paint(alias,id,label,pixels,vertical,reply::complete);
    }
    @JSFunctor public interface Width extends JSObject { void done(double width); }
    @JSFunctor public interface Vertical extends JSObject { void measure(String alias,double size,String text,Width reply); }
    private static Vertical layout;
    @Async private static native double vertical(String alias,double size,String text);
    private static void vertical(String alias,double size,String text,AsyncCallback<Double> reply) {
        layout.measure(alias,size,text,reply::complete);
    }

    @JSFunctor public interface Direction extends JSObject { boolean rtl(String text); }
    @org.teavm.jso.JSBody(params="text",script="return text.normalize('NFC');")
    private static native String nfc(String text);

    @JSFunctor public interface Pixels extends JSObject { void done(Uint8Array bytes); }
    @JSFunctor public interface Photo extends JSObject { void add(Uint8Array bytes); }
    @JSFunctor public interface Jpeg extends JSObject { void decode(Uint8Array data,int width,int height,Pixels result); }
    @JSFunctor public interface Reply extends JSObject { void done(String error,String value); }

    private static Jpeg decoder;
    @Async private static native Uint8Array decode(Uint8Array data,int width,int height);
    private static void decode(Uint8Array data,int width,int height,AsyncCallback<Uint8Array> result) {
        decoder.decode(data,width,height,result::complete);
    }

    private static int[] jpeg(byte[] bytes,int width,int height,int max) throws IOException {
        if (bytes.length<4 || (bytes[0]&255)!=255 || (bytes[1]&255)!=216 || (long)width*height>max)
            throw new IOException("Invalid JPEG input");
        var input=new Uint8Array(bytes.length);
        for (int i=0;i<bytes.length;i++) input.set(i,(short)(bytes[i]&255));
        var pixels=decode(input,width,height);
        if (pixels==null || pixels.getLength()!=4*width*height) throw new IOException("Invalid JPEG data or dimensions");
        var rgb=new int[width*height];
        for (int i=0;i<rgb.length;i++) rgb[i]=0xff000000|(pixels.get(4*i)<<16)|(pixels.get(4*i+1)<<8)|pixels.get(4*i+2);
        return rgb;
    }

    @JSFunctor public interface Color extends JSObject { Uint8Array convert(Uint8Array packed); }
    private static Color nextColor;
    @JSExport public static void setCmykTransform(Color color) { nextColor=color; }

    private static int[] convert(Color color,byte[][] planes,int width,int height) throws IOException {
        var rgb=new int[width*height];
        for (int start=0;start<rgb.length;start+=16384) {
            int count=Math.min(16384,rgb.length-start);
            var input=new Uint8Array(4*count);
            for (int i=0;i<count;i++)
                for (int c=0;c<4;c++) input.set(4*i+c,(short)(planes[c][start+i]&255));
            var bytes=color.convert(input);
            if (bytes==null || bytes.getLength()!=3*count) throw new IOException("CMYK ICC conversion failed");
            for (int i=0;i<count;i++)
                rgb[start+i]=0xff000000|(bytes.get(3*i)<<16)|(bytes.get(3*i+1)<<8)|bytes.get(3*i+2);
        }
        return rgb;
    }

    /** Independent of the renderer. The caller supplies a dedicated, cancellable worker. */
    @JSExport public static void validateDocument(Slice source, Reply callback) {
        try {
            callback.done(null, io.github.carstenartur.afp.AfpValidator.validate(new Window(source)).json());
        } catch (IOException failure) {
            callback.done(message(failure), null);
        }
    }

    @JSExport public static void openDocument(Slice source,int count,ResourceSlice resources,Register register,Measure measure,Jpeg jpeg,Direction direction,Glyph painter,Vertical vertical,Photo share,Reply callback) {
        if(photos!=null)photos.close();
        if(outlines!=null)outlines.close();
        var cacheBudget=new io.github.carstenartur.document.MemoryBudget(20_000_000);
        outlines=new SvgWriter.OutlineCache(cacheBudget);
        photos=new SvgWriter.JpegCache(cacheBudget,share==null ? null : bytes->{
            var data=new Uint8Array(bytes.length);
            for (int i=0;i<bytes.length;i++) data.set(i,(short)(bytes[i]&255));
            share.add(data);
        });
        nextStrip=null;
        cachedPage=null;
        layout=vertical;
        decoder=jpeg;
        Color color=nextColor;
        nextColor=null;
        new Thread(()->{
            try { callback.done(null,Integer.toString(open(source,count,resources,register,measure,direction,painter,color))); }
            catch (Exception e) { callback.done(message(e),null); }
        }).start();
    }
    @JSFunctor public interface TileSink extends JSObject {
        void done(int x,int y,int width,int height,Uint8Array rgba);
    }
    @JSFunctor public interface TextTile extends JSObject {
        void draw(String family,String text,double size,int color,double a,double b,double c,double d,
                  double x,double y,TileSink result);
    }
    private static RasterPage.TextPainter textPainter(TextTile host){
        return (family,text,size,color,a,b,c,d,x,y)->{
            RasterPage.Tile[] result=new RasterPage.Tile[1];
            host.draw(family,text,size,color,a,b,c,d,x,y,(left,top,w,h,rgba)->{
                if(w<0 || h<0 || (long)w*h>4_000_000 || rgba.getLength()!=4*w*h)return;
                int[] argb=new int[w*h];
                for(int i=0;i<argb.length;i++){
                    int j=i*4;
                    argb[i]=(rgba.get(j+3)<<24)|(rgba.get(j)<<16)|(rgba.get(j+1)<<8)|rgba.get(j+2);
                }
                result[0]=new RasterPage.Tile(left,top,w,h,argb);
            });
            return result[0];
        };
    }

    // Code page and font partners are fixed for the lifetime of the worker.
    private static io.github.carstenartur.document.Page cachedPage;
    private static int cachedNumber;
    private static double cachedWidth;
    private static boolean cachedRounded;

    private static io.github.carstenartur.document.Page prepare(int number,String codePage,Uint8Array partners,
            double normalWidth,boolean rounded)throws IOException {
        if(cachedPage==null || cachedNumber!=number || cachedWidth!=normalWidth || cachedRounded!=rounded){
            nextStrip=null;
            cachedPage=null;
            io.github.carstenartur.document.Page[] result=new io.github.carstenartur.document.Page[1];
            render(number,codePage,partners,normalWidth,true,rounded,page->result[0]=page);
            if(result[0]==null)throw new IOException("Missing page");
            cachedNumber=number;
            cachedWidth=normalWidth;
            cachedRounded=rounded;
            cachedPage=result[0];
        }
        return cachedPage;
    }

    @org.teavm.jso.JSBody(params={"out","n"},script="""
            if (!(out instanceof Uint32Array) || out.length !== n) throw Error('Expected one word per pixel');
            return new Uint8Array(new Uint32Array([1]).buffer)[0] === 1;
            """)
    private static native boolean littleEndian(org.teavm.jso.JSObject out,int n);

    @org.teavm.jso.JSBody(params={"out","i","a","b","c","d","e","f","g","h"},script="""
            out[i]=a;out[i+1]=b;out[i+2]=c;out[i+3]=d;
            out[i+4]=e;out[i+5]=f;out[i+6]=g;out[i+7]=h;
            """)
    private static native void put(org.teavm.jso.JSObject out,int i,int a,int b,int c,int d,int e,int f,int g,int h);

    private static RasterPage.BandReader.PixelBlock destination(org.teavm.jso.JSObject out,int size){
        boolean little=littleEndian(out,size);
        return (i,n,a,b,c,d,e,f,g,h)->{
            // The final partial block ends at the exact typed array boundary.
            if(little)put(out,i,a,b,c,d,e,f,g,h);
            else put(out,i,Integer.reverseBytes(a),Integer.reverseBytes(b),Integer.reverseBytes(c),Integer.reverseBytes(d),
                    Integer.reverseBytes(e),Integer.reverseBytes(f),Integer.reverseBytes(g),Integer.reverseBytes(h));
        };
    }

    // Keep at most one scratch raster between consecutive calls on the worker.
    private record Strip(RasterPage.BandReader reader,int top,int rows) {}
    private static Strip nextStrip;

    @JSExport public static void streamRgba(int number,String codePage,Uint8Array partners,
            double normalWidth,boolean rounded,int width,int height,int fullHeight,int top,TextTile text,JSObject out,Reply callback) {
        new Thread(()->{
            try {
                var page=prepare(number,codePage,partners,normalWidth,rounded);
                var pending=nextStrip;
                nextStrip=null;
                // The text painter is bound to the tile dimensions of its first call.
                var reader=pending!=null && pending.top()==top && pending.rows()==height &&
                        pending.reader().fits(width,fullHeight,height) ? pending.reader() :
                        new RasterPage.BandReader(page,width,fullHeight,height,
                        (bytes,w,h)->jpeg(bytes,w,h,4_000_000),textPainter(text));
                reader.packed(top,height,destination(out,width*height));
                if(fullHeight-top>=2*height)nextStrip=new Strip(reader,top+height,height);
                callback.done(null,"");
            } catch(UnsupportedOperationException unsupported) {
                callback.done("Unsupported raster: "+message(unsupported),null);
            } catch(Exception e){ callback.done(message(e),null); }
        }).start();
    }
    /** Standalone portable SVG for one indexed page. No external viewer slots. */
    @JSExport public static void renderPortableSvg(int number,String codePage,Uint8Array partners,
            double normalWidth,boolean rounded,Reply callback) {
        new Thread(()->{
            String[] result=new String[1];
            try {
                var svg=new io.github.carstenartur.document.svg.SvgTarget((n,value)->result[0]=value);
                io.github.carstenartur.document.DocumentJob.run(
                        sink->render(number,codePage,partners,normalWidth,true,rounded,sink),
                        svg,io.github.carstenartur.document.DocumentJob.Limits.DEFAULT);
                if(result[0]==null)throw new IOException("Missing page");
            } catch(Exception failure) { callback.done(message(failure),null); return; }
            callback.done(null,result[0]);
        }).start();
    }

    @JSExport public static void renderPage(int number,String codePage,Uint8Array partners,double normalWidth,boolean print,boolean wholePointJpegs,boolean trace,Reply callback) {
        new Thread(()->{
            try { callback.done(null,render(number,codePage,partners,normalWidth,print,wholePointJpegs,null,false,trace)); }
            catch (Exception e) { callback.done(message(e),null); }
        }).start();
    }

    /** Read one page in paint order. Never serialize images, private fields or fonts as text. */
    @JSExport public static void pageText(int number,String codePage,Uint8Array partners,double normalWidth,Reply callback) {
        new Thread(()->{
            try { callback.done(null,render(number,codePage,partners,normalWidth,false,false,null,true,false)); }
            catch (Exception e) { callback.done(message(e),null); }
        }).start();
    }

    private static void collectText(PageModel page,java.util.Map<PageModel.Positioned,String> labels,
                                    StringWriter writer) throws IOException {
        boolean glyph = false;
        PageModel.Text previous = null;
        int length = 0;
        for (var mark:page.marks()) {
            var raw=mark instanceof PageModel.Positioned p ? p.mark() : mark;
            String value=raw instanceof PageModel.Text text ? text.value() : labels.get(mark);
            if (value==null || value.isEmpty()) continue;
            boolean nextGlyph=!(raw instanceof PageModel.Text);
            boolean separate=length!=0 && !(glyph && nextGlyph);
            // Plain TRN may divide a word at a control sequence boundary.
            // Join only contiguous runs with the known fallback advance.
            if (mark instanceof PageModel.Text t && t.fontFamily().equals("monospace")) {
                if (previous!=null && previous.y()==t.y() &&
                        Math.abs(previous.x()+previous.value().length()*FALLBACK_ADVANCE-t.x())<0.0001)
                    separate=false;
                previous=t;
            } else previous=null;
            length+=value.length()+(separate?1:0);
            if (length>1_048_576) throw new IOException("Page text limit");
            if (separate) writer.write('\n');
            writer.write(value);
            glyph=nextGlyph;
        }
    }
    @org.teavm.jso.JSBody(params={"data","length"},script="return data.subarray(0,length);")
    private static native Uint8Array slice(Uint8Array data,int length);
    private static byte[] copy(Uint8Array source) {
        if(source==null)return null;
        byte[] data=new byte[source.getLength()];
        for(int i=0;i<data.length;i++)data[i]=(byte)source.get(i);
        return data;
    }

    private static OutputStream chunks(Photo chunk){
        return new OutputStream(){
                    private Uint8Array buffer=new Uint8Array(65536);
                    private int used;
                    @Override public void write(int b){
                        buffer.set(used++,(short)(b&255));
                        if(used==65536)flush();
                    }
                    @Override public void flush(){
                        if(used==0)return;
                        // Both worker sinks synchronously copy into an immutable Blob.
                        chunk.add(slice(buffer,used));
                        used=0;
                    }
                };
    }

    @JSExport public static void exportRaster(int number,String codePage,Uint8Array partners,
            double normalWidth,boolean rounded,int width,int height,int rows,boolean pdf,TextTile text,
            Photo chunk,Reply reply) {
        new Thread(()->{
            try {
                var page=prepare(number,codePage,partners,normalWidth,rounded);
                var encoder=new io.github.carstenartur.document.pdf.RasterExport(width,height,rows,
                        (bytes,w,h)->jpeg(bytes,w,h,4_000_000),textPainter(text));
                if(pdf)encoder.pdf(page,chunks(chunk));
                else encoder.png(page,chunks(chunk));
                reply.done(null,"");
            } catch(Exception e){reply.done(message(e),null);}
        }).start();
    }

    @org.teavm.jso.JSBody(params="list",script="return list.length;")
    private static native int bookmarkCount(JSObject list);
    @org.teavm.jso.JSBody(params={"list","i"},script="return list[i].title;")
    private static native String bookmarkTitle(JSObject list,int i);
    @org.teavm.jso.JSBody(params={"list","i"},script="return list[i].depth;")
    private static native int bookmarkDepth(JSObject list,int i);
    @org.teavm.jso.JSBody(params={"list","i"},script="return list[i].page;")
    private static native int bookmarkPage(JSObject list,int i);

    /** Transfer completed chunks to the worker. Never build a document-sized TeaVM array. */
    @JSExport public static void exportPdf(int first,int last,String codePage,Uint8Array partners,double width,
            boolean rounded,Uint8Array font,Uint8Array profile,Uint8Array id,JSObject bookmarks,Photo chunk,Reply reply) {
        new Thread(()->{
            try {
                var out=chunks(chunk);
                var pdf=new io.github.carstenartur.document.pdf.PdfDocument(out,copy(font),copy(profile),copy(id),128L<<20);
                for(int i=0,n=bookmarkCount(bookmarks);i<n;i++)
                    pdf.bookmark(bookmarkDepth(bookmarks,i),bookmarkTitle(bookmarks,i),bookmarkPage(bookmarks,i));
                io.github.carstenartur.document.DocumentJob.run(sink -> {
                    for(int n=first;n<=last;n++)render(n,codePage,partners,width,true,rounded,sink);
                },pdf,io.github.carstenartur.document.DocumentJob.Limits.DEFAULT);
                reply.done(null,"");
            } catch(Exception e){reply.done(message(e),null);}
        }).start();
    }

    private static String message(Exception e) { return e.getMessage()==null?"Invalid AFP document":e.getMessage(); }

    private static PreviewIndex index;
    // Both endpoints refer to the open AFP file, excluding external libraries.
    @JSExport public static int pageStart(int number) { return index.page(number-1).start(); }
    @JSExport public static int pageLength(int number) { return index.page(number-1).length(); }
    private static SvgWriter.JpegCache photos;
    private static SvgWriter.OutlineCache outlines;
    private static Slice file;

    private static final class Window extends InputStream {
        private final Slice source;
        private Uint8Array buffer;
        private int offset,position;
        Window(Slice source) { this.source=source; }
        @Override public int read() {
            if (buffer==null || position==buffer.getLength()) {
                buffer=source.read(offset,262144);
                offset+=buffer.getLength();
                position=0;
                if (buffer.getLength()==0) return -1;
            }
            return buffer.get(position++)&255;
        }
        @Override public byte[] readNBytes(int n) {
            var result=new byte[n];
            for (int i=0;i<n;i++) {
                int value=read();
                if (value<0) return java.util.Arrays.copyOf(result,i);
                result[i]=(byte)value;
            }
            return result;
        }
    }

    private static int open(Slice source,int count,ResourceSlice resources,Register register,Measure measure,Direction direction,Glyph painter,Color color) throws IOException {
        index=null;
        file=source;
        if (count<0 || count>64) throw new IOException("Resource file count limit");
        var streams=new InputStream[count];
        for (int i=0;i<count;i++) {
            int id=i;
            streams[i]=new Window((start,length)->resources.read(id,start,length));
        }
        var library=AfpResourceLibrary.read(streams);
        index=PreviewIndex.read(new Window(source),new PreviewIndex.Fonts() {
            @Override public String normalize(String text) { return nfc(text); }
            @Override public boolean rtl(String text) { return direction.rtl(text); }
            private String send(String alias,byte[] bytes) {
                var data=new Uint8Array(bytes.length);
                for (int i=0;i<bytes.length;i++) data.set(i,(short)(bytes[i]&255));
                return register.add(alias,data);
            }
            @Override public String identifier(byte[] bytes) { return send(null,bytes); }
            @Override public void register(String alias,byte[] bytes) { send(alias,bytes); }

            @Override public List<PageModel.Mark> glyph(String alias,int id,String label,
                    double size,boolean vertical,io.github.carstenartur.afp.model.DocumentBudget budget) throws IOException {
                int pixels=Math.min(1024,(int)Math.ceil(size*4));
                double scale=size/pixels;
                var data=paint(painter,alias,id,label,pixels,vertical);
                if (data==null || data.getLength()<8) throw new IOException("Invalid or restricted glyph");
                int w=data.get(0)*256+data.get(1),h=data.get(2)*256+data.get(3);
                if (w==65535) return outlines(data,size,budget);
                if (w==0 || h==0) return List.of();
                int left=(short)(data.get(4)*256+data.get(5)),top=(short)(data.get(6)*256+data.get(7));
                if (w==65534) {
                    if (data.getLength()<11) throw new IOException("Truncated vector paint");
                    int width=data.get(8)*256+data.get(9);
                    budget.reserveEncodedBytes(data.getLength());
                    byte[] ascii=new byte[data.getLength()-10];
                    for (int i=0;i<ascii.length;i++) ascii[i]=(byte)data.get(i+10);
                    // This adapter targets only SvgWriter. Use its isolated vector rendition.
                    var vector=new PageModel.VectorImage(new String(ascii,java.nio.charset.StandardCharsets.US_ASCII),0);
                    return List.of(new PageModel.Image(left*scale,top*scale,width*scale,h*scale,1,1,new int[1],vector));
                }
                budget.reserveRaster(w,h);
                if (data.getLength()!=8+4*w*h) throw new IOException("Invalid glyph pixels");
                int[] argb=new int[w*h];
                for (int i=0,p=8;i<argb.length;i++,p+=4)
                    argb[i]=(data.get(p)<<24)|(data.get(p+1)<<16)|(data.get(p+2)<<8)|data.get(p+3);
                return List.of(new PageModel.Image(left*scale,top*scale,w*scale,h*scale,w,h,argb));
            }
            @Override public double measure(String alias,double size,String run) {
                return alias.startsWith("Vertical")?vertical(alias.substring(8),size,run):measure.width(alias,size,run);
            }
        },(data,w,h,max)->new RasterPixels(w,h,jpeg(data,w,h,max)),library,
                color==null ? null : (planes,w,h)->convert(color,planes,w,h));
        return index.count();
    }

    // The worker sends only numeric commands. No font-provided markup crosses this boundary.
    private static List<PageModel.Mark> outlines(Uint8Array data,double size,
            io.github.carstenartur.afp.model.DocumentBudget budget) throws IOException {
        if (data.getLength()%4!=0 || data.getLength()<20) throw new IOException("Invalid outline length");
        var words=new int[data.getLength()/4];
        for (int i=0,p=0;i<words.length;i++,p+=4)
            words[i]=data.get(p)|(data.get(p+1)<<8)|(data.get(p+2)<<16)|(data.get(p+3)<<24);
        if (words[1]<=0 || words[4]!=-1) throw new IOException("Invalid outline header");
        double k=size/words[1];
        var marks=new ArrayList<PageModel.Mark>();
        double[] xy=new double[6];
        for (int p=5;p<words.length;) {
            int color=words[p++];
            var segments=new ArrayList<PageModel.Segment>();
            while (true) {
                if (p>=words.length) throw new IOException("Unterminated contour");
                int op=words[p++];
                if (op==0) break;
                int count=switch (op) {
                    case 1,2 -> 2;
                    case 3 -> 4;
                    case 4 -> 6;
                    default -> throw new IOException("Invalid outline command");
                };
                if (words.length-p<count) throw new IOException("Truncated outline");
                for (int j=0;j<count;j+=2) {
                    xy[j]=(words[2]+(double)words[p++])*k;
                    xy[j+1]=(words[3]-(double)words[p++])*k;
                }
                if (op==1 && !segments.isEmpty()) segments.add(new PageModel.Close());
                segments.add(switch (op) {
                    case 1 -> new PageModel.Move(xy[0],xy[1]);
                    case 2 -> new PageModel.To(xy[0],xy[1]);
                    case 3 -> new PageModel.Quad(xy[0],xy[1],xy[2],xy[3]);
                    default -> new PageModel.Cubic(xy[0],xy[1],xy[2],xy[3],xy[4],xy[5]);
                });
            }
            if (!segments.isEmpty()) {
                segments.add(new PageModel.Close());
                budget.reserveOutlineSegments(segments.size());
                marks.add(new PageModel.Path(segments,color,null,1));
            }
        }
        return marks;
    }

    private static final int FALLBACK_ADVANCE=6;

    private static String render(int number,String codePage,Uint8Array partners,double normalWidth,boolean print,boolean wholePointJpegs,io.github.carstenartur.document.Page.Sink pdf) throws IOException {
        return render(number,codePage,partners,normalWidth,print,wholePointJpegs,pdf,false,false);
    }

    private static String render(int number,String codePage,Uint8Array partners,double normalWidth,boolean print,
                                 boolean wholePointJpegs,io.github.carstenartur.document.Page.Sink pdf,boolean textOnly,boolean trace) throws IOException {
        if (index==null || number<1 || number>index.count()) throw new IOException("Unknown page");
        var range=index.page(number-1);
        var input=new Window((start,length)->file.read(range.start()+start,Math.min(length,range.length()-start)));
        var writer=new StringWriter();
        var labels=new java.util.IdentityHashMap<PageModel.Positioned,String>();
        var origins=new java.util.HashMap<Integer,String>();
        var options=new PreviewReader.Options() {
            @Override public java.util.function.BiConsumer<Integer,PreviewReader.Source> sources() {
                if (!trace) return null;
                return (mark,source)->origins.put(mark,source.field()+"|"+source.command()+"|"+source.function()
                        +"|"+source.font()+"|"+source.mapping()+"|"+source.encoding());
            }
            @Override public double gocaNormalWidthPt() { return normalWidth; }
            @Override public int doubleBytePartner(int id) { return partners.get(id); }
            @Override public void relocated(PageModel.Positioned original, PageModel.Positioned placed) {
                String label = labels.remove(original);
                if (label != null) labels.put(placed, label);
            }
            @Override public void label(PageModel.Positioned mark,String unicode) {
                // XML 1.0 cannot carry every Unicode scalar. Keep such mappings in the resource only.
                if (unicode.chars().noneMatch(c->c<32 && c!=9 && c!=10 && c!=13 || c==65534 || c==65535))
                    labels.put(mark,unicode);
            }
        };
        new PreviewReader(codePage,10,FALLBACK_ADVANCE).read(input,page->{
            var view=wholePointJpegs ? page.withWholePointJpegs() : page;
            if(textOnly) collectText(view,labels,writer);
            else if(pdf!=null) pdf.accept(new io.github.carstenartur.afp.render.DocumentPage(view));
            else new SvgWriter(writer,Png::encode,labels::get,print ? new SvgWriter.JpegCache() : photos,outlines)
                .render(view,origins);
        },index,options);
        return writer.toString();
    }
}
