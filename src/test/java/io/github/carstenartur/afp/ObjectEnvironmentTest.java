package io.github.carstenartur.afp;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class ObjectEnvironmentTest {
    @Test void rejectsIncompleteAndLateEnvironments() throws IOException {
        var env=new ObjectEnvironment();
        env.begin();
        assertThrows(IOException.class,env::begin);
        assertThrows(IOException.class,env::end);
        assertThrows(IOException.class,env::data);
        assertThrows(IOException.class,env::area);
        var next=new ObjectEnvironment();
        next.data();
        assertTrue(next.area().isEmpty());
        assertThrows(IOException.class,next::begin);
    }
}
