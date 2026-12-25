package io.github.carstenartur.afp.model;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import io.github.carstenartur.afp.render.PageModel;
import static org.junit.jupiter.api.Assertions.*;

class DocumentModelTest {
    @Test void visualAdapterPreservesPages() throws IOException {
        SemanticDocumentReader reader = (input, receiver) -> {
            receiver.beginDocument();
            receiver.semanticNode(new SemanticNode("p", SemanticNode.Role.PARAGRAPH,
                    SemanticNode.Origin.EXPLICIT, "Example", List.of()));
            receiver.page(new PageModel(10, 20, List.of()));
            receiver.endDocument();
        };
        var pages = new ArrayList<PageModel>();
        reader.read(new ByteArrayInputStream(new byte[0]), pages::add);
        assertEquals(1, pages.size());
        assertEquals(20, pages.getFirst().height());
    }
    @Test void affineCompositionOrder() {
        var translate = new Transform(1,0,0,1,10,20);
        var scale = new Transform(2,0,0,3,0,0);
        assertEquals(new Transform.Point(14,29), translate.compose(scale).apply(2,3));
    }
}
