package io.github.carstenartur.afp;

import io.github.carstenartur.document.print.SheetPlan;
import io.github.carstenartur.document.print.SheetPlan.Media;
import io.github.carstenartur.document.print.SheetPlan.Sides;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Opt-in one-up planning for a single form map and internal medium maps.
 * This pass never alters the logical pages or the tolerant reader.
 * Validate the input separately before production use.
 */
public final class AfpSheetPlanner {
    /** OUTER_GROUPS also starts a fresh sheet before and after each top-level named group. */
    public enum Breaks { DOCUMENTS, OUTER_GROUPS }

    private final Media defaults;
    private final Breaks breaks;
    private final SheetPlan.Builder plan = new SheetPlan.Builder();
    private final Map<String,Media> maps = new HashMap<>();
    private final Map<Integer,Control> controls = new HashMap<>();
    private Media active, first;
    private String name;
    private byte[] counts;
    private boolean form;

    private AfpSheetPlanner(Media defaults, Breaks breaks) {
        this.defaults = Objects.requireNonNull(defaults);
        this.breaks = Objects.requireNonNull(breaks);
        this.active = defaults;
    }

    /** Default to one simplex copy. Keep separate recipients on separate sheets. */
    public static SheetPlan plan(InputStream input) throws IOException {
        return plan(input, Media.DEFAULT, Breaks.OUTER_GROUPS);
    }

    public static SheetPlan plan(InputStream input, Media defaults, Breaks breaks) throws IOException {
        return new AfpSheetPlanner(defaults, breaks).scan(input);
    }

    /** Apply only form-map controls from the caller's validated resource streams. */
    static SheetPlan plan(InputStream input, AfpResourceLibrary library) throws IOException {
        var reader = new AfpSheetPlanner(Media.DEFAULT, Breaks.OUTER_GROUPS);
        library.apply(new AfpListener() {
            private final AfpScanner.Scope externalForm = new AfpScanner.Scope(0,List.of(),0,0,List.of(0xd3a8cd));
            private boolean inside;

            @Override public void field(StructuredField field) {
                if (field.identifier()==0xd3a8cd) inside=true;
                if (!inside) return;
                try { reader.accept(externalForm,field); }
                catch (IOException e) { throw new UncheckedIOException(e); }
                if (field.identifier()==0xd3a9cd) inside=false;
            }
        });
        return reader.scan(input);
    }

    private SheetPlan scan(InputStream input) throws IOException {
        AfpScanner.Diagnostic[] firstIssue = {null};
        AfpScanner.scan(input, AfpScanner.Mode.COMPATIBLE, entry -> {
            try {
                accept(entry.scope(),entry.field());
            } catch (IOException e) {
                throw new IOException("AFP sheet plan at byte " + entry.offset() + ": " + e.getMessage(), e);
            }
        }, issue -> { if (firstIssue[0] == null) firstIssue[0] = issue; });
        if (firstIssue[0] != null)
            throw new IOException("AFP structure at byte " + firstIssue[0].offset() + ": " + firstIssue[0].message());
        return plan.build();
    }

    // AFPC-0004-10, pp. 93–95. A new invocation ejects even when it selects the same map.
    private void accept(AfpScanner.Scope scope, StructuredField field) throws IOException {
        int id = field.identifier();
        switch (id) {
            case 0xd3a8cd -> {
                if (form || scope.document() != 0) throw new IOException("Expected one print-file form map");
                form = true;
            }
            case 0xd3a8a8 -> {
                plan.eject();
                active = first == null ? defaults : first;
            }
            case 0xd3a8ad, 0xd3a9ad -> {
                if (breaks == Breaks.OUTER_GROUPS && scope.groups().size() == 1) plan.eject();
            }
            case 0xd3a8af -> {
                if (scope.page() > 1_000_000) throw new IOException("Sheet plan page limit");
                byte[] b = payload(field);
                for (int p = 8; p < b.length; ) {
                    int n = b[p] & 255;
                    if (n < 2 || n > b.length - p || b[p+1] == (byte)0x81)
                        throw new IOException("Unsupported BPG triplet or explicit page position");
                    p += n;
                }
                plan.page(active);
            }
            case 0xd3abcc -> {
                if (scope.document() == 0 || scope.page() != 0 || name != null)
                    throw new IOException("IMM outside a document page boundary");
                active = maps.get(mapName(payload(field)));
                if (active == null) throw new IOException("Unresolved IMM");
                plan.eject();
            }
            case 0xd3a8cc -> {
                if (name != null || scope.page() != 0 || maps.size() >= 4096 ||
                        scope.document() == 0 && !scope.domains().contains(0xd3a8cd))
                    throw new IOException("Invalid medium map scope or map limit");
                name = mapName(payload(field));
                counts = null;
                controls.clear();
            }
            case 0xd3a288 -> {
                if (name == null || counts != null) throw new IOException("Unexpected MCC");
                counts = payload(field);
                if (counts.length != 6 && counts.length != 12)
                    throw new IOException("Expected one simplex subgroup or a duplex pair");
            }
            case 0xd3a788 -> {
                byte[] b = payload(field);
                if (counts == null || name == null || b.length < 2 || b.length % 2 != 0 ||
                        b[0] <= 0 || b[1] != -1 || controls.putIfAbsent((int)b[0], control(b)) != null)
                    throw new IOException("Invalid or duplicate MMC");
            }
            case 0xd3a9cc -> {
                byte[] end = payload(field);
                if (name == null || counts == null || end.length != 0 && !mapName(end).equals(name))
                    throw new IOException("Unmatched medium map or missing MCC");
                Media media = media();
                if (scope.document() != 0) {
                    active = media;
                    plan.eject();
                } else {
                    if (maps.putIfAbsent(name, media) != null) throw new IOException("Duplicate medium map");
                    if (first == null) first = media;
                }
                name = null;
            }
            case 0xd3acaf, 0xd3b1af -> {
                byte[] b = payload(field);
                if (id == 0xd3acaf ? !Arrays.equals(b, new byte[6]) : !defaultPositions(b))
                    throw new IOException("Unsupported page positions");
            }
            case 0xd3a088, 0xd3a7af, 0xd3ab88, 0xd3abcd, 0xd3abea, 0xd3b1df ->
                    throw new IOException("Unsupported finishing, modification or media selection");
            default -> { }
        }
    }

    private static boolean defaultPositions(byte[] b) {
        if (b.length == 11 && b[0] == 1 && b[1] == 10) {
            for (int i = 2; i < 11; i++) if (b[i] != 0) return false;
            return true;
        }
        if (b.length != 21 || b[0] != 0 || b[1] != 10 || b[11] != 10 || b[20] != 1) return false;
        for (int i = 2; i < 20; i++) if (i != 11 && b[i] != 0) return false;
        return true;
    }

    private static byte[] payload(StructuredField field) throws IOException {
        if ((field.flags() & 0x20) != 0) throw new IOException("Segmented sheet control");
        return field.payload();
    }

    private static String mapName(byte[] b) throws IOException {
        if (b.length != 8) throw new IOException("Expected an eight-byte medium map name without triplets");
        return FormResources.key(b, 0);
    }

    // AFPC-0004-10, pp. 233–234. Duplex counts are two consecutive, equally sized ranges.
    private Media media() throws IOException {
        int copies = FontTriplets.u16(counts, 2);
        Control front = subgroup(0, 1, copies);
        if (front.sides == Sides.SIMPLEX) {
            if (counts.length != 6) throw new IOException("Multiple simplex subgroups");
        } else if (counts.length != 12 || !front.equals(subgroup(6, copies+1, 2*copies))) {
            throw new IOException("Duplex requires a matching back subgroup");
        }
        return new Media(front.sides, front.tray, copies);
    }

    private Control subgroup(int p, int start, int end) throws IOException {
        if (end < start || end - start >= 255 || FontTriplets.u16(counts, p) != start ||
                FontTriplets.u16(counts, p+2) != end || counts[p+4] != 0)
            throw new IOException("Invalid MCC copy range");
        int id = counts[p+5] & 255;
        if (id == 0) return new Control(defaults.sides(), defaults.tray());
        Control value = controls.get(id);
        if (value == null) throw new IOException("MCC references missing MMC " + id);
        return value;
    }

    private record Control(Sides sides, int tray) {}

    // AFPC-0004-10, pp. 276–283. Tray numbers remain device-independent AFP selectors.
    private Control control(byte[] b) throws IOException {
        int tray = defaults.tray(), format = 1, last = -1;
        Sides sides = defaults.sides();
        for (int p = 2; p < b.length; p += 2) {
            int key = b[p] & 255, value = b[p+1] & 255;
            if (key <= last) throw new IOException("Duplicate or unordered MMC keyword");
            last = key;
            switch (key) {
                case 0xe0 -> {
                    if (value != 1 && value != 2) throw new IOException("Unknown media source format");
                    format = value;
                }
                case 0xe1 -> {
                    if (value == 0 || format == 1 && value > 4 && value != 0x41 && value != 0x64)
                        throw new IOException("Invalid media source");
                    tray = value;
                }
                case 0xf4 -> sides = switch (value) {
                    case 1 -> Sides.SIMPLEX;
                    case 2 -> Sides.DUPLEX;
                    case 3 -> Sides.TUMBLE;
                    default -> throw new IOException("Invalid duplex control");
                };
                case 0xfc -> { if (value != 1) throw new IOException("Only one-up supported"); }
                default -> throw new IOException("Unsupported MMC keyword " + Integer.toHexString(key));
            }
        }
        return new Control(sides, tray);
    }
}
