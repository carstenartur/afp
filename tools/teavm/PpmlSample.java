// SPDX-License-Identifier: MIT
import io.github.carstenartur.ppml.PpmlWriter;
import io.github.carstenartur.ppml.PpmlWriter.Mark;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import javax.imageio.ImageIO;

/** Two fictional recipients share one background across three PPML pages. */
public final class PpmlSample {
    private static final Color PAPER = new Color(0xfaf8ef), INK = new Color(0x102f37);
    private static final Color TEAL = new Color(0x00776e), RUST = new Color(0xb84120);
    private static final Color MINT = new Color(0x98f1d0), RULE = new Color(0xc0cfc8);
    private static final int SCALE = 3;

    public static void main(String[] args) throws IOException {
        var directory = Files.createDirectories(Path.of(args[0]));
        var writer = new PpmlWriter();
        int frame = object(writer, artwork(420, 536, PpmlSample::frame));
        for (int page = 1; page <= 3; page++) {
            int number = page;
            var body = artwork(364, 366, g -> body(g, number));
            int variable = object(writer, body);
            writer.page(420, 536, page != 2, List.of(new Mark(frame, 0, 0), new Mark(variable, 28, 84)));
            if (page == 1) thumbnail(body, directory.resolve("muster.png"));
        }
        try (var stream = Files.newOutputStream(directory.resolve("muster.zip"))) {
            writer.write(stream);
        }
    }

    private static int object(PpmlWriter writer, BufferedImage image) throws IOException {
        var bytes = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "png", bytes)) throw new IOException("Missing PNG encoder");
        return writer.object("image/png", bytes.toByteArray(), image.getWidth()/SCALE, image.getHeight()/SCALE);
    }

    private static BufferedImage artwork(int width, int height, Consumer<Graphics2D> draw) {
        var image = new BufferedImage(width*SCALE, height*SCALE, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        try {
            g.scale(SCALE, SCALE);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(PAPER);
            g.fillRect(0, 0, width, height);
            draw.accept(g);
        } finally {
            g.dispose();
        }
        return image;
    }

    private static void text(Graphics2D g, String value, int x, int y, int size, Color ink, int style) {
        g.setColor(ink);
        g.setFont(new Font(Font.SANS_SERIF, style, size));
        g.drawString(value, x, y);
    }

    private static void frame(Graphics2D g) {
        g.setColor(INK);
        g.fillRect(0, 0, 420, 70);
        g.setColor(MINT);
        g.fillOval(28, 21, 28, 28);
        g.setColor(INK);
        g.fillOval(40, 23, 20, 20);
        text(g, "Musterauftrag", 69, 41, 17, Color.WHITE, Font.BOLD);
        text(g, "PPML    /    3.0", 305, 40, 11, MINT, Font.BOLD);
        g.setColor(RULE);
        g.drawLine(28, 464, 392, 464);
        text(g, "01   /   Gemeinsamer Seitenrahmen", 28, 489, 11, INK, Font.BOLD);
        text(g, "02   /   Variable Inhalte je Seite", 28, 509, 11, INK, Font.BOLD);
        int x = 292;
        for (var color : List.of(INK, TEAL, MINT, new Color(0xf2bc42), RUST)) {
            g.setColor(color);
            g.fillRect(x, 487, 20, 20);
            x += 20;
        }
    }

    private static void body(Graphics2D g, int page) {
        boolean first = page < 3;
        var accent = first ? TEAL : RUST;
        text(g, first ? "DOKUMENT   01" : "DOKUMENT   02", 0, 23, 12, accent, Font.BOLD);
        String position = first ? "Seite " + page + " von 2" : "Seite 1 von 1";
        text(g, position, 277, 23, 12, INK, Font.PLAIN);
        g.setColor(RULE);
        g.drawLine(0, 37, 363, 37);
        String title = switch (page) {
            case 1 -> "Auftakt";
            case 2 -> "Folgeseite";
            default -> "Neuer Empfänger";
        };
        text(g, title, 0, 82, 30, INK, Font.BOLD);
        g.setColor(accent);
        g.fillRect(0, 104, 364, 140);
        g.setClip(92, 104, 272, 140);
        g.setColor(first ? new Color(0x81d8bb) : new Color(0xffcb70));
        g.setStroke(new BasicStroke(3));
        int centerX = 270 - 80*(page-1), centerY = 160 + 14*(page-1);
        for (int r = 8; r < 200; r += 10) g.drawOval(centerX-r, centerY-r, r*2, r*2);
        g.setClip(null);
        text(g, "0" + page, 14, 224, 45, Color.WHITE, Font.BOLD);
        var copy = switch (page) {
            case 1 -> List.of("Das erste Dokument enthält zwei Seiten.",
                    "Blättere zur zweiten Seite. Die türkisfarbene",
                    "Kennzeichnung bleibt bei diesem Empfänger.");
            case 2 -> List.of("Beide Seiten gehören zum ersten Dokument.",
                    "Wähle jetzt unter „Dokument“ den zweiten",
                    "Eintrag. Du springst direkt zum nächsten Brief.");
            default -> List.of("Hier beginnt das zweite Dokument. Es hat",
                    "nur eine Seite. Kopf und Fuß verwenden",
                    "dieselbe Grafik wie im ersten Dokument.");
        };
        int y = 281;
        for (String line : copy) {
            text(g, line, 0, y, 14, INK, Font.PLAIN);
            y += 22;
        }
    }

    private static void thumbnail(BufferedImage body, Path path) throws IOException {
        // Crop the first page's banner to the same 5:2 ratio as the AFP panoramas.
        var image = new BufferedImage(800, 320, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(body, 0, 0, 800, 320, 7*SCALE, 104*SCALE, 357*SCALE, 244*SCALE, null);
        } finally {
            g.dispose();
        }
        if (!ImageIO.write(image, "png", path.toFile())) throw new IOException("Missing PNG encoder");
    }
}
