package io.github.carstenartur.afp.model;

import java.util.List;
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
}
