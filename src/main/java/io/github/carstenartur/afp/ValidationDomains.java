// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static io.github.carstenartur.afp.ValidationStream.name;
import io.github.carstenartur.afp.internal.ModcaParser;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** State for one print file. Only the current chain of begin fields is retained. */
final class ValidationDomains {
    private static final String SPEC = "AFPC-0004-10, p. ";
    private static final String FILE = SPEC + "76, Fig. 23";
    private static final String INDEX = SPEC + "78, Fig. 25";
    private static final String PAGE = "AFPC-0004-10, pp. 79-80, Fig. 27";
    private static final String GROUP = SPEC + "82, Fig. 28";
    private static final String REG = SPEC + "78, Fig. 26";
    private static final String OVERLAY = SPEC + "85, Fig. 29";
    private static final int BPF = 0xd3a8a5, BDT = 0xd3a8a8, BDI = 0xd3a8a7, BNG = 0xd3a8ad;
    private static final int BPG = 0xd3a8af, BAG = 0xd3a8c9, BOG = 0xd3a8c7, BSG = 0xd3a8d9;
    private static final int BMO = 0xd3a8df, BPT = 0xd3a89b, BRG = 0xd3a8c6, BOC = 0xd3a892;
    private static final int TLE = 0xd3a090, IEL = 0xd3b2a7, PGD = 0xd3a6af, PTD = 0xd3b19b;
    private static final int BIM = 0xd3a8fb, BGR = 0xd3a8bb, BBC = 0xd3a8eb, BPS = 0xd3a85f;
    private static final int BFM = 0xd3a8cd, BDG = 0xd3a8c4, BFG = 0xd3a8c5;
    private static final int BMM = 0xd3a8cc, BRS = 0xd3a8ce, IPG = 0xd3afaf, LLE = 0xd3b490;
    private static final int OBD = 0xd3a66b, OBP = 0xd3ac6b, IDD = 0xd3a6fb;
    private static final int NOP = 0xd3eeee, MCF = 0xd3ab8a, MDR = 0xd3abc3, MPO = 0xd3abd8;

    private static final class Frame {
        final int id;
        final AfpScanner.Scope scope;
        final byte[] name;
        int order;
        boolean environment, pgd, ptd, element, content, metadata, obd, obp, idd, modernFont;
        boolean keepGroup, pgp, mdd;
        Frame(int id, AfpScanner.Scope scope, byte[] data) {
            this.id = id;
            this.scope = scope;
            name = data.length < 8 ? null : Arrays.copyOf(data, 8);
        }
    }

    private final ArrayList<Frame> stack = new ArrayList<>();
    private final Frame root = new Frame(0, new AfpScanner.Scope(0, List.of(), 0, 0, List.of()), new byte[0]);
    private int documents, pages, groups, indexes;
    private boolean resources, pendingIndex, closed, records, fileDocument;
    private Frame current() { return stack.isEmpty() ? root : stack.getLast(); }
    AfpScanner.Scope scope() { return current().scope; }

    static String reference(AfpScanner.Scope scope) {
        for (int i = scope.domains().size()-1; i >= 0; i--) {
            String ref = switch (scope.domains().get(i)) {
                case BDT -> SPEC + "77, Fig. 24";
                case BDI -> INDEX;
                case BPG -> PAGE;
                case BNG -> GROUP;
                case BSG -> REG;
                case BMO -> OVERLAY;
                case BRG -> SPEC + "88, Fig. 31";
                case BRS -> SPEC + "89, Fig. 32";
                case BPT -> "AFPC-0004-10, pp. 111-112, Figs. 50-51";
                case 0xd3a8fb -> SPEC + "107, Fig. 45";
                case 0xd3a8bb -> SPEC + "101, Fig. 40";
                case 0xd3a8eb -> SPEC + "98, Fig. 38";
                case BOC -> SPEC + "116, Fig. 54";
                case 0xd3a8cc -> SPEC + "95, Fig. 36";
                case 0xd3a8cd -> SPEC + "91, Fig. 33";
                case 0xd3a8c4 -> SPEC + "92, Fig. 34";
                case 0xd3a85f -> SPEC + "87, Fig. 30";
                case 0xd3a887, 0xd3a889, 0xd3a88a -> "AFPC-0007-06, pp. 111-116, Figs. 51-53";
                default -> null;
            };
            if (ref != null) return ref;
        }
        return FILE;
    }

    private void push(int id, byte[] data) {
        var before = scope();
        var path = new ArrayList<>(before.domains());
        path.add(id);
        var group = before.groups();
        if (id == BNG) {
            group = new ArrayList<>(group);
            group.add(++groups);
        }
        var active = new AfpScanner.Scope(id == BDT ? ++documents : before.document(), group,
                id == BPG ? ++pages : before.page(), id == BDI ? ++indexes : before.index(), path);
        stack.add(new Frame(id, active, data));
    }

    void enter(int id, byte[] data, FieldChecks.Reporter out) {
        boolean known = AfpParser.token(id) != ModcaParser.OTHER;
        if (closed || id == BPF && records)
            out.report("AFP-FILE-001", -1, name(id), "one optional BPF/EPF pair around the file",
                    "Misplaced print-file wrapper or trailing data", "Separate concatenated print files.", FILE);
        records = true;
        if (id == NOP) {
            if (stack.isEmpty()) out.report("AFP-NOP-001", -1, "outside a domain", "an open begin/end pair",
                    "NOP outside a domain", "Move this NOP inside the intended domain.", SPEC + "299, NOP");
            return;
        }
        if (!known) return;
        if (id >>> 8 == 0xd3a9) {
            close(id, data, out);
            return;
        }
        Frame parent = current();
        if (parent == root || parent.id == BPF) {
            if (id == BRG) {
                if (resources || pendingIndex || documents != 0)
                    out.report("AFP-FILE-002", -1, "late or repeated BRG", "one optional BRG before indexes and documents",
                            "Print-file resources out of order", "Combine resources ahead of the first index or document.", FILE);
                resources = true;
            }
            if (id == BDI) {
                if (pendingIndex) missingDocument(out);
                pendingIndex = true;
            }
            if (id == BDT) {
                pendingIndex = false;
                fileDocument = true;
            }
        }
        if (id == BDI && parent != root && parent.id != BPF)
            misplaced(out, id, "before the indexed document", FILE);
        if (id == IEL && parent.id != BDI) misplaced(out, id, "inside BDI/EDI", INDEX);
        if (id == TLE && parent.id != BDI && parent.id != BNG && parent.id != BPG && parent.id != BMO)
            misplaced(out, id, "in an index, group, page or overlay", SPEC + "342, TLE");
        if (id == BSG && parent.id != BDT && parent.id != BNG)
            misplaced(out, id, "in a document or page group", REG);
        if (id == BPG && parent.id != BDT && parent.id != BNG)
            misplaced(out, id, "in a document or page group", PAGE);
        if (id == BDT && parent != root && parent.id != BPF && parent.id != BRG && parent.id != 0xd3a8ce)
            misplaced(out, id, "at file level or in a resource", FILE);
        if (id == 0xd3a8c4 && parent.id == BDT)
            misplaced(out, id, "inside a form map", SPEC + "77, Fig. 24");
        if (id == 0xd3a67b || id == 0xd3a77b || id == 0xd3ac7b || id == 0xd3ee7b) {
            if (parent.id != 0xd3a87b) misplaced(out, id, "inside BII/EII", SPEC + "596, Fig. 104");
        }
        switch (parent.id) {
            case BRG -> {
                if (id != BRS)
                    out.report("AFP-BRS-003", -1, name(id), "BRS ... ERS",
                            "Unwrapped AFP resource", "Enclose each external resource in its own BRS and ERS.",
                            SPEC + "89, Fig. 32, AFP environments");
            }
            case BDG, BMM, BFG -> {
                if (id == 0xd3b1af || id == 0xd3acaf) parent.pgp = true;
                if (id == 0xd3a688) parent.mdd = true;
            }
            case BDI -> {
                if (id == IEL) parent.element = true;
            }
            case BDT, BNG -> {
                switch (id) {
                    case BOC, 0xd3abcc, IPG, LLE, BMM, BSG, BPG, BNG, TLE, IEL, BDI, 0xd3a8c4 -> { }
                    default -> misplaced(out, id, "document or group content", reference(scope()));
                }
                if (id == TLE && parent.id == BNG) {
                    if (parent.content || parent.metadata) misplaced(out, id, "before page-group content", GROUP);
                } else if (id == BOC) {
                    if (parent.content) misplaced(out, id, "before document or group content", reference(scope()));
                    parent.metadata = true;
                } else {
                    parent.content = true;
                }
            }
            case BPG, BMO -> {
                switch (id) {
                    case BAG, 0xd3afc3, 0xd3af5f, LLE, TLE, BBC, BGR, BIM, BOC, BPT, 0xd3a87b -> { }
                    case IPG, 0xd3afd8 -> {
                        if (parent.id == BMO) misplaced(out, id, "page content outside an overlay", OVERLAY);
                    }
                    default -> misplaced(out, id, "a page object or inclusion", reference(scope()));
                }
                if (id == BAG) {
                    if (parent.environment || parent.content) misplaced(out, id, "once at the start", reference(scope()));
                    parent.environment = true;
                } else {
                    if (!parent.environment && !parent.content)
                        misplaced(out, id, "BAG before page or overlay content", reference(scope()));
                    parent.content = true;
                }
            }
            case BAG -> environment(parent, id, scope().domains().contains(BMO), out);
            case BSG -> {
                int rank = switch (id) { case MDR -> 1; case MPO -> 2; case 0xd3adc3 -> 3; default -> 0; };
                if (rank == 0 || rank < parent.order) misplaced(out, id, "MDR, MPO, PPO in that order", REG);
                parent.order = Math.max(parent.order, rank);
            }
            case BPS -> {
                if (id != BGR && id != BIM && id != BBC && id != 0xd3a87b)
                    misplaced(out, id, "an image, graphics or barcode object", reference(scope()));
            }
            case BPT, BIM, BGR, BBC -> { if (id == BOG) parent.environment = true; }
            case BOG -> {
                if (stack.size() > 1 && stack.get(stack.size()-2).id == BIM) {
                    int rank = switch (id) {
                        case 0xd3a7a8 -> 1;
                        case OBD -> 2;
                        case OBP -> 3;
                        case 0xd3abfb -> 4;
                        case MDR -> 5;
                        case IDD -> 6;
                        default -> 0;
                    };
                    if (rank == 0 || rank < parent.order || rank == parent.order && id != MDR)
                        misplaced(out, id, "PEC, OBD, OBP, MIO, MDR, IDD", reference(scope()));
                    parent.order = Math.max(parent.order, rank);
                    if (id == OBD) parent.obd = true;
                    if (id == OBP) parent.obp = true;
                    if (id == IDD) parent.idd = true;
                }
            }
            default -> { }
        }
        if (id >>> 8 == 0xd3a8) {
            push(id, data);
            checkBegin(id, data, out);
            if (id == BNG) {
                for (int p = 8; p + 1 < data.length;) {
                    int length = data[p] & 255;
                    if (length < 3 || p + length > data.length) break;
                    if ((data[p+1] & 255) == 0x9d) current().keepGroup = true;
                    p += length;
                }
            }
        }
    }

    private static void misplaced(FieldChecks.Reporter out, int id, String expected, String ref) {
        out.report("AFP-ORDER-001", -1, name(id), expected, "Field out of sequence",
                "Check the enclosing domain and move this field to its allowed position.", ref);
    }

    private static void environment(Frame frame, int id, boolean overlay, FieldChecks.Reporter out) {
        String ref = overlay ? OVERLAY : PAGE;
        int rank = switch (id) {
            case 0xd3a7a8 -> 1; // PEC
            case MCF, 0xd3b18a -> 2;
            case MDR -> 3;
            case 0xd3abaf -> overlay ? 0 : 4;
            case MPO -> overlay ? 0 : 5;
            case 0xd3b15f -> 6;
            case PGD -> 7;
            case 0xd3a66b -> 8;
            case 0xd3ac6b -> 9;
            case PTD, 0xd3a69b -> 10;
            default -> 0;
        };
        if (id == MCF) frame.modernFont = true;
        if (id == 0xd3b18a && frame.modernFont)
            misplaced(out, id, "MCF format 1 before format 2", SPEC + (overlay ? "86" : "81") + ", migration");
        if (id == PGD && frame.pgd)
            out.report("AFP-AEG-002", -1, "another PGD", "exactly one PGD",
                    "Duplicate page descriptor", "Remove the extra PGD from this environment.", ref);
        else if (rank == 0 || rank < frame.order || rank == frame.order && (rank == 1 || rank == 4 || rank >= 7))
            misplaced(out, id, overlay ? "PEC, MCF, MDR, MPS, PGD, OBD, OBP, PTD"
                    : "PEC, MCF, MDR, MPG, MPO, MPS, PGD, OBD, OBP, PTD", ref);
        frame.order = Math.max(rank, frame.order);
        if (id == PGD) frame.pgd = true;
        if (rank == 10) frame.ptd = true;
    }

    private static void checkBegin(int id, byte[] data, FieldChecks.Reporter out) {
        int page = switch (id) {
            case BMM -> 136; case BMO -> 138; case BOC -> 144; case BPS -> 155; case BRS -> 161;
            case BDT -> 128; case BNG -> 140; case BPG -> 152; case BAG -> 120;
            case BPF -> 150; case BDI -> 126; case BOG -> 149; case BPT -> 157;
            default -> 0;
        };
        if (page == 0) return;
        boolean reserved = id == BDT || id == BRS;
        int min = reserved ? 10 : 8;
        if (data.length < min && (reserved || id == BNG || id == BMM || id == BMO
                || id == BOC || id == BPS || data.length > 0))
            out.report("AFP-NAME-001", data.length, data.length + " bytes", min + " initial bytes",
                    "Incomplete begin field", reserved ? "Supply an eight-byte name and two reserved zero bytes."
                    : "Supply a complete eight-byte name.", SPEC + page + ", " + name(id));
        if (reserved && data.length >= 10 && (data[8] != 0 || data[9] != 0))
            out.report("AFP-W-NAME-001", 8, "nonzero", "X'0000'", "Reserved bytes in " + name(id),
                    "Clear both reserved bytes after the name.", SPEC + page + ", " + name(id));
    }

    private static void missingDocument(FieldChecks.Reporter out) {
        out.report("AFP-FILE-003", -1, "no following document", "BDT",
                "Document missing from print file", "Supply the document after its optional index.", FILE);
    }

    private void unclosed(FieldChecks.Reporter out, String actual) {
        String end = name(current().id + 256);
        out.report("AFP-PAIR-001", -1, actual, end, "Unclosed " + name(current().id),
                "Insert " + end + " before " + actual + ".", reference(scope()));
    }

    private void close(int end, byte[] data, FieldChecks.Reporter out) {
        int begin = end - 256;
        if (!scope().domains().contains(begin)) {
            out.report("AFP-PAIR-002", -1, name(end), name(begin), "End field without matching begin field",
                    "Open the corresponding domain or remove the stray end field.", reference(scope()));
            return;
        }
        while (current().id != begin) {
            unclosed(out, name(end));
            stack.removeLast();
        }
        Frame frame = current();
        int page = switch (begin) {
            case BAG -> 173; case BPG -> 188; case BNG -> 183; case BDT -> 177; case BDI -> 176;
            case BPF -> 187; case BPT -> 190; case BOG -> 186;
            default -> 0;
        };
        if (frame.keepGroup && (data.length < 8 || data[0] == -1 && data[1] == -1))
            out.report("AFP-NAME-004", -1, "omitted or wildcard", "explicit BNG name",
                    "Keep Group Together requires a named ENG", "Repeat the group name on ENG.", SPEC + "183, ENG");
        if (page != 0 && data.length != 0) {
            if (data.length < 8)
                out.report("AFP-NAME-002", data.length, data.length + " bytes", "eight-byte name",
                        "Incomplete end-field name", "Supply all eight bytes or omit the optional name.", SPEC + page);
            else if (!(data[0] == -1 && data[1] == -1) && !Arrays.equals(frame.name, Arrays.copyOf(data, 8)))
                out.report("AFP-NAME-003", 0, "different name", "matching " + name(begin) + " name",
                        "Begin/end name mismatch", "Use the same eight bytes on both fields.",
                        SPEC + page + ", " + name(end) + " semantics");
        }
        switch (begin) {
            case BDG, BFG -> {
                if (stack.size() > 1) {
                    Frame owner = stack.get(stack.size()-2);
                    if (begin == BDG && owner.id == BFM || begin == BFG && owner.id == BMM) {
                        owner.pgp = frame.pgp;
                        owner.mdd = frame.mdd;
                    }
                }
            }
            case BMM -> {
                Frame parent = stack.size() > 1 ? stack.get(stack.size()-2) : root;
                boolean pgp = frame.pgp || parent.id == BFM && parent.pgp;
                boolean mdd = frame.mdd || parent.id == BFM && parent.mdd;
                if (!pgp || !mdd)
                    out.report("AFP-MEDIUM-001", -1, "EMM", pgp ? "MDD" : mdd ? "PGP" : "PGP and MDD",
                            "Missing medium controls",
                            parent.id == BFM ? "Supply the missing fields in the map or its document environment."
                                    : "Supply PGP and MDD in the inline map before MCC.",
                            "AFPC-0004-10, pp. 94-96, Fig. 36, note 4");
            }
            case BOG -> {
                if (stack.size() > 1 && stack.get(stack.size()-2).id == BIM
                        && !(frame.obd && frame.obp && frame.idd)) {
                    String missing = (frame.obd ? "" : "OBD ") + (frame.obp ? "" : "OBP ") + (frame.idd ? "" : "IDD");
                    out.report("AFP-OEG-001", -1, "EOG", missing.trim(), "Incomplete image environment",
                            "Supply all three descriptors in OBD, OBP, IDD order.", reference(scope()));
                }
            }
            case BIM, BGR, BBC -> {
                if (!frame.environment)
                    out.report("AFP-OEG-002", -1, name(end), "BOG ... EOG", "Object environment missing",
                            "Supply an object environment before object data.", reference(scope()));
            }
            case BPG, BMO -> {
                if (!frame.environment)
                    out.report("AFP-AEG-001", -1, name(end), "BAG ... EAG",
                            "Missing active environment", "Start the page or overlay with its environment.", reference(scope()));
            }
            case BAG -> {
                if (!frame.pgd) out.report("AFP-AEG-003", -1, "EAG", "PGD before EAG",
                        "Missing page descriptor", "Supply PGD after resource mappings.", reference(scope()));
                if (stack.size() > 1) stack.get(stack.size()-2).ptd = frame.ptd;
            }
            case BDI -> {
                if (!frame.element) out.report("AFP-IDX-001", -1, "EDI", "at least one IEL",
                        "Empty document index", "Add an index element or omit the index.", INDEX);
            }
            case BPT -> {
                if (!frame.environment && stack.size() > 1) {
                    Frame owner = stack.get(stack.size()-2);
                    if (owner.id == BRS || owner.id == BRG)
                        out.report("AFP-TEXT-002", -1, "resource without OEG", "BOG ... EOG",
                                "Text resource needs its own environment", "Add an object environment before PTX.",
                                SPEC + "374, Resource Object Type");
                    if ((owner.id == BPG || owner.id == BMO) && !owner.ptd)
                        out.report("AFP-TEXT-001", -1, "text without OEG", "PTD in the active environment",
                                "Text has no inherited descriptor", "Add PTD after PGD and any OBD/OBP in the AEG.",
                                owner.id == BPG ? SPEC + "80, Fig. 27, note 3" : OVERLAY);
                }
            }
            case BPF -> closed = true;
            default -> { }
        }
    }

    void leave(int id) {
        if (id >>> 8 == 0xd3a9 && current().id == id - 256) stack.removeLast();
    }

    void finish(FieldChecks.Reporter out) {
        while (!stack.isEmpty()) {
            unclosed(out, "EOF");
            stack.removeLast();
        }
        if (pendingIndex || !fileDocument) missingDocument(out);
    }
}
