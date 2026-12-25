package io.github.carstenartur.afp.model;

import java.util.ArrayDeque;
import java.util.Objects;

/** Per-interpreter state stack with explicit nesting limit. */
public final class GraphicsStateStack {
    private final ArrayDeque<GraphicsState> saved = new ArrayDeque<>();
    private final int maximumDepth;
    private GraphicsState current = GraphicsState.INITIAL;

    public GraphicsStateStack(int maximumDepth) {
        if (maximumDepth < 1) throw new IllegalArgumentException("Invalid maximum depth");
        this.maximumDepth = maximumDepth;
    }

    public GraphicsState current() { return current; }
    public void set(GraphicsState state) { current = Objects.requireNonNull(state); }
    public int depth() { return saved.size(); }

    public void save() {
        if (saved.size() == maximumDepth) throw new IllegalStateException("Graphics stack limit");
        saved.push(current);
    }

    public void restore() {
        if (saved.isEmpty()) throw new IllegalStateException("Graphics stack underflow");
        current = saved.pop();
    }
}
