package io.github.carstenartur.afp;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Objects;
import org.antlr.v4.runtime.*;
import org.antlr.v4.runtime.tree.TerminalNode;
import io.github.carstenartur.afp.internal.ModcaParser;
import io.github.carstenartur.afp.internal.ModcaParserBaseListener;

/** Streaming parser for the initial document/page structural subset. */
public final class AfpParser {
    public void parse(InputStream input, AfpListener listener) throws IOException {
        parse(input, listener, Mode.DOCUMENT);
    }

    /** Parse standalone CPC/CPI sequences using the same streaming grammar infrastructure. */
    public void parseCodePageFields(InputStream input, AfpListener listener) throws IOException {
        parse(input, listener, Mode.CODE_PAGE_FIELDS);
    }

    public void parseCodePageResource(InputStream input, AfpListener listener) throws IOException {
        parse(input, listener, Mode.CODE_PAGE_RESOURCE);
    }

    void parsePage(InputStream input,AfpListener listener) throws IOException {
        parse(input,listener,Mode.PAGE);
    }

    void parseImage(InputStream input,AfpListener listener) throws IOException {
        parse(input,listener,Mode.IMAGE);
    }

    void parseLibrary(InputStream input, AfpListener listener) throws IOException {
        parse(input, listener, Mode.LIBRARY);
    }

    private enum Mode { IMAGE, LIBRARY, DOCUMENT, PAGE, CODE_PAGE_FIELDS, CODE_PAGE_RESOURCE }

    private void parse(InputStream input, AfpListener listener, Mode mode) throws IOException {
        Objects.requireNonNull(input);
        Objects.requireNonNull(listener);
        // UnbufferedTokenStream eagerly reads the first field in its constructor.
        try {
            parseFields(input,listener,mode);
        } catch (UncheckedIOException e) {
            throw e.getCause();
        } catch (org.antlr.v4.runtime.misc.ParseCancellationException e) {
            throw new IOException("Invalid AFP structure: " + mode, e);
        }
    }

    private void parseFields(InputStream input,AfpListener listener,Mode mode) {
        var source = new Fields(input, mode == Mode.CODE_PAGE_FIELDS || mode == Mode.CODE_PAGE_RESOURCE);
        var parser = new ModcaParser(new UnbufferedTokenStream<Token>(source));
        parser.setBuildParseTree(false);
        parser.removeErrorListeners();
        parser.setErrorHandler(new BailErrorStrategy());
        parser.addParseListener(new ModcaParserBaseListener() {
            @Override public void visitTerminal(TerminalNode node) {
                if (!(node.getSymbol() instanceof FieldToken token)) return;
                switch (token.getType()) {
                    case ModcaParser.BDT -> listener.beginDocument();
                    case ModcaParser.BNG -> listener.beginPageGroup();
                    case ModcaParser.BPG -> listener.beginPage();
                    default -> { }
                }
                listener.field(token.field);
                switch (token.getType()) {
                    case ModcaParser.EDT -> listener.endDocument();
                    case ModcaParser.ENG -> listener.endPageGroup();
                    case ModcaParser.EPG -> listener.endPage();
                    default -> { }
                }
            }
        });
        switch (mode) {
            case DOCUMENT -> parser.stream();
            case IMAGE -> parser.singleImage();
            case LIBRARY -> parser.library();
            case PAGE -> parser.singlePage();
            case CODE_PAGE_FIELDS -> parser.codePageFields();
            case CODE_PAGE_RESOURCE -> parser.codePageResource();
        }
    }

    private static final class FieldToken extends CommonToken {
        private static final long serialVersionUID = 1L;
        private final transient StructuredField field;
        FieldToken(int type, StructuredField field) {
            super(type, Integer.toHexString(field.identifier()));
            this.field = field;
        }
    }

    static int token(int id) {
        return switch (id) {
            case 0xd3a887 -> ModcaParser.BCP;
            case 0xd3a687 -> ModcaParser.CPD;
            case 0xd3a987 -> ModcaParser.ECP;
            case 0xd3a787 -> ModcaParser.CPC;
            case 0xd38c87 -> ModcaParser.CPI;
            case 0xd3eeee -> ModcaParser.NOP;
            case 0xd3a889 -> ModcaParser.BFN;
            case 0xd3a689 -> ModcaParser.FND;
            case 0xd3a789 -> ModcaParser.FNC;
            case 0xd3a289 -> ModcaParser.FNM;
            case 0xd3ae89 -> ModcaParser.FNO;
            case 0xd3ac89 -> ModcaParser.FNP;
            case 0xd38c89 -> ModcaParser.FNI;
            case 0xd3ab89 -> ModcaParser.FNN;
            case 0xd3ee89 -> ModcaParser.FNG;
            case 0xd3a989 -> ModcaParser.EFN;
            case 0xd3a88a -> ModcaParser.BCF;
            case 0xd3a78a -> ModcaParser.CFC;
            case 0xd38c8a -> ModcaParser.CFI;
            case 0xd3a98a -> ModcaParser.ECF;
            case 0xd3a8cd -> ModcaParser.BFM;
            case 0xd3a9cd -> ModcaParser.EFM;
            case 0xd3a8c4 -> ModcaParser.BDG;
            case 0xd3a9c4 -> ModcaParser.EDG;
            case 0xd3a8c5 -> ModcaParser.BFG;
            case 0xd3a9c5 -> ModcaParser.EFG;
            case 0xd3abcc -> ModcaParser.IMM;
            case 0xd3a8cc -> ModcaParser.BMM;
            case 0xd3a9cc -> ModcaParser.EMM;
            case 0xd3a688 -> ModcaParser.MDD;
            case 0xd3a288 -> ModcaParser.MCC;
            case 0xd3a788 -> ModcaParser.MMC;
            case 0xd3a6c5 -> ModcaParser.FGD;
            case 0xd3acaf, 0xd3b1af -> ModcaParser.PGP;
            case 0xd3a85f -> ModcaParser.BPS;
            case 0xd3a95f -> ModcaParser.EPS;
            case 0xd3af5f -> ModcaParser.IPS;
            case 0xd3b15f -> ModcaParser.MPS;
            case 0xd3a8bb -> ModcaParser.BGR;
            case 0xd3a9bb -> ModcaParser.EGR;
            case 0xd3a6bb -> ModcaParser.GDD;
            case 0xd3eebb -> ModcaParser.GAD;
            case 0xd3abbb -> ModcaParser.MGO;
            case 0xd3a8df -> ModcaParser.BMO;
            case 0xd3a9df -> ModcaParser.EMO;
            case 0xd3abd8 -> ModcaParser.MPO;
            case 0xd3afd8 -> ModcaParser.IPO;
            case 0xd3a8eb -> ModcaParser.BBC;
            case 0xd3a9eb -> ModcaParser.EBC;
            case 0xd3abeb -> ModcaParser.MBC;
            case 0xd3a6eb -> ModcaParser.BDD;
            case 0xd3eeeb -> ModcaParser.BDA;
            case 0xd3a8a8 -> ModcaParser.BDT;
            case 0xd3a9a8 -> ModcaParser.EDT;
            case 0xd3a8ad -> ModcaParser.BNG;
            case 0xd3a9ad -> ModcaParser.ENG;
            case 0xd3a8af -> ModcaParser.BPG;
            case 0xd3a9af -> ModcaParser.EPG;
            case 0xd3a8c6 -> ModcaParser.BRG;
            case 0xd3a9c6 -> ModcaParser.ERG;
            case 0xd3a8ce -> ModcaParser.BRS;
            case 0xd3a9ce -> ModcaParser.ERS;
            case 0xd3a8c9 -> ModcaParser.BAG;
            case 0xd3a9c9 -> ModcaParser.EAG;
            case 0xd3a89b -> ModcaParser.BPT;
            case 0xd3a99b -> ModcaParser.EPT;
            case 0xd3ee9b -> ModcaParser.PTX;
            case 0xd3a8fb -> ModcaParser.BIM;
            case 0xd3a9fb -> ModcaParser.EIM;
            case 0xd3eefb -> ModcaParser.IPD;
            case 0xd3a8c7 -> ModcaParser.BOG;
            case 0xd3a9c7 -> ModcaParser.EOG;
            case 0xd3afc3 -> ModcaParser.IOB;
            case 0xd3a6af -> ModcaParser.PGD;
            case 0xd3b19b -> ModcaParser.PTD;
            case 0xd3abc3 -> ModcaParser.MDR;
            case 0xd3a892 -> ModcaParser.BOC;
            case 0xd3ee92 -> ModcaParser.OCD;
            case 0xd3a992 -> ModcaParser.EOC;
            case 0xd3ab8a -> ModcaParser.MCF;
            case 0xd3a66b -> ModcaParser.OBD;
            case 0xd3a6c3 -> ModcaParser.OBD;
            case 0xd3ac6b -> ModcaParser.OBP;
            case 0xd3acc3 -> ModcaParser.OBP;
            case 0xd3abfb -> ModcaParser.MIO;
            case 0xd3a6fb -> ModcaParser.IDD;
            case 0xd3a088 -> ModcaParser.MFC;
            case 0xd3a090 -> ModcaParser.TLE;
            case 0xd3a67b -> ModcaParser.IID;
            case 0xd3a692 -> ModcaParser.CDD;
            case 0xd3a69b -> ModcaParser.PTD1;
            case 0xd3a77b -> ModcaParser.IOC;
            case 0xd3a79b -> ModcaParser.CTC;
            case 0xd3a7a8 -> ModcaParser.PEC;
            case 0xd3a7af -> ModcaParser.PMC;
            case 0xd3a87b -> ModcaParser.BII;
            case 0xd3a8a5 -> ModcaParser.BPF;
            case 0xd3a8a7 -> ModcaParser.BDI;
            case 0xd3a8d9 -> ModcaParser.BSG;
            case 0xd3a97b -> ModcaParser.EII;
            case 0xd3a9a5 -> ModcaParser.EPF;
            case 0xd3a9a7 -> ModcaParser.EDI;
            case 0xd3a9d9 -> ModcaParser.ESG;
            case 0xd3ab88 -> ModcaParser.MMT;
            case 0xd3ab92 -> ModcaParser.MCD;
            case 0xd3ab9b -> ModcaParser.MPT;
            case 0xd3abaf -> ModcaParser.MPG;
            case 0xd3abcd -> ModcaParser.MMD;
            case 0xd3abea -> ModcaParser.MSU;
            case 0xd3ac7b -> ModcaParser.ICP;
            case 0xd3adc3 -> ModcaParser.PPO;
            case 0xd3afaf -> ModcaParser.IPG;
            case 0xd3b18a -> ModcaParser.MCF1;
            case 0xd3b1df -> ModcaParser.MMO;
            case 0xd3b288 -> ModcaParser.PFC;
            case 0xd3b2a7 -> ModcaParser.IEL;
            case 0xd3b490 -> ModcaParser.LLE;
            case 0xd3ee7b -> ModcaParser.IRD;
            default -> ModcaParser.OTHER;
        };
    }

    private static final class Fields implements TokenSource {
        private final InputStream input;
        private TokenFactory<?> factory = CommonTokenFactory.DEFAULT;
        private final boolean codePage;
        Fields(InputStream input, boolean codePage) { this.input = input; this.codePage = codePage; }
        @Override public Token nextToken() {
            try {
                var field = StructuredField.read(input);
                if (field == null) return new CommonToken(Token.EOF, "<EOF>");
                int type = codePage ? switch (field.identifier()) {
                    case 0xd3eeee -> ModcaParser.NOP;
                    case 0xd3a887 -> ModcaParser.BCP;
                    case 0xd3a687 -> ModcaParser.CPD;
                    case 0xd3a987 -> ModcaParser.ECP;
                    case 0xd3a787 -> ModcaParser.CPC;
                    case 0xd38c87 -> ModcaParser.CPI;
                    default -> ModcaParser.OTHER;
                } : token(field.identifier());
                return new FieldToken(type, field);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        @Override public int getLine() { return 1; }
        @Override public int getCharPositionInLine() { return -1; }
        @Override public CharStream getInputStream() { return null; }
        @Override public String getSourceName() { return "AFP stream"; }
        @Override public TokenFactory<?> getTokenFactory() { return factory; }
        @Override public void setTokenFactory(TokenFactory<?> factory) { this.factory = factory; }
    }
}
