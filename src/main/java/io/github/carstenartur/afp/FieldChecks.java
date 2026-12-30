// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import java.util.Arrays;

/**
 * Checks the logical payload after extension, padding and segmentation have been handled.
 * One instance per validation. No resource is opened and no name or text enters a diagnostic.
 */
final class FieldChecks {
    @FunctionalInterface
    interface Reporter {
        /** Payload-relative offset, or -1 for a field-wide error. */
        void report(String code, int relativeOffset, String actual, String expected,
                    String message, String hint, String reference);
    }

    private static final int PGD = 0xd3a6af, OBD = 0xd3a66b, OBP = 0xd3ac6b, IOB = 0xd3afc3;
    private static final int TLE = 0xd3a090, IEL = 0xd3b2a7, MCF = 0xd3ab8a, MDR = 0xd3abc3;
    private static final int MPG = 0xd3abaf, IPG = 0xd3afaf;
    private static final int BDT = 0xd3a8a8, BNG = 0xd3a8ad, BPG = 0xd3a8af;
    private static final int BOC = 0xd3a892, BRS = 0xd3a8ce;
    private static final String SPEC = "AFPC-0004-10, p. ";
    private static final String ZERO = "Clear the reserved bytes.";
    private static final String RANGE = "Encode the value in the indicated range.";
    private static final String UNIT = "Specify a positive number of units per measurement base.";

    private final boolean[] pageFonts = new boolean[256];
    private final boolean[] objectFonts = new boolean[256];
    private boolean textEnvironment, legacyFonts, included;
    private int descriptorPosition, resourceBegin;
    private int sectionFont;
    private final boolean[] sections = new boolean[256];
    private PageKey mapped;
    private record PageKey(byte[] document, byte[] page, byte[] offset) {}

    private byte[] data;
    private int id;
    private AfpScanner.Scope scope;
    private Reporter reporter;
    private int errors, warnings;

    void accept(int id, byte[] payload, AfpScanner.Scope scope, Reporter out) {
        this.id = id;
        this.data = payload;
        this.scope = scope;
        this.reporter = out;
        errors = warnings = 0;
        try {
            if (resourceBegin != 0 && id != 0xd3eeee && id != BRS) {
                if (id != resourceBegin)
                    issue("BRS-002", -1, ValidationStream.name(id), ValidationStream.name(resourceBegin),
                            "Resource type differs from enclosed object",
                            "Correct the BRS type or supply the corresponding object.", "374, ObjType");
                resourceBegin = 0;
            }
            if (id == BRS) resourceBegin = 0;
            switch (id) {
                case BPG, 0xd3a8df -> {
                    Arrays.fill(pageFonts, false);
                    mapped = null;
                    legacyFonts = included = false;
                    descriptorPosition = 0;
                    triplets(8);
                }
                case BDT -> triplets(10); // BDT has two reserved bytes after its name.
                case 0xd3a8a5, 0xd3a8a7, BNG -> triplets(8);
                case BOC -> { if (data.length >= 8) group(8, data.length); }
                case BRS -> { if (data.length >= 10) group(10, data.length); }
                case 0xd3a8c9, 0xd3a8c7 -> {
                    descriptorPosition = 0;
                    if (id == 0xd3a8c7 && scope.domains().contains(0xd3a89b)) {
                        textEnvironment = true;
                        Arrays.fill(objectFonts, false);
                    }
                }
                case 0xd3a89b -> {
                    textEnvironment = false;
                    resetText();
                }
                case 0xd3ee9b -> textControls();
                case 0xd3b18a -> legacyFonts = true;
                case PGD -> pageDescriptor();
                case OBP -> position();
                case OBD, TLE, IEL -> group(0, data.length);
                case MCF, MDR, MPG -> mappings();
                case IOB -> includeObject();
                case IPG -> includePage();
                default -> { }
            }
        } finally {
            // In particular, never retain an opaque NOP or a callback closing over that NOP.
            this.data = null;
            this.scope = null;
            this.reporter = null;
        }
    }

    private void issue(String code, int at, String actual, String expected, String message,
                       String hint, String ref) {
        // Limit cascades without allowing warnings to conceal later errors.
        if (code.startsWith("W-") ? warnings++ >= 8 : errors++ >= 8) return;
        reporter.report("AFP-" + code, at, actual, expected, message, hint, SPEC + ref);
    }

    private int u(int i) { return data[i] & 255; }
    private int word(int i) { return (u(i) << 8) | u(i + 1); }
    private int three(int i) { return (word(i) << 8) | u(i + 2); }
    private static String hex(int n) { return "X'" + (n < 16 ? "0" : "") + Integer.toHexString(n) + "'"; }

    private boolean minimum(int length, String name, int page) {
        if (data.length >= length) return true;
        issue(name + "-001", -1, data.length + " bytes", "at least " + length + " bytes",
                "Incomplete " + name + " parameters", "Write all fixed parameters before any triplets.",
                page + ", " + name + " syntax");
        return false;
    }

    private void bound(String code, int at, int value, int lo, int hi, String name, String hint, int page) {
        if (value < lo || value > hi)
            issue(code, at, Integer.toString(value), lo + ".." + hi, name + " out of range", hint,
                    page + ", " + name + " (X'06')");
    }

    private void reserved(int at, int length, String ref) {
        for (int i = at; i < at + length; i++) {
            if (data[i] == 0) continue;
            issue("RES-001", i, "nonzero", "zero", "Reserved parameter is set", ZERO, ref + " (X'06')");
            break;
        }
    }

    private void bases(int at, boolean page) {
        String ref = page ? "310, PGD" : "388, Measurement Units";
        if (u(at) > 1 || u(at + 1) > 1)
            issue(page ? "PGD-002" : "TRP-4B", u(at) > 1 ? at : at + 1,
                    u(at) + "/" + u(at + 1), "0 or 1", "Invalid unit base",
                    "Use 0 for ten inches or 1 for ten centimetres.", ref + (page ? " (X'07')" : " (X'06')"));
        else if (u(at) != u(at + 1))
            issue(page ? "PGD-007" : "TRP-BASE", at + 1, Integer.toString(u(at + 1)), Integer.toString(u(at)),
                    "Different X and Y unit bases", "Use the same measurement base on both axes.", ref + " (X'01')");
    }

    private void pageDescriptor() {
        if (!minimum(15, "PGD", 310)) return;
        bases(0, true);
        bound("PGD-003", 2, word(2), 1, 32767, "PGD XpgUnits", UNIT, 310);
        bound("PGD-004", 4, word(4), 1, 32767, "PGD YpgUnits", UNIT, 310);
        bound("PGD-005", 6, three(6), 1, 32767, "PGD XpgSize", RANGE, 310);
        bound("PGD-006", 9, three(9), 1, 32767, "PGD YpgSize", RANGE, 310);
        reserved(12, 3, "310, PGD offsets 12-14");
        triplets(15);
    }

    private void coordinate(int at, int page) {
        int value = three(at);
        if (value >= 0x800000) value -= 0x1000000;
        bound("POS-001", at, value, -32768, 32767, "Signed origin", RANGE, page);
    }

    private void angle(int at, int page) {
        int rotation = word(at);
        if (rotation == 0xffff && id == IOB) return;
        if (rotation >>> 7 > 359 || ((rotation >>> 1) & 63) > 59 || (rotation & 1) != 0)
            issue("POS-002", at, hex(rotation), "0..359 degrees, 0..59 minutes",
                    "Invalid axis rotation", "Use nine degree bits, six minute bits and a zero low bit.",
                    page + ", axis orientation (X'06')");
    }

    private void position() {
        if (!minimum(24, "OBP", 302)) return;
        if (data.length > 24)
            issue("OBP-002", 24, data.length + " bytes", "24 bytes", "Unexpected trailing position data",
                    "Emit exactly one 23-byte repeating group after the identifier.", "302, OBP syntax");
        bound("OBP-003", 0, u(0), 1, 127, "OBP OAPosID", RANGE, 302);
        if (descriptorPosition != 0 && u(0) != descriptorPosition)
            issue("OBP-004", 0, hex(u(0)), hex(descriptorPosition), "Position identifier differs from descriptor",
                    "Match OAPosID with DesPosID from the OBD.", "303, OBP OAPosID");
        bound("OBP-005", 1, u(1), 23, 23, "OBP RGLength", RANGE, 302);
        coordinate(2, 302);
        coordinate(5, 302);
        angle(8, 302);
        angle(10, 302);
        if ((word(8) + 0x2d00) % 0xb400 != word(10))
            issue("OBP-006", 10, hex(word(10)), hex((word(8) + 0x2d00) % 0xb400), "Inconsistent Y rotation",
                    "Rotate the Y axis 90 degrees beyond the X axis.", "303, OBP YoaOrent (X'01')");
        reserved(12, 1, "303, OBP offset 12");
        coordinate(13, 303);
        coordinate(16, 303);
        bound("OBP-007", 19, word(19), 0, 0, "OBP XocaOrent", RANGE, 303);
        bound("OBP-008", 21, word(21), 0x2d00, 0x2d00, "OBP YocaOrent", RANGE, 303);
        if (u(23) != 0 && u(23) != 1)
            issue(u(23) == 5 ? "W-OBP-009" : "OBP-009", 23, hex(u(23)), "0 or 1",
                    u(23) == 5 ? "Retired reference coordinate system" : "Unknown reference coordinate system",
                    "Use the IPS origin (0) or standard page origin (1). X'05' is retired.", "303, OBP RefCSys (X'06')");
    }

    private void includeObject() {
        if (!minimum(27, "IOB", 201)) return;
        reserved(8, 1, "201, IOB offset 8");
        switch (u(9)) {
            case 0x5f, 0x92, 0x9b, 0xbb, 0xeb, 0xfb -> { }
            default -> issue("IOB-002", 9, hex(u(9)), "5F, 92, 9B, BB, EB or FB (hex)",
                    "Invalid included object type", "Set ObjType to the referenced object type.", "201, IOB ObjType (X'06')");
        }
        coordinate(10, 201);
        coordinate(13, 201);
        angle(16, 201);
        angle(18, 202);
        coordinate(20, 202);
        coordinate(23, 202);
        bound("IOB-003", 26, u(26), 1, 1, "IOB RefCSys", RANGE, 202);
        group(27, data.length);
    }

    private boolean onPage() {
        var path = scope.domains();
        return !path.isEmpty() && path.get(path.size() - 1) == BPG;
    }

    private void includePage() {
        // An IPG in document or group state is an independent page (Figures 24 and 28).
        if (onPage()) {
            if (included)
                issue("IPG-002", -1, "repeated", "at most one IPG", "Page included more than once",
                        "Use a separate containing page.", "81, Figure 27 note 7");
            included = true;
        }
        if (!minimum(17, "IPG", 219)) return;
        reserved(8, 8, "219, IPG offsets 8-15");
        bound("IPG-003", 16, u(16), 128, 128, "IPG IPgFlgs", RANGE, 219);
        group(17, data.length);
    }

    private void mappings() {
        int min = id == MCF ? 7 : id == MDR ? 14 : 12;
        String ref = id == MCF ? "237, MCF" : id == MDR ? "246, MDR" : "292, MPG";
        sectionFont = -1;
        int pos = 0, count = 0;
        do {
            int length = data.length - pos < 2 ? 0 : word(pos);
            if (length < min || length > data.length - pos) {
                issue("MAP-001", pos == data.length ? -1 : pos, Integer.toString(length),
                        "at least " + min + " bytes within this field",
                        "Invalid mapping group length", "Include the two length bytes in RGLength.", ref + " RGLength (X'06')");
                break;
            }
            if (++count > (id == MPG ? 1 : 254)) {
                issue("MAP-002", pos, Integer.toString(count), id == MPG ? "1" : "1..254",
                        "Too many mapping groups", "Split or remove excess mappings.", ref + " syntax");
                break;
            }
            group(pos + 2, pos + length);
            pos += length;
        } while (pos < data.length && errors < 8);
    }

    private void triplets(int start) {
        if (start < data.length) group(start, data.length);
    }

    // Track only offsets, never decoded values. Reuse these tables across repeating groups.
    private final int[] seen = new int[256], names = new int[256];
    private int start;
    private void group(int first, int end) {
        Arrays.fill(seen, -1);
        Arrays.fill(names, -1);
        start = first;
        int offsetTypes = 0;
        for (int p = first; p < end && errors < 8;) {
            int n = u(p);
            if (n < 3 || n == 255 || n > end - p) {
                issue("TRP-001", p, Integer.toString(n), "3..254 within " + (end - p) + " bytes",
                        "Invalid triplet length", "Include the length and ID bytes and stay inside the current group.",
                        "346, Tlength (X'06')");
                return; // resume only at a known group or field boundary
            }
            int type = u(p + 1);
            if (!known(type))
                issue("TRP-002", p + 1, hex(type), "defined triplet ID", "Unknown triplet identifier",
                        "Choose an ID from the MO:DCA triplet table.", "347, Tid (X'10')");
            else if (!permitted(type))
                issue("TRP-003", p + 1, hex(type), "triplet defined for this field", "Inapplicable triplet",
                        "Remove the triplet or move it to its owning field.", reference());
            if (type != 1 && type != 2 && type != 0xff && (type != 0x5a || id != IEL) && seen[type] >= 0
                    && switch (id) {
                        case PGD, OBD, TLE, IEL, MCF, MDR, MPG, IPG -> true;
                        case BOC -> type == 0x10;
                        case BRS -> type == 0x21 || type == 0x10;
                        case IOB -> type == 0x10 || type == 0x4b || type == 0x4c;
                        default -> false;
                    })
                duplicate(p, "triplet " + hex(type));
            seen[type] = p;
            if (validLength(type, n, p)) {
                if (type == 0x5a && id == IEL) {
                    int bit = u(p + 2) == 0xa8 ? 1 : 2;
                    if ((offsetTypes & bit) != 0) duplicate(p, "object offset for this type");
                    offsetTypes |= bit;
                }
                checkTriplet(type, p, n);
            }
            p += n;
        }
        if (errors < 8) required();
    }

    private static boolean known(int t) {
        return switch (t) {
            // X'1D' is a retired MCF text orientation triplet (pp. 558-559).
            case 1, 2, 4, 0x10, 0x18, 0x1d, 0x1f, 0x20, 0x21, 0x22, 0x24, 0x25, 0x26, 0x2d,
                 0x36, 0x43, 0x45, 0x4b, 0x4c, 0x4d, 0x4e, 0x50, 0x56, 0x57, 0x58, 0x59, 0x5a,
                 0x5d, 0x5e, 0x62, 0x65, 0x68, 0x6c, 0x70, 0x71, 0x72, 0x74, 0x75, 0x78, 0x80,
                 0x81, 0x82, 0x83, 0x84, 0x85, 0x86, 0x87, 0x88, 0x8b, 0x8c, 0x8e, 0x8f, 0x91,
                 0x95, 0x96, 0x97, 0x9a, 0x9c, 0x9d, 0x9e, 0xff -> true;
            default -> false;
        };
    }

    private boolean permitted(int t) {
        if (t == 0x21) return id == BRS || id == BDT;
        return switch (id) {
            case PGD, OBD -> t == 0x4e || t == 0x70 || t == 0x71
                    || id == OBD && (t == 0x43 || t == 0x4b || t == 0x4c);
            case TLE -> t == 1 || t == 2 || t == 0x36 || t == 0x80;
            case IEL -> t == 1 || t == 2 || t == 0x2d || t >= 0x56 && t <= 0x5a
                    || t == 0x5e || t == 0x81 || t == 0x83;
            case IPG, MPG -> t == 1 || t == 2 || t == 0x5a;
            default -> true;
        };
    }

    private String reference() {
        return switch (id) {
            case BOC -> "147, BOC Semantics";
            case BRS -> "164, BRS Semantics";
            case PGD -> "311, PGD Semantics";
            case OBD -> "300, OBD Semantics";
            case TLE -> "342, TLE Semantics (pp. 342-343)";
            case IEL -> "197, IEL Semantics (pp. 197-198)";
            case MCF -> "238, MCF repeating group (pp. 238-240)";
            case MDR -> "247, MDR repeating group (pp. 247-253)";
            case MPG -> "292, MPG Semantics (pp. 292-293)";
            case IPG -> "220, IPG Semantics";
            case IOB -> "212, IOB Semantics";
            default -> "346, triplet syntax";
        };
    }

    private boolean validLength(int type, int n, int p) {
        int length = switch (type) {
            case 1, 0x56 -> 6;
            case 0x24, 0x26 -> 4;
            case 0x25, 0x43, 0x81, 0x83 -> 3;
            case 0x4b -> 8;
            case 0x4c -> 9;
            case 0x80 -> 10;
            case 0x8b -> 16;
            default -> 0;
        };
        String expected = switch (type) {
            case 2 -> n < 5 ? "5..254" : null;
            case 0x10 -> n < 24 || n > 96 ? "24..96" : null;
            case 0x21 -> id == BDT ? (n < 8 ? "8..254" : null) : (n == 10 ? null : "10");
            case 0x36 -> n < 4 ? "4..254" : null;
            case 0x2d, 0x57, 0x58, 0x59 -> n != 6 && n != 10 ? "6 or 10" : null;
            case 0x5a, 0x5e -> n != 8 && n != 12 ? "8 or 12" : null;
            default -> length != 0 && n != length ? Integer.toString(length) : null;
        };
        if (expected == null) return true;
        int page = switch (type) {
            case 1 -> 348;
            case 2 -> 351;
            case 0x10 -> 363;
            case 0x21 -> id == BDT ? 560 : 374;
            case 0x24, 0x25, 0x26 -> 378 + type - 0x24;
            case 0x2d -> 381;
            case 0x36 -> 382;
            case 0x43 -> 383;
            case 0x4b -> 388;
            case 0x4c -> 389;
            case 0x56, 0x57, 0x58, 0x59, 0x5a -> 398 + type - 0x56;
            case 0x5e -> 405;
            case 0x80 -> 425;
            case 0x81 -> 426;
            case 0x83 -> 428;
            case 0x8b -> 447;
            default -> 346;
        };
        issue("TRP-004", p, Integer.toString(n), expected, "Wrong size for triplet " + hex(type),
                "Check the parameter sizes and Tlength.", page + ", triplet " + hex(type) + " syntax");
        return false;
    }

    private void checkTriplet(int type, int p, int n) {
        int a = p + 2;
        switch (type) {
            case 2 -> name(p);
            case 0x10 -> {
                reserved(a, 1, "363, object classification");
                reserved(p + 4, 2, "363, object classification");
                if (id == BOC && scope.domains().size() > 1) {
                    var path = scope.domains();
                    int parent = path.get(path.size() - 2);
                    if ((parent == BDT || parent == BNG) && u(p + 3) != 0x50)
                        issue("BOC-001", p + 3, hex(u(p + 3)), "X'50' (metadata)",
                                "Container would be ignored in document or group state",
                                "Use ObjClass X'50' for metadata. Move presentation objects into a page.",
                                parent == BDT ? "78, Figure 24 note 5" : "82, Figure 28 note 5");
                }
            }
            case 0x21 -> {
                // X'21' has two unrelated layouts. Preserve the retired BDT form.
                if (id == BDT) {
                    if ((u(a) != 2 && u(a) != 3 && u(a) != 5 && u(a) != 6)
                            || u(a+1) != 0 || word(a+2) != 0x8000
                            || (word(a+4) != 0 && word(a+4) != 0x4000 && word(a+4) != 0x8000))
                        issue("BDT-001", a, "invalid function set", "defined legacy OCA values",
                                "Invalid object function set", "Check ObjType, ArchVrsn, DCAFnSet and OCAFnSet.",
                                "560, Object Function Set Specification");
                    else issue("W-BDT-001", p, "retired function set", "current BDT triplets",
                            "Legacy object function set", "Review the target printer profile before migration.",
                            "559, Object Function Set Specification");
                    return;
                }
                if (id != BRS) return;
                resourceBegin = switch (u(a)) {
                    case 3 -> 0xd3a8bb;
                    case 5 -> 0xd3a8eb;
                    case 6 -> 0xd3a8fb;
                    case 0x40 -> 0xd3a889;
                    case 0x41 -> 0xd3a887;
                    case 0x42 -> 0xd3a88a;
                    case 0x92 -> BOC;
                    case 0x9b -> 0xd3a89b;
                    case 0xa8 -> BDT;
                    case 0xfb -> 0xd3a85f;
                    case 0xfc -> 0xd3a8df;
                    case 0xfe -> 0xd3a8cd;
                    default -> 0;
                };
                if (resourceBegin == 0)
                    issue("BRS-001", a, hex(u(a)), "MO:DCA resource type",
                            "Reserved object type", "Set ObjType to the type of the enclosed resource.",
                            "374, Resource Object Type (X'06')");
                reserved(p + 3, 7, "375, Resource Object Type ConData");
            }
            case 0x24 -> {
                if (id == MCF) bound("MCF-001", a, u(a), 5, 5, "MCF ResType", "Specify a coded font.", 239);
                bound("LID-001", a + 1, u(a + 1), 0, 254, "Resource local identifier", RANGE, 378);
            }
            case 0x26 -> rotation(a, 380);
            case 0x36 -> reserved(a, 2, "382, attribute value");
            case 0x43 -> {
                bound("OBD-001", a, u(a), 1, 127, "Descriptor position ID", RANGE, 383);
                if (id == OBD) descriptorPosition = u(a);
            }
            case 0x4b -> {
                bases(a, false);
                bound("TRP-XU", p + 4, word(p + 4), 1, 32767, "XoaUnits", UNIT, 388);
                bound("TRP-YU", p + 6, word(p + 6), 1, 32767, "YoaUnits", UNIT, 388);
            }
            case 0x4c -> {
                bound("TRP-SIZE", a, u(a), 2, 2, "SizeType", RANGE, 389);
                bound("TRP-XS", p + 3, three(p + 3), 1, 32767, "XoaSize", RANGE, 389);
                bound("TRP-YS", p + 6, three(p + 6), 1, 32767, "YoaSize", RANGE, 389);
            }
            case 0x56 -> bound("TRP-PAGE", a, (u(a) << 24) | three(a + 1), 1, Integer.MAX_VALUE,
                    "PageNum", RANGE, 398);
            case 0x5a, 0x5e -> {
                if (u(a) != 0xaf && !(type == 0x5a && id != MPG && id != IPG && u(a) == 0xa8))
                    issue("TRP-COUNT", a, hex(u(a)), type == 0x5e || id == MPG || id == IPG ? "X'AF'" : "X'A8' or X'AF'",
                            "Unexpected object type", "Identify the counted object type.", reference());
                reserved(a + 1, 1, type == 0x5a ? "402, Object Offset" : "405, Object Count");
            }
            case 0x80 -> {
                for (int at = a; at <= p + 6; at += 4)
                    if (data[at] < 0)
                        issue("TLE-001", at, "high bit set", "0..2147483647", "Invalid attribute qualifier",
                                "Use a nonnegative sequence number and level.", "425, SeqNum and LevNum (X'06')");
            }
            case 0x81 -> bound("IEL-001", a, u(a), 1, 8, "PGPRG", RANGE, 426);
            case 0x8b -> {
                bound("MDR-TECH", p + 3, u(p + 3), 32, 32, "FontTech", RANGE, 447);
                bound("MDR-VFS", p + 4, word(p + 4), 1, 32767, "VFS", RANGE, 447);
                bound("MDR-HFS", p + 6, word(p + 6), 0, 32767, "HFS", RANGE, 447);
                rotation(p + 8, 447);
                reserved(p + 14, 2, "447, Data-Object Font Descriptor");
            }
            default -> { }
        }
    }

    private void rotation(int at, int page) {
        int value = word(at);
        if (value % 0x2d00 != 0 || value > 0x8700)
            issue("TRP-ROT", at, hex(value), "0, 90, 180 or 270 degrees", "Invalid character rotation",
                    "Encode a quarter-turn rotation.", page + ", CharRot (X'06')");
    }

    private void name(int p) {
        int kind = u(p + 2), format = u(p + 3);
        if (format != 0 && format != 0x10 && format != 0x20)
            issue("FQN-001", p + 3, hex(format), "X'00', X'10' or X'20'", "Invalid name format",
                    "Choose a character name, OID or URL where supported.", "352, FQNFmt (X'06')");
        boolean allowed = switch (id) {
            case TLE -> kind == 0x0b || kind == 0x0c || (kind == 0x0d || kind == 0x87) && scope.index() > 0;
            case IEL -> kind == 0xca || kind == 0x0d || kind == 0x87 || kind == 0x8d;
            case MCF -> kind == 7 || kind == 8 || kind == 0x84 || kind == 0x85 || kind == 0x86 || kind == 0x8e;
            case MDR -> kind == 0x84 || kind == 0xce || kind == 0xde || kind == 0xee || kind == 0xbe || kind == 0x85;
            case MPG -> kind == 0x83 || kind == 0x87;
            case IPG -> kind == 0x83 || kind == 1;
            default -> true;
        };
        if (!allowed)
            issue("FQN-002", p + 2, hex(kind), "name type permitted here", "Unexpected name type",
                    "Check FQNType and the index or mapping scope.", reference());
        if (id == TLE || id == IEL || id == MCF || id == MDR || id == MPG || id == IPG) {
            if (names[kind] >= 0) duplicate(p, "name type " + hex(kind));
            if ((id == TLE || id == IEL) && (kind == 0x0d && names[0x87] >= 0 || kind == 0x87 && names[0x0d] >= 0))
                duplicate(p, "page or page group target");
        }
        names[kind] = p;
    }

    private void duplicate(int p, String what) {
        issue("TRP-005", p, "repeated", "at most once", "Duplicate " + what,
                "Remove the duplicate from this field or group.", reference());
    }

    private void require(boolean present, String what) {
        if (!present) issue("TRP-006", start < data.length ? start : -1, "missing", what, "Missing " + what,
                "Add the required triplet to this field or repeating group.", reference());
    }

    private void required() {
        switch (id) {
            case BOC -> require(seen[0x10] >= 0, "X'10' object classification");
            case BRS -> {
                int type = seen[0x21];
                require(type >= 0, "X'21' resource object type");
                if (type >= 0 && u(type) == 10 && u(type + 2) == 0x92)
                    require(seen[0x10] >= 0, "X'10' object classification for a container resource");
            }
            case TLE -> {
                require(names[0x0b] >= 0, "FQN X'0B' attribute name");
                require(seen[0x36] >= 0, "X'36' attribute value");
            }
            case IEL -> {
                require(names[0xca] >= 0, "FQN X'CA' index element GID");
                require(seen[0x2d] >= 0, "X'2D' object byte offset");
            }
            case PGD, OBD -> {
                if (id == OBD) {
                    require(seen[0x43] >= 0, "X'43' descriptor position");
                    require(seen[0x4b] >= 0, "X'4B' measurement units");
                    require(seen[0x4c] >= 0, "X'4C' object area size");
                }
                if (seen[0x70] >= 0 && seen[0x71] >= 0)
                    issue("TRP-007", Math.max(seen[0x70], seen[0x71]), "both mixing modes", "one mixing mode",
                            "Conflicting reset and mixing triplets", "Keep only one of X'70' and X'71'.",
                            id == PGD ? "312, PGD (X'01')" : "301, OBD (X'01')");
            }
            case MCF -> {
                boolean pair = names[0x85] >= 0 && names[0x86] >= 0;
                if ((names[0x84] >= 0 ? 1 : 0) + (names[0x8e] >= 0 ? 1 : 0) + (pair ? 1 : 0) != 1
                        || (names[0x85] >= 0) != (names[0x86] >= 0))
                    issue("MCF-002", start, "missing or mixed font names", "one complete font reference",
                            "Invalid coded font mapping", "Use FQN 84, 8E or the 85 and 86 pair.", reference());
                int lid = seen[0x24];
                if (lid >= 0 && u(lid) == 4 && u(lid + 2) == 5) {
                    int section = seen[0x25];
                    if (pair && section >= 0 && u(section) == 3 && u(section + 2) != 0)
                        registerSection(lid + 3, section + 2);
                    else {
                        sectionFont = -1;
                        registerFont(lid + 3);
                    }
                } else sectionFont = -1;
            }
            case MDR -> {
                int count = 0;
                for (int kind : new int[]{0x84, 0xce, 0xde, 0xee}) if (names[kind] >= 0) count++;
                if (count != 1)
                    issue("MDR-001", start, Integer.toString(count), "one external reference",
                            "Missing or ambiguous resource", "Use exactly one FQN of type 84, CE, DE or EE.", reference());
                int cls = seen[0x10];
                if (names[0xce] >= 0 || names[0xde] >= 0 || names[0xee] >= 0)
                    require(cls >= 0, "X'10' object classification");
                if (names[0xde] >= 0 && (seen[0x8b] >= 0 || cls >= 0 && u(cls) >= 24 && u(cls + 3) == 0x41)
                        && (scope.domains().contains(0xd3a8c9) || scope.domains().contains(0xd3a89b))) {
                    int internal = names[0xbe];
                    if (internal >= 0 && u(internal) == 5 && u(internal + 3) == 0) registerFont(internal + 4);
                    else issue("W-MDR-002", internal, internal < 0 ? "missing" : "unexpected format",
                            "one-byte font reference", "No usable local ID for a mapped font",
                            "Check FQN BE for fonts used in AFP text.", "250, MDR architecture notes");
                }
            }
            case IOB -> {
                if (u(9) == 0x92) require(seen[0x10] >= 0, "X'10' object classification");
                if (three(20) != 0xffffff || three(23) != 0xffffff || seen[0x4c] >= 0)
                    require(seen[0x4b] >= 0, "X'4B' measurement units for object overrides");
            }
            case MPG, IPG -> pageReference();
            default -> { }
        }
    }

    private byte[] nameBytes(int kind) {
        int p = names[kind];
        return p < 0 ? null : Arrays.copyOfRange(data, p + 4, p + u(p));
    }

    private void pageReference() {
        require(names[0x83] >= 0, "FQN X'83' document name");
        int p = seen[0x5a];
        byte[] offset = p < 0 || u(p) < 8 ? null : Arrays.copyOfRange(data, p + 4, p + u(p));
        if (id == MPG) {
            require(names[0x87] >= 0, "FQN X'87' page name");
            mapped = new PageKey(nameBytes(0x83), nameBytes(0x87), offset);
        } else if (!onPage()) {
            return;
        } else if (mapped == null) {
            issue("IPG-004", -1, "missing", "MPG in this page's AEG", "No included page mapping",
                    "Map the referenced page before including it.", "81, Figure 27 note 7");
        } else {
            byte[] page = names[1] >= 0 ? nameBytes(1) : Arrays.copyOfRange(data, 0, 8);
            // Encodings can differ. Keep raw mismatches advisory and never expose either name.
            if (!Arrays.equals(mapped.document, nameBytes(0x83))
                    || (offset != null && mapped.offset != null
                        ? !Arrays.equals(mapped.offset, offset)
                        : offset == null && mapped.offset == null && !Arrays.equals(mapped.page, page)))
                issue("W-IPG-005", -1, "different encodings or targets", "same page as MPG",
                        "Could not match included page to mapping",
                        "Check both target identifiers, offsets and code pages.", "293, MPG application note");
        }
    }

    // Contiguous double-byte font sections may share the same local ID (p. 241).
    private void registerSection(int lid, int at) {
        if (sectionFont != u(lid)) {
            registerFont(lid);
            sectionFont = u(lid);
            Arrays.fill(sections, false);
        }
        int section = u(at);
        if (sections[section])
            issue("MCF-003", at, hex(section), "unique section", "Repeated coded font section",
                    "Use a different section in each group for this font.", "241, Double-byte Font References");
        sections[section] = true;
    }

    private void registerFont(int at) {
        int lid = u(at);
        if (lid == 0xfe || lid == 0xff) return;
        boolean[] fonts;
        if (scope.domains().contains(0xd3a8c9)) fonts = pageFonts;
        else if (scope.domains().contains(0xd3a89b)) fonts = objectFonts;
        else return;
        if (fonts[lid])
            issue("FONT-001", at, hex(lid), "unique local ID", "Duplicate font mapping",
                    "Assign separate local IDs in this environment.", scope.domains().contains(0xd3a8df)
                            ? "86, Figure 29 note 4" : "80, Figure 27 note 4");
        fonts[lid] = true;
    }

    // SCFL may cross PTX boundaries. Never interpret transparent bytes as controls.
    private int prefix, length, remaining;
    private boolean chained, select, stopped;
    private void resetText() {
        prefix = length = remaining = 0;
        chained = select = stopped = false;
    }

    private void textControls() {
        boolean overlay = scope.domains().contains(0xd3a8df);
        if (stopped || legacyFonts || scope.page() == 0 && !overlay) return;
        for (int i = 0; i < data.length; i++) {
            int value = u(i);
            if (remaining > 0) {
                if (select && value > 0 && value < 0xfe && !(textEnvironment ? objectFonts : pageFonts)[value])
                    issue("W-FONT-002", i, hex(value), "mapped local font ID", "No matching font for SCFL",
                            "Check the environment's MCF or MDR and any device defaults.",
                            overlay ? "86, Figure 29 notes 4-5" : "80, Figure 27 notes 4-5");
                remaining--;
            } else if (length != 0) {
                remaining = length - 2;
                select = (value & 0xfe) == 0xf0 && remaining == 1;
                chained = (value & 1) != 0;
                prefix = length = 0;
            } else if (!chained && prefix < 2) {
                if (value != (prefix == 0 ? 0x2b : 0xd3)) {
                    stopped = true;
                    return;
                }
                prefix++;
            } else if (value < 2) {
                stopped = true;
                return;
            } else length = value;
        }
    }
}
