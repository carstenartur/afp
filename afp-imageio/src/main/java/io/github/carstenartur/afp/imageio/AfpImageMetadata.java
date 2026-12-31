// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp.imageio;

import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataFormatImpl;
import javax.imageio.metadata.IIOMetadataNode;
import org.w3c.dom.Node;

/** Physical bounds and structural ordinals. No personal names, tags or notes. */
public final class AfpImageMetadata extends IIOMetadata {
    private final int document, groupDepth, width, height;
    private final double widthPt, heightPt;
    private final boolean cmyk;

    AfpImageMetadata(int document, int groupDepth, int width, int height,
                     double widthPt, double heightPt, boolean cmyk) {
        super(true, null, null, null, null);
        this.document = document;
        this.groupDepth = groupDepth;
        this.width = width;
        this.height = height;
        this.widthPt = widthPt;
        this.heightPt = heightPt;
        this.cmyk = cmyk;
    }

    /** One-based document ordinal or zero for standalone IOCA. */
    public int document() { return document; }
    public int groupDepth() { return groupDepth; }
    public double widthPt() { return widthPt; }
    public double heightPt() { return heightPt; }
    public boolean hasNativeCmyk() { return cmyk; }
    @Override public boolean isReadOnly() { return true; }
    @Override public void reset() {}
    @Override public void mergeTree(String name, Node root) { throw new IllegalStateException("Read-only metadata"); }

    @Override public Node getAsTree(String name) {
        if (!IIOMetadataFormatImpl.standardMetadataFormatName.equals(name))
            throw new IllegalArgumentException("Expected javax_imageio_1.0");
        return getStandardTree();
    }

    @Override protected IIOMetadataNode getStandardDimensionNode() {
        var node = new IIOMetadataNode("Dimension");
        pixel(node, "HorizontalPixelSize", widthPt, width);
        pixel(node, "VerticalPixelSize", heightPt, height);
        return node;
    }

    private static void pixel(IIOMetadataNode parent, String key, double points, int extent) {
        var child = new IIOMetadataNode(key);
        child.setAttribute("value", Double.toString(points * 25.4 / (72 * extent)));
        parent.appendChild(child);
    }
}
