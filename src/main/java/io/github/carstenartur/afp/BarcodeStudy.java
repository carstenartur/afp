// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.NotFoundException;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;
import io.github.carstenartur.document.analysis.PrintJob;
import io.github.carstenartur.document.analysis.StudySink;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * Check one expected symbol per region in the actual white-backed analysis raster.
 * Each region includes its clear border. The same template applies on every side.
 * Use a new study per job. Read results only after a successful scan.
 */
public final class BarcodeStudy implements StudySink {
    private static final int MAX_CHECKS = 100_000;
    private static final List<BarcodeFormat> FORMATS = List.of(BarcodeFormat.QR_CODE,
            BarcodeFormat.DATA_MATRIX, BarcodeFormat.CODE_128, BarcodeFormat.PDF_417);

    public record Region(int x, int y, int width, int height) {
        public Region {
            if (x < 0 || y < 0 || width < 1 || height < 1
                    || (long)x + width > 16384 || (long)y + height > 32768)
                throw new IllegalArgumentException("Invalid barcode region");
        }
        private boolean overlaps(Region other) {
            return x < other.x + other.width && other.x < x + width
                    && y < other.y + other.height && other.y < y + height;
        }
    }

    public enum Match { UNCHECKED, MATCH, MISMATCH }

    /** Format is null for unreadable symbols. Zero duplicate coordinates mean first occurrence. */
    public record Check(int page, int region, BarcodeFormat format, int quietPixels,
                        int duplicatePage, int duplicateRegion, Match expectation) {}

    private record Address(int page, int region) {}
    private record Expected(BarcodeFormat format, String digest) {}

    private final List<Region> template;
    private final Map<Address, Expected> expected = new HashMap<>();
    private final Map<String, Address> seen = new HashMap<>();
    private final List<Check> checks = new ArrayList<>();
    private final List<Crop> crops = new ArrayList<>();
    private int stride, nextRow, height;

    /** An empty template checks a single symbol on the whole page. */
    public BarcodeStudy(List<Region> regions) {
        template = List.copyOf(regions);
        if (template.size() > 64) throw new IllegalArgumentException("Too many barcode regions");
        for (int i = 0; i < template.size(); i++)
            for (int j = 0; j < i; j++)
                if (template.get(i).overlaps(template.get(j)))
                    throw new IllegalArgumentException("Overlapping barcode regions");
    }

    /** Optional exact, complete page/region-to-value mapping. Indexes are one-based. */
    public void expect(int page, int region, BarcodeFormat format, String value) {
        if (!checks.isEmpty() || !crops.isEmpty()) throw new IllegalStateException("Scan already started");
        if (page < 1 || region < 1 || region > Math.max(1, template.size()) || !FORMATS.contains(format)
                || expected.size() >= MAX_CHECKS || value.isEmpty()
                || expected.putIfAbsent(new Address(page, region), new Expected(format, digest(value))) != null)
            throw new IllegalArgumentException("Invalid or duplicate barcode expectation");
    }

    private static String digest(String value) {
        try {
            byte[] data = value.getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override public void beginSide(int width, int height) {
        if (!crops.isEmpty()) throw new IllegalStateException("Unfinished side");
        stride = width;
        this.height = height;
        nextRow = 0;
        var regions = template.isEmpty() ? List.of(new Region(0, 0, width, height)) : template;
        if (checks.size() + regions.size() > MAX_CHECKS)
            throw new IllegalArgumentException("Too many barcode checks");
        long pixels = 0;
        for (var r : regions) {
            pixels += (long)r.width * r.height;
            if (r.x + r.width > width || r.y + r.height > height || pixels > 16_000_000)
                throw new IllegalArgumentException("Barcode regions outside page or above pixel limit");
            crops.add(new Crop(r));
        }
    }

    @Override public void strip(int top, int rows, int[] pixels) {
        if (top != nextRow || rows < 1 || rows > height - top || (long)rows * stride > pixels.length)
            throw new IllegalArgumentException("Invalid barcode raster strip");
        for (var crop : crops) crop.copy(top, rows, stride, pixels);
        nextRow += rows;
    }

    @Override public void accept(PrintJob.Side side) {
        if (crops.isEmpty() || nextRow != height) throw new IllegalStateException("Incomplete barcode raster");
        int index = 0;
        for (var crop : crops) {
            var address = new Address(side.number(), ++index);
            var wanted = expected.get(address);
            if (!expected.isEmpty() && wanted == null)
                throw new IllegalArgumentException("Missing barcode expectation");
            var result = crop.read();
            var format = result == null ? null : result.getBarcodeFormat();
            var id = result == null ? null : digest(result.getText());
            var previous = result == null ? null : seen.putIfAbsent(id, address);
            var match = wanted == null ? Match.UNCHECKED
                    : wanted.format == format && wanted.digest.equals(id) ? Match.MATCH : Match.MISMATCH;
            checks.add(new Check(side.number(), index, format, result == null ? 0 : crop.quietPixels(format),
                    previous == null ? 0 : previous.page, previous == null ? 0 : previous.region, match));
        }
        crops.clear();
    }

    public List<Check> results() {
        if (!crops.isEmpty()) throw new IllegalStateException("Unfinished side");
        if (!expected.isEmpty() && checks.size() != expected.size())
            throw new IllegalArgumentException("Unexpected number of barcode expectations");
        return List.copyOf(checks);
    }

    /** Own only luminance samples within the template, never the borrowed ARGB band. */
    private static final class Crop {
        private final Region box;
        private final byte[] gray;
        private int left, right, top, bottom;
        private boolean rotated;

        Crop(Region box) {
            this.box = box;
            gray = new byte[box.width * box.height];
            left = right = box.width;
            top = bottom = box.height;
        }

        void copy(int start, int rows, int stride, int[] pixels) {
            int end = Math.min(start + rows, box.y + box.height);
            for (int row = Math.max(box.y, start); row < end; row++) {
                int offset = (row - start) * stride + box.x;
                int y = row - box.y;
                for (int x = 0; x < box.width; x++) {
                    int color = pixels[offset + x];
                    int luminance = ((color >> 16 & 255) + 2 * (color >> 8 & 255) + (color & 255)) / 4;
                    gray[y * box.width + x] = (byte)luminance;
                    if (luminance < 192) {
                        left = Math.min(left, x);
                        right = Math.min(right, box.width - 1 - x);
                        top = Math.min(top, y);
                        bottom = Math.min(bottom, box.height - 1 - y);
                    }
                }
            }
        }

        int quietPixels(BarcodeFormat format) {
            if (format == BarcodeFormat.CODE_128) return rotated ? Math.min(top, bottom) : Math.min(left, right);
            return Math.min(Math.min(left, right), Math.min(top, bottom));
        }

        Result read() {
            if (left == box.width) return null;
            // The Data Matrix detector searches from the image centre. Keep a
            // symmetric border even for a symbol near a corner of the page.
            int dx = Math.min(32, Math.min(left, right));
            int dy = Math.min(32, Math.min(top, bottom));
            var source = new PlanarYUVLuminanceSource(gray, box.width, box.height,
                    left - dx, top - dy, box.width - left - right + 2 * dx,
                    box.height - top - bottom + 2 * dy, false);
            var result = decode(source, FORMATS, DecodeHintType.TRY_HARDER);
            if (result != null) return result;
            // Pure mode helps with isolated, tightly cropped Data Matrix symbols.
            result = decode(source, List.of(BarcodeFormat.DATA_MATRIX),
                    DecodeHintType.PURE_BARCODE);
            if (result != null) return result;
            // PlanarYUVLuminanceSource does not provide rotation to the linear reader.
            byte[] turned = new byte[gray.length];
            for (int y = 0; y < box.height; y++)
                for (int x = 0; x < box.width; x++)
                    turned[x * box.height + box.height - 1 - y] = gray[y * box.width + x];
            rotated = true;
            var linear = new PlanarYUVLuminanceSource(turned, box.height, box.width, 0, 0,
                    box.height, box.width, false);
            return decode(linear, List.of(BarcodeFormat.CODE_128),
                    DecodeHintType.TRY_HARDER);
        }

        private static Result decode(PlanarYUVLuminanceSource source, List<BarcodeFormat> formats,
                                     DecodeHintType mode) {
            var bitmap = new BinaryBitmap(new HybridBinarizer(source));
            try {
                return new MultiFormatReader().decode(bitmap,
                        Map.of(DecodeHintType.POSSIBLE_FORMATS, formats, mode, true));
            } catch (NotFoundException e) {
                return null;
            }
        }
    }
}
