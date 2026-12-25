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
        position=ObjectAreaPosition.read(body);
    }
    void end() throws IOException {
        if(state!=State.OPEN || descriptor==null || position==null) throw new IOException("Incomplete object environment");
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
