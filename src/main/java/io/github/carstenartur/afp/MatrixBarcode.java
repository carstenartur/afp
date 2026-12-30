package io.github.carstenartur.afp;

import static io.github.carstenartur.afp.FontTriplets.u16;

import com.google.zxing.Dimension;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.datamatrix.encoder.*;
import com.google.zxing.oned.Code128Writer;
import com.google.zxing.pdf417.encoder.PDF417;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.google.zxing.qrcode.encoder.Encoder;
import io.github.carstenartur.afp.model.DocumentBudget;
import io.github.carstenartur.afp.model.Transform;
import io.github.carstenartur.afp.render.PageModel;
import java.io.IOException;
import java.util.*;

/** Page-relative BCOCA subset. The caller supplies the quiet zone and readable text separately. */
final class MatrixBarcode {
    private static final int CODE128 = 0x1102, DATA_MATRIX = 0x1c00, PDF_417 = 0x1e00, QR = 0x2002;
    private String name;
    private ObjectAreaDescriptor area;
    private ObjectAreaPosition origin;
    private int units, type, turns;
    private double module, barHeight;

    boolean accept(StructuredField field, List<PageModel.Mark> marks, DocumentBudget budget) throws IOException {
        int id = field.identifier();
        if (id != 0xd3a8eb && name == null) return false;
        byte[] b = field.body();
        switch (id) {
            case 0xd3a8eb -> {
                if (name != null) throw new IOException("Nested barcode");
                name = FormResources.key(b, 0);
                area = null;
                origin = null;
                units = 0;
            }
            case 0xd3a8c7, 0xd3a9c7 -> { }
            case 0xd3a66b -> area = ObjectAreaDescriptor.read(b);
            case 0xd3ac6b -> {
                if (b.length != 24 || b[23] != 1) throw new IOException("Expected page-relative barcode");
                turns = u16(b, 8) / 0x2d00;
                if (turns != 0) {
                    if (turns > 3 || u16(b, 8) % 0x2d00 != 0 || u16(b, 10) != (turns+1)%4 * 0x2d00)
                        throw new IOException("Unsupported barcode area orientation");
                    b[8] = 0;
                    b[10] = 0x2d;
                }
                b[23] = 0;
                origin = ObjectAreaPosition.read(b);
            }
            case 0xd3abeb -> {
                if (!Arrays.equals(b, new byte[]{0,5,3,4,0})) throw new IOException("Unsupported barcode mapping");
            }
            case 0xd3a6eb -> descriptor(b);
            case 0xd3eeeb -> symbol(b, budget, marks);
            case 0xd3a9eb -> {
                if (!FormResources.key(b, 0).equals(name)) throw new IOException("Barcode name mismatch");
                name = null;
            }
            default -> throw new IOException("Invalid barcode field");
        }
        return true;
    }

    // AFPC-0005-10, BSD and Table 13. Select explicit geometry or the recommended defaults.
    private void descriptor(byte[] b) throws IOException {
        if (b.length != 23 || u16(b, 0) != 0 || (units = u16(b, 2)) == 0 || units != u16(b, 4)
                || u16(b, 6) != 65535 || u16(b, 8) != 65535 || u16(b, 10) != 0
                || u16(b, 15) != 0 && u16(b, 15) != 0xff07 || b[17] == 0)
            throw new IOException("Unsupported BCOCA descriptor");
        type = u16(b, 12);
        int mils = switch (type) {
            case CODE128 -> 13;
            case DATA_MATRIX -> 21;
            case PDF_417 -> 14;
            case QR -> 12;
            default -> throw new IOException("Unsupported BCOCA type or modifier");
        };
        module = (b[17] == -1 ? mils : b[17] & 255) * 0.072;
        int height = u16(b, 18);
        if ((type == PDF_417 || type == CODE128) && height != 65535 &&
                (height == 0 || height > 32767 || b[20] == 0)) throw new IOException("Invalid bar height");
        barHeight = height == 65535 ? 0 : height * 720.0 / units * (b[20] & 255);
    }

    @FunctionalInterface private interface Ink { boolean black(int column, int row); }
    private record Symbol(int width, int height, double pitch, Ink ink) {}

    private void symbol(byte[] b, DocumentBudget budget, List<PageModel.Mark> marks) throws IOException {
        if (b.length < 6 || b.length > 1039 || b[0] != (byte)0x80 || area == null || origin == null || units == 0)
            throw new IOException("Unsupported barcode data or incomplete environment");
        Symbol symbol;
        try {
            symbol = switch (type) {
                case CODE128 -> code128(b);
                case DATA_MATRIX -> dataMatrix(b);
                case QR -> qr(b);
                case PDF_417 -> pdf417(b);
                default -> throw new IOException("Missing barcode type");
            };
        } catch (WriterException | IllegalArgumentException | IllegalStateException e) {
            throw new IOException("Cannot encode barcode with the requested size and options", e);
        }
        var box = area.resolve(origin);
        double x = u16(b, 1)*720.0/units, y = u16(b, 3)*720.0/units;
        if (x + symbol.width*module > box.width() || y + symbol.height*symbol.pitch > box.height())
            throw new IOException("Barcode outside object area");
        var transform = new Transform(1, 0, 0, 1, box.x(), box.y())
                .compose(Transform.rotation(90*turns, 0, 0));
        // Horizontal runs avoid internal antialias seams. Keep individual paths below the raster replay limit.
        var path = new ArrayList<PageModel.Segment>();
        for (int row = 0; row < symbol.height; row++) {
            for (int col = 0; col < symbol.width; ) {
                if (!symbol.ink.black(col, row)) { col++; continue; }
                int start = col++;
                while (col < symbol.width && symbol.ink.black(col, row)) col++;
                budget.reserveOutlineSegments(5);
                double left = x + start*module, right = x + col*module, top = y + row*symbol.pitch;
                var first = transform.apply(left, top);
                path.add(new PageModel.Move(first.x(), first.y()));
                line(path, transform, right, top);
                line(path, transform, right, top + symbol.pitch);
                line(path, transform, left, top + symbol.pitch);
                path.add(new PageModel.Close());
                if (path.size() >= 2500) {
                    marks.add(new PageModel.Path(path, 0xff000000, null, 1));
                    path.clear();
                }
            }
        }
        if (!path.isEmpty()) marks.add(new PageModel.Path(path, 0xff000000, null, 1));
    }

    private static void line(List<PageModel.Segment> path, Transform transform, double x, double y) {
        var point = transform.apply(x, y);
        path.add(new PageModel.To(point.x(), point.y()));
    }

    // AFPC-0005-10, Code 128 modifier 02 and Fig. 18 (CPGID 1303).
    private Symbol code128(byte[] b) throws IOException {
        if (b.length > 85) throw new IOException("Code 128 data limit");
        var text = new StringBuilder();
        for (int i = 5; i < b.length; i++) text.append(codePage1303(b[i] & 255));
        boolean[] bars = new Code128Writer().encode(text.toString());
        double height = barHeight == 0 ? Math.max(18, bars.length * module * 0.15) : barHeight;
        return new Symbol(bars.length, 1, height, (col, row) -> bars[col]);
    }

    private static char codePage1303(int value) throws IOException {
        if (value >= 0xf0 && value <= 0xf9) return (char)('0' + value - 0xf0);
        int upper = value | 0x40;
        int base = (value & 0x40) == 0 ? 'a' : 'A';
        if (upper >= 0xc1 && upper <= 0xc9) return (char)(base + upper - 0xc1);
        if (upper >= 0xd1 && upper <= 0xd9) return (char)(base + 9 + upper - 0xd1);
        if (upper >= 0xe2 && upper <= 0xe9) return (char)(base + 18 + upper - 0xe2);
        return switch (value) {
            case 0x40 -> ' ';
            case 0x4b -> '.';
            case 0x60 -> '-';
            case 0x61 -> '/';
            case 0x6b -> ',';
            case 0x7a -> ':';
            case 0x7b -> '#';
            default -> throw new IOException("Unsupported Code 128 character");
        };
    }

    private static String ascii(byte[] b, int start) throws IOException {
        if (b.length <= start || b[5] != 0 && b[5] != 0x40)
            throw new IOException("Unsupported barcode flags or empty payload");
        var text = new StringBuilder();
        for (int i = start; i < b.length; i++) {
            if (b[i] < 32 || b[i] > 126 || b[i] == 0x5c && b[5] == 0)
                throw new IOException("Expected printable ASCII without escape sequences");
            text.append((char)b[i]);
        }
        return text.toString();
    }

    private static void zeros(byte[] b, int start, int end) throws IOException {
        for (int i = start; i < end; i++) if (b[i] != 0) throw new IOException("Unsupported barcode options");
    }

    // AFPC-0005-10, pp. 107–110. A finder pattern surrounds every data region.
    private Symbol dataMatrix(byte[] b) throws IOException {
        String text = ascii(b, 15);
        zeros(b, 10, 15);
        int w = u16(b, 6), h = u16(b, 8);
        var size = w == 0 && h == 0 ? null : new Dimension(w, h);
        var shape = SymbolShapeHint.FORCE_NONE;
        var encoded = HighLevelEncoder.encodeHighLevel(text, shape, size, size);
        var info = SymbolInfo.lookup(encoded.length(), shape, size, size, false);
        if (info == null) throw new IOException("Invalid Data Matrix size or capacity");
        var matrix = new DefaultPlacement(ErrorCorrection.encodeECC200(encoded, info),
                info.getSymbolDataWidth(), info.getSymbolDataHeight());
        matrix.place();
        int rw = info.matrixWidth + 2, rh = info.matrixHeight + 2;
        return new Symbol(info.getSymbolWidth(), info.getSymbolHeight(), module, (col, row) -> {
            int dx = col % rw, dy = row % rh;
            if (dx == 0 || dy == rh-1) return true;
            if (dy == 0) return dx%2 == 0;
            if (dx == rw-1) return dy%2 == 1;
            return matrix.getBit(col - 2*(col/rw) - 1, row - 2*(row/rh) - 1);
        });
    }

    // AFPC-0005-10, pp. 126–133. Model 2, no append, FNC1 or image extension.
    private Symbol qr(byte[] b) throws IOException, WriterException {
        String text = ascii(b, 14);
        zeros(b, 9, 14);
        int version = b[7] & 255, level = b[8] & 255;
        if (b[6] != 0 || version > 40 || level > 3 || text.indexOf('~') >= 0)
            throw new IOException("Unsupported QR Code conversion, version or correction level");
        Map<EncodeHintType,?> hints = version == 0 ? Map.of() : Map.of(EncodeHintType.QR_VERSION, version);
        var matrix = Encoder.encode(text, ErrorCorrectionLevel.values()[level], hints).getMatrix();
        return new Symbol(matrix.getWidth(), matrix.getHeight(), module, (col, row) -> matrix.get(col, row) == 1);
    }

    // AFPC-0005-10, Table 28. ZXing exposes PDF417 rows in bottom-to-top order.
    private Symbol pdf417(byte[] b) throws IOException, WriterException {
        String text = ascii(b, 11);
        zeros(b, 9, 11);
        int columns = b[6] & 255, rows = b[7] & 255, security = b[8] & 255;
        if (columns < 1 || columns > 30 || rows != 255 && (rows < 3 || rows > 90 || rows*columns > 928)
                || security > 8) throw new IOException("Invalid PDF417 parameters");
        var encoder = new PDF417();
        encoder.setDimensions(columns, columns, Math.min(90, 928/columns), rows == 255 ? 3 : rows);
        encoder.generateBarcodeLogic(text, security);
        byte[][] matrix = encoder.getBarcodeMatrix().getMatrix();
        double pitch = barHeight == 0 ? 4*module : barHeight;
        return new Symbol(matrix[0].length, matrix.length, pitch, (col, row) -> matrix[matrix.length-1-row][col] == 1);
    }
}
