package io.github.carstenartur.afp;

import java.io.IOException;
import java.util.Optional;
import io.github.carstenartur.afp.model.ObjectArea;

/** Object-local geometry and environment lifecycle. */
final class ObjectEnvironment {
    private enum State { INITIAL, OPEN, CLOSED, DATA }
    private State state=State.INITIAL;
    private ObjectAreaDescriptor descriptor;
    private ObjectAreaPosition position;
    private boolean mappingSeen, positionAndTrim;
    private IocaImageSize imageDescriptor;
    void begin() throws IOException {
        if(state!=State.INITIAL) throw new IOException("Unexpected object environment");
        state=State.OPEN;
    }
    void descriptor(byte[] body) throws IOException {
        if(state!=State.OPEN || descriptor!=null) throw new IOException("Unexpected object area descriptor");
        descriptor=ObjectAreaDescriptor.read(body);
    }
    void position(byte[] body) throws IOException {
        if(state!=State.OPEN || position!=null) throw new IOException("Unexpected object area position");
        if (body.length==24 && body[23]==1) {
            body=body.clone();
            body[23]=0;
        }
        position=ObjectAreaPosition.read(body);
    }
    void mapping(byte[] body) throws IOException {
        positionAndTrim=java.util.Arrays.equals(body,new byte[]{0,5,3,4,0x10});
        if(state!=State.OPEN || mappingSeen || (!positionAndTrim && !java.util.Arrays.equals(body,new byte[]{0,5,3,4,0x60})))
            throw new IOException("Unsupported image mapping option");
        mappingSeen=true;
    }
    void imageDescriptor(byte[] body) throws IOException {
        if(state!=State.OPEN || imageDescriptor!=null || body.length<9)
            throw new IOException("Unexpected image data descriptor");
        imageDescriptor=IocaImageSize.read(java.util.Arrays.copyOf(body,9));
        // F7 is the Image Function Set self-defining field; support FS10/11/45.
        if (body.length==15 && java.util.Arrays.equals(body,9,15,
                new byte[]{(byte)0xf6,4,0,0,0,8},0,6)) return; // Explicit black foreground
        if(body.length!=9 && (body.length!=13 || body[9]!=(byte)0xf7 || body[10]!=2
                || body[11]!=1 || (body[12]!=10 && body[12]!=11 && body[12]!=45)))
            throw new IOException("Unsupported image data descriptor extension");
    }
    IocaImageSize imageDescriptor() { return imageDescriptor; }
    void end() throws IOException {
        if(state!=State.OPEN || descriptor==null || position==null) throw new IOException("Incomplete object environment");
        // Position and trim needs no crop only when the physical extents match.
        if (positionAndTrim && (imageDescriptor==null
                || (long)descriptor.width()*imageDescriptor.xUnits()!=(long)imageDescriptor.width()*descriptor.xUnits()
                || (long)descriptor.height()*imageDescriptor.yUnits()!=(long)imageDescriptor.height()*descriptor.yUnits()))
            throw new IOException("Unsupported image trim");
        state=State.CLOSED;
    }
    void data() throws IOException {
        if(state==State.OPEN) throw new IOException("Image data outside image content");
        state=State.DATA;
    }
    Optional<ObjectArea> area() throws IOException {
        if(state==State.OPEN) throw new IOException("Unclosed object environment");
        return descriptor==null?Optional.empty():Optional.of(descriptor.resolve(position));
    }
}
