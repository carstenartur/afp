// SPDX-License-Identifier: MIT
package io.github.carstenartur.ppml;

import java.io.IOException;
import java.util.Set;
import java.util.regex.Pattern;
import io.github.carstenartur.ppml.PpmlInput.Node;

/** Checks the print instructions understood by this implementation, before resolving any data. */
final class PpmlProfile {
    private PpmlProfile() {}
    private static final Pattern DECIMAL = Pattern.compile(
            "[+-]?(?:[0-9]+|(?:[0-9]+\\.[0-9]*|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?)");
    private static final Set<String> FORMATS = Set.of("application/postscript","application/pdf",
            "image/jpeg","image/tiff","image/png","application/vnd.ibm.modcap");

    static void check(Node root) throws IOException {
        if (!root.name().equals("PPML")) throw root.error("7.3","expected PPML root");
        check(root,false);
    }

    private static void check(Node n, boolean design) throws IOException {
        String section = section(n);
        if (!n.name().endsWith("INTERNAL_DATA") && !n.text().isBlank())
            throw n.error(section,"unexpected text");
        switch (n.name()) {
            case "PPML" -> {
                attrs(n,"Version Creator Label Class CreationDate ResourcesIncluded SheetLayoutIncluded");
                if (!need(n,"Version").equals("3.0")) throw n.error(section,"expected Version 3.0");
                requireDefault(n,"SheetLayoutIncluded","No");
                if (!Set.of("Yes","No").contains(n.attrs().getOrDefault("ResourcesIncluded","No")))
                    throw n.error(section,"expected Yes or No for ResourcesIncluded");
                container(n,"CONFORMANCE JOB DOCUMENT_SET");
            }
            case "CONFORMANCE" -> {
                attrs(n,"Subset Level");
                need(n,"Subset");
                if (n.attrs().containsKey("Level")) need(n,"Level");
                leaf(n);
            }
            case "DOCUMENT_SET","JOB" -> {
                attrs(n,"Label Class DocumentCount");
                container(n,"DOCUMENT");
                declaredCount(n,"DocumentCount","DOCUMENT");
            }
            case "DOCUMENT" -> {
                attrs(n,"Label Class DocumentCopies PageCount");
                requireDefault(n,"DocumentCopies","1");
                container(n,"PAGE");
                declaredCount(n,"PageCount","PAGE");
            }
            case "PAGE" -> {
                attrs(n,"Label Class");
                container(n,"MARK");
            }
            case "PAGE_DESIGN" -> {
                attrs(n,"TrimBox BleedBox");
                var trim=numbers(n,"TrimBox",4);
                if (n.attrs().containsKey("BleedBox")) {
                    var bleed=numbers(n,"BleedBox",4);
                    if (bleed[0]>trim[0] || bleed[1]>trim[1] || bleed[2]<trim[2] || bleed[3]<trim[3])
                        throw n.error("7.7.4.2","BleedBox must contain TrimBox");
                }
                leaf(n);
            }
            case "MARK","REUSABLE_OBJECT" -> {
                boolean mark = n.name().equals("MARK");
                attrs(n,mark ? "Position BlendMode" : "");
                if (mark) {
                    numbers(n,"Position",2);
                    requireDefault(n,"BlendMode","Normal");
                }
                int items=0;
                for (Node c:n.children()) {
                    switch (c.name()) {
                        case "VIEW" -> {
                            if (count(n,"VIEW")!=1 || mark && items>0 || !mark && items==0)
                                throw n.error(section,"unexpected VIEW position");
                        }
                        case "OCCURRENCE_LIST" -> {
                            if (mark || c!=n.children().getLast()) throw n.error(section,"unexpected OCCURRENCE_LIST");
                        }
                        case "MARK","OCCURRENCE_REF","OBJECT" -> {
                            if (!mark && c.name().equals("OCCURRENCE_REF")
                                    || !c.name().equals("OBJECT") && mark && n.children().getFirst().name().equals("VIEW"))
                                throw n.error(section,"unsupported content order");
                            items++;
                        }
                        default -> throw n.error(section,"unexpected " + c.name());
                    }
                }
                if (items==0 || !mark && count(n,"OCCURRENCE_LIST")!=1)
                    throw n.error(section,"expected content" + (mark ? "" : " then OCCURRENCE_LIST"));
                if (!mark && count(n,"VIEW")==1 && !n.children().get(n.children().size()-2).name().equals("VIEW"))
                    throw n.error(section,"VIEW must follow content");
            }
            case "VIEW" -> {
                attrs(n,"");
                children(n,"TRANSFORM CLIP_RECT",0);
                if (count(n,"TRANSFORM")>1 || count(n,"CLIP_RECT")>1
                        || n.children().size()==2 && n.children().getFirst().name().equals("CLIP_RECT"))
                    throw n.error(section,"expected optional TRANSFORM then optional CLIP_RECT");
            }
            case "TRANSFORM" -> {
                attrs(n,"Matrix");
                var m = numbers(n,"Matrix",6);
                if (m[0]*m[3]==m[1]*m[2]) throw n.error(section,"singular Matrix");
                leaf(n);
            }
            case "CLIP_RECT" -> { attrs(n,"Rectangle"); numbers(n,"Rectangle",4); leaf(n); }
            case "OBJECT" -> {
                attrs(n,"Class Position BlendMode");
                numbers(n,"Position",2);
                requireDefault(n,"BlendMode","Normal");
                children(n,"SOURCE VIEW",1);
                if (count(n,"SOURCE")!=1 || count(n,"VIEW")>1)
                    throw n.error(section,"expected one SOURCE and at most one VIEW");
            }
            case "SOURCE" -> {
                attrs(n,"Format Dimensions ClippingBox Transparency");
                requireDefault(n,"Transparency","None");
                format(n);
                var d = numbers(n,"Dimensions",2);
                if (d[0]<=0 || d[1]<=0) throw n.error(section,"Dimensions must be positive");
                if (n.attrs().containsKey("ClippingBox")) numbers(n,"ClippingBox",4);
                children(n,"INTERNAL_DATA EXTERNAL_DATA INTERNAL_DATA_REF",1);
            }
            case "EXTERNAL_DATA" -> {
                attrs(n,"Src Checksum ChecksumType SourceUsage");
                need(n,"Src");
                if (!Set.of("Single","Multiple","Unknown").contains(n.attrs().getOrDefault("SourceUsage","Unknown")))
                    throw n.error("7.2.12","expected Single, Multiple or Unknown for SourceUsage");
                leaf(n);
            }
            case "INTERNAL_DATA","REUSABLE_INTERNAL_DATA" -> {
                boolean reusable=n.name().equals("REUSABLE_INTERNAL_DATA");
                attrs(n,"Label Creator Encoding CharacterSet" + (reusable ? " Name Format" : ""));
                if (reusable) { format(n); need(n,"Name"); }
                if (!"UTF-8".equalsIgnoreCase(n.attrs().getOrDefault("CharacterSet","UTF-8")))
                    throw n.error(section,"expected UTF-8 data");
                leaf(n);
            }
            case "INTERNAL_DATA_REF","OCCURRENCE_REF" -> {
                attrs(n,"Ref"); need(n,"Ref"); leaf(n);
            }
            case "OCCURRENCE_LIST" -> { attrs(n,""); children(n,"OCCURRENCE",1); }
            case "OCCURRENCE" -> {
                attrs(n,"Name Scope BlendMode");
                need(n,"Name");
                requireDefault(n,"BlendMode","Normal");
                children(n,"VIEW",0);
                if (n.children().size()>1) throw n.error(section,"expected at most one VIEW");
            }
            default -> throw n.error(section,"unsupported instruction");
        }
        for (Node child:n.children()) {
            if (child.name().equals("PAGE_DESIGN")) design=true;
            check(child,design);
        }
        if (n.name().equals("PAGE") && !design) throw n.error("7.7","no PAGE_DESIGN in effect");
    }

    private static void container(Node n, String content) throws IOException {
        children(n,"PAGE_DESIGN REUSABLE_OBJECT REUSABLE_INTERNAL_DATA " + content,
                n.name().equals("PPML") || n.name().equals("PAGE") ? 0 : 1);
        int declarations=count(n,"CONFORMANCE");
        for (int i=0;i<declarations;i++)
            if (!n.children().get(i).name().equals("CONFORMANCE"))
                throw n.error("7.8","put CONFORMANCE declarations before design and content");
        int designs=count(n,"PAGE_DESIGN");
        if (designs>1 || designs==1 && !n.children().get(declarations).name().equals("PAGE_DESIGN"))
            throw n.error(section(n),"put one PAGE_DESIGN before content");
        if (designs==1 && n.children().size()==1 && !Set.of("PPML","PAGE").contains(n.name()))
            throw n.error(section(n),"expected content after PAGE_DESIGN");
    }

    private static void format(Node n) throws IOException {
        if (!FORMATS.contains(need(n,"Format"))) throw n.error(section(n),"unsupported Format");
    }
    private static void leaf(Node n) throws IOException { children(n,"",0); }
    private static void children(Node n, String allowed, int min) throws IOException {
        if (n.children().size()<min) throw n.error(section(n),"expected child from " + allowed);
        for (Node child:n.children()) if (!(" "+allowed+" ").contains(" "+child.name()+" "))
            throw child.error(section(n),"unsupported child of "+n.name());
    }
    private static int count(Node n,String name) {
        return (int)n.children().stream().filter(c -> c.name().equals(name)).count();
    }
    private static void declaredCount(Node n,String key,String child) throws IOException {
        String value=n.attrs().get(key);
        if (value==null) return;
        int actual=count(n,child);
        try {
            if (value.matches("[+-]?[0-9]+") && Integer.parseInt(value)==actual) return;
        } catch (NumberFormatException ignored) {
            // A count outside the integer range cannot equal the bounded number of children.
        }
        throw n.error(section(n),key+" must match "+actual+" direct "+child+" elements");
    }
    private static void attrs(Node n,String allowed) throws IOException {
        for (String key:n.attrs().keySet()) if (!(" "+allowed+" ").contains(" "+key+" "))
            throw n.error(section(n),"unsupported attribute "+key);
    }
    static String need(Node n,String key) throws IOException {
        String value=n.attrs().get(key);
        if (value==null || value.isBlank()) throw n.error(section(n),"missing "+key);
        return value;
    }
    private static void requireDefault(Node n,String key,String expected) throws IOException {
        if (!n.attrs().getOrDefault(key,expected).equals(expected))
            throw n.error(section(n),"only "+key+"="+expected+" supported");
    }
    static boolean sameDimensions(double x,double y,double w,double h) {
        return Math.abs(x-w)<0.001 && Math.abs(y-h)<0.001;
    }
    static double[] numbers(Node n,String key,int count) throws IOException {
        String[] parts=need(n,key).strip().split("\\s+");
        if (parts.length!=count) throw n.error(section(n),key+" expects "+count+" values");
        var values=new double[count];
        for (int i=0;i<count;i++) {
            if (!DECIMAL.matcher(parts[i]).matches() || Math.abs(values[i]=Double.parseDouble(parts[i]))>100_000)
                throw n.error(section(n),key+" expects decimals in [-100000,100000]");
        }
        if (count==4 && !(values[0]<values[2] && values[1]<values[3]))
            throw n.error(section(n),key+" expects llx lly urx ury with positive extent");
        return values;
    }
    static String section(Node n) {
        return switch (n.name()) {
            case "PPML" -> "7.3";
            case "DOCUMENT_SET","JOB" -> "7.4";
            case "DOCUMENT" -> "7.5";
            case "PAGE" -> "7.6";
            case "PAGE_DESIGN" -> "7.7";
            case "CONFORMANCE" -> "7.8";
            case "MARK" -> "7.9";
            case "VIEW" -> "7.10";
            case "TRANSFORM" -> "7.11";
            case "CLIP_RECT" -> "7.12";
            case "OBJECT" -> "7.13";
            case "SOURCE" -> "7.14";
            case "EXTERNAL_DATA" -> "7.16";
            case "INTERNAL_DATA" -> "7.18";
            case "REUSABLE_INTERNAL_DATA" -> "7.19";
            case "INTERNAL_DATA_REF" -> "7.20";
            case "REUSABLE_OBJECT" -> "7.21";
            case "OCCURRENCE_LIST" -> "7.22";
            case "OCCURRENCE" -> "7.23";
            case "OCCURRENCE_REF" -> "7.24";
            default -> "7";
        };
    }
}
