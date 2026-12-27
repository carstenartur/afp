import io.github.carstenartur.afp.render.PageModel;

/** Bridge the viewer's page model to the portable PNG encoder. */
final class Png {
    static byte[] encode(PageModel.Image image) {
        return io.github.carstenartur.document.svg.Png.encode(image.pixelWidth(),image.pixelHeight(),image::pixel);
    }
}
