package io.github.carstenartur.afp.model;

import java.util.List;
import io.github.carstenartur.document.structure.Structure;
import java.util.Objects;

/** Logical structure independent of page layout. Unknown roles remain unknown. */
public record SemanticNode(String id, Role role, Origin origin, String text,
                           List<SemanticNode> children) {
    public enum Role { DOCUMENT, SECTION, HEADING, PARAGRAPH, TABLE, ROW, CELL, FIGURE, UNKNOWN }
    public enum Origin { EXPLICIT, INFERRED }
    public SemanticNode {
        Objects.requireNonNull(id);
        Objects.requireNonNull(role);
        Objects.requireNonNull(origin);
        Objects.requireNonNull(text);
        if (id.isBlank()) throw new IllegalArgumentException("Empty node identifier");
        children = List.copyOf(children);
    }

    /** Preserve explicit roles and provenance when bridging AFP document events. */
    public Structure.Node portable() { return portable(0); }
    private Structure.Node portable(int depth) {
        if(depth>=64)throw new IllegalArgumentException("Structure too deep");
        var nodes=new java.util.ArrayList<Structure.Node>();
        for(var child:children)nodes.add(child.portable(depth+1));
        return new Structure.Node(id,Structure.Role.valueOf(role.name()),
                Structure.Origin.valueOf(origin.name()),text,nodes);
    }
}
