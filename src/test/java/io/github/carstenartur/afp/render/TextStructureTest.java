package io.github.carstenartur.afp.render;

import static org.junit.jupiter.api.Assertions.*;
import io.github.carstenartur.document.structure.Structure;
import java.util.List;
import org.junit.jupiter.api.Test;

class TextStructureTest {
    @Test void mappedRunsStayInSourceOrder(){
        var view=new DocumentPage(new PageModel(72,72,List.of(
                new PageModel.Text(20,30,"First","Courier",10,0xff000000,true),
                new PageModel.Text(10,10,"Second","Courier",10,0xff000000,true))));
        assertEquals(Structure.mapped(List.of("First","Second")),view.structure());
    }
}
