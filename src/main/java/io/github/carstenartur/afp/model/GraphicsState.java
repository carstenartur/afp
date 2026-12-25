package io.github.carstenartur.afp.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import io.github.carstenartur.afp.render.PageModel;

/** Immutable interpreter state. Clips retain the transform active when established. */
public record GraphicsState(Transform transform, List<Clip> clips, Integer fillArgb,
                            Integer strokeArgb, double strokeWidth) {
    public static final GraphicsState INITIAL =
            new GraphicsState(Transform.IDENTITY, List.of(), 0xff000000, 0xff000000, 1);
    public GraphicsState {
        Objects.requireNonNull(transform);
        clips = List.copyOf(clips);
        if (!Double.isFinite(strokeWidth) || strokeWidth <= 0) {
            throw new IllegalArgumentException("Invalid stroke width");
        }
    }

    public record Clip(List<PageModel.Segment> segments, Transform transform) {
        public Clip {
            segments = List.copyOf(segments);
            Objects.requireNonNull(transform);
            if (segments.isEmpty() || !(segments.getFirst() instanceof PageModel.Move)) {
                throw new IllegalArgumentException("Clip must start with move");
            }
        }
    }

    public GraphicsState concatenate(Transform local) {
        return new GraphicsState(transform.compose(local), clips, fillArgb, strokeArgb, strokeWidth);
    }

    /** Adds an intersecting clip without altering previous clip coordinates. */
    public GraphicsState clip(List<PageModel.Segment> segments) {
        var next = new ArrayList<>(clips);
        next.add(new Clip(segments, transform));
        return new GraphicsState(transform, next, fillArgb, strokeArgb, strokeWidth);
    }

    public GraphicsState paint(Integer fill, Integer stroke, double width) {
        return new GraphicsState(transform, clips, fill, stroke, width);
    }
}
