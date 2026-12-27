package io.github.carstenartur.afp;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import io.github.carstenartur.afp.model.DocumentBudget;
import io.github.carstenartur.afp.render.PageModel;

/** Print-file-level inline IOCA and FOCA resources; lifetime is one AFP stream. */
final class ExternalImageResources {
    private final CmykTransform cmyk;
    private final DocumentBudget budget;
    private final Map<String,PageModel.Image> images=new HashMap<>();
    private final JpegResources photos;
    final InlineFonts fonts;
    final DataObjectFonts objects;
    private int type;
    private String group,resource,imageName;
    private ImageObjectReader reader;
    private PageModel.Image resolved;

    ExternalImageResources(DocumentBudget budget,FontLibrary library,OpenTypeLanguage language,CmykTransform cmyk) {
        this.cmyk=cmyk;
        this.budget=budget;
        photos=new JpegResources(budget);
        fonts=new InlineFonts(budget,Type1Face::read);
        objects=new DataObjectFonts(budget,library,language);
    }
    ImageObjectReader newImage() {
        var image=new IocaImageReader(16_000_000,true);
        image.cmyk(cmyk);
        return new ImageObjectReader(budget,image);
    }

    boolean active() { return group!=null; }

    void field(StructuredField field) throws IOException {
        if (photos.accept(field,field.identifier()==0xd3a8ce || field.identifier()==0xd3a9ce
                ? ImageInclude.name(field.body()) : null)) return;
        if (resource!=null && type!=6 && field.identifier()!=0xd3a9ce) {
            if (type==0x92) objects.field(field); else fonts.append(field);
            return;
        }
        byte[] b=field.body();
        switch(field.identifier()) {
            case 0xd3a8c6 -> {
                if(group!=null || b.length!=8 && b.length!=0) throw new IOException("Unsupported resource group");
                group=b.length==0 ? "" : ImageInclude.name(b);
            }
            case 0xd3a9c6 -> {
                if(resource!=null || !(b.length==0 ? "" : ImageInclude.name(b)).equals(group)) throw new IOException("Mismatched resource group");
                group=null;
            }
            case 0xd3a8ce -> {
                if(resource!=null || b.length<10 || b[8]!=0 || b[9]!=0)
                    throw new IOException("Invalid resource envelope");
                boolean hasType=false;
                for(int p=10;p<b.length;) {
                    int n=Byte.toUnsignedInt(b[p]);
                    if(n<2 || n>b.length-p) throw new IOException("Invalid resource triplet");
                    if(hasType || n!=10 || b[p+1]!=0x21
                            || !Arrays.equals(b,p+3,p+n,new byte[7],0,7))
                        throw new IOException("Unsupported resource type or attributes");
                    type=Byte.toUnsignedInt(b[p+2]);
                    hasType=true; p+=n;
                    if (type==0x92) { objects.begin(b); break; }
                }
                if(!hasType) throw new IOException("Missing resource type");
                resource=ImageInclude.name(b);
                if(type==0x92) return;
                if(type!=6) fonts.begin(type,resource);
                else if(images.containsKey(resource)) throw new IOException("Duplicate image resource: "+resource);
            }
            case 0xd3a8fb -> {
                if(resource==null || reader!=null || resolved!=null) throw new IOException("Unexpected resource image");
                imageName=ImageInclude.name(b); reader=newImage();
            }
            case 0xd3a9fb -> {
                if(reader==null || !ImageInclude.name(b).equals(imageName)) throw new IOException("Mismatched resource image");
                resolved=reader.finish(); reader=null; imageName=null;
            }
            case 0xd3a9ce -> {
                if(type!=6) {
                    if(!ImageInclude.name(b).equals(resource)) throw new IOException("Mismatched font envelope");
                    if (type==0x92) objects.end(); else fonts.end();
                    resource=null;
                    return;
                }
                if(resolved==null || !ImageInclude.name(b).equals(resource))
                    throw new IOException("Incomplete or mismatched resource envelope");
                images.put(resource,resolved); resource=null; resolved=null;
            }
            default -> {
                if(reader==null) throw new IOException("Unexpected resource field");
                reader.field(field);
            }
        }
    }

    PageModel.Mark include(ImageInclude include) throws IOException {
        if (include.jpeg()) return photos.place(include,budget);
        var image=images.get(include.name());
        if(image==null) throw new IOException("Unresolved image resource: "+include.name());
        // Each placement creates its own immutable image pixels; include them in the cumulative budget.
        budget.reserveRaster(image.pixelWidth(),image.pixelHeight());
        return include.place(image);
    }
}
