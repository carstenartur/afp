package io.github.carstenartur.afp.model;

import java.util.List;
import io.github.carstenartur.afp.render.PageModel;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GraphicsStateTest {
    @Test void preservesClipCoordinatesAndRestoresState() {
        var stack = new GraphicsStateStack(2);
        var translation = new Transform(1,0,0,1,10,20);
        stack.set(stack.current().concatenate(translation));
        stack.save();
        stack.set(stack.current().clip(List.of(new PageModel.Move(0,0),
                new PageModel.To(5,0), new PageModel.To(5,5), new PageModel.Close())));
        stack.set(stack.current().concatenate(new Transform(2,0,0,2,0,0)));
        assertEquals(translation, stack.current().clips().getFirst().transform());
        assertEquals(new Transform.Point(12,22), stack.current().transform().apply(1,1));
        stack.restore();
        assertTrue(stack.current().clips().isEmpty());
        assertEquals(translation, stack.current().transform());
    }

    @Test void enforcesStackLimits() {
        var stack = new GraphicsStateStack(1);
        assertThrows(IllegalStateException.class, stack::restore);
        stack.save();
        assertThrows(IllegalStateException.class, stack::save);
        stack.restore();
        assertEquals(0, stack.depth());
    }
}
