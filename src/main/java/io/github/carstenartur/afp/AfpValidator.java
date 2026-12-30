// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Opt-in producer checks for the MO:DCA print-file profile. These checks are independent
 * of rendering and never select a customer NOP decoder or resolve external resources.
 */
public final class AfpValidator {
    private AfpValidator() {}

    public static final String PROFILE = "AFPC-0004-10 print file (supported subset)";
    public static final int MAX_ISSUES = 200;

    public enum Severity { ERROR, WARNING }

    /** Offsets start at zero. byteOffset may point at EOF for a missing field.
     * Ordinals start at one. Document and page are zero outside the corresponding scope. */
    public record Issue(String code, Severity severity, String message, String reference,
                        String hint, String actual, String expected, String path,
                        String field, String id, long ordinal, long offset, long byteOffset,
                        int document, int page) {
        public String describe() {
            return code + " " + severity + " at byte " + byteOffset + " (field #" + ordinal
                    + " " + field + (id.isEmpty() ? "" : " " + id) + ", document " + document
                    + ", page " + page + ", " + path + ") " + message + ". Found " + actual
                    + ". Expected " + expected + ". " + hint + " [" + reference + "]";
        }
    }

    /** Complete means the physical input was scanned to EOF. Inspect valid() for the outcome. */
    public record Report(boolean complete, boolean truncated, long fields, List<Issue> issues) {
        public Report { issues = List.copyOf(issues); }

        public boolean valid() {
            if (!complete || truncated) return false;
            for (Issue issue : issues) if (issue.severity() == Severity.ERROR) return false;
            return true;
        }

        /** Same versioned format for the JVM, CLI and local browser. */
        public String json() {
            var out = new StringBuilder("{\"version\":1,\"profile\":");
            quote(out, PROFILE);
            out.append(",\"complete\":").append(complete).append(",\"truncated\":").append(truncated)
               .append(",\"valid\":").append(valid()).append(",\"fields\":").append(fields)
               .append(",\"issues\":[");
            boolean comma = false;
            for (Issue issue : issues) {
                if (comma) out.append(',');
                comma = true;
                out.append("{\"code\":");
                quote(out, issue.code());
                property(out, "severity", issue.severity().name());
                property(out, "message", issue.message());
                property(out, "reference", issue.reference());
                property(out, "hint", issue.hint());
                property(out, "actual", issue.actual());
                property(out, "expected", issue.expected());
                property(out, "path", issue.path());
                property(out, "field", issue.field());
                property(out, "id", issue.id());
                out.append(",\"ordinal\":").append(issue.ordinal()).append(",\"offset\":").append(issue.offset())
                   .append(",\"byteOffset\":").append(issue.byteOffset()).append(",\"document\":")
                   .append(issue.document()).append(",\"page\":").append(issue.page()).append('}');
            }
            return out.append("]}").toString();
        }

        private static void property(StringBuilder out, String key, String value) {
            out.append(",\"").append(key).append("\":");
            quote(out, value);
        }

        private static void quote(StringBuilder out, String value) {
            out.append('"');
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                if (c == '"' || c == '\\') out.append('\\').append(c);
                else if (c < 32 || c >= 127) out.append("\\u").append(Integer.toHexString(c | 65536).substring(1));
                else out.append(c);
            }
            out.append('"');
        }
    }

    /** Collect up to 200 findings. Input errors from the underlying stream propagate unchanged. */
    public static Report validate(InputStream input) throws IOException {
        return validate(input, MAX_ISSUES);
    }

    /** Stop on unsafe framing, excessive nesting or the requested diagnostic limit. */
    public static Report validate(InputStream input, int limit) throws IOException {
        if (limit < 1 || limit > MAX_ISSUES) throw new IllegalArgumentException("Invalid finding limit");
        var issues = new ArrayList<Issue>();
        var stream = new ValidationStream(Objects.requireNonNull(input), null, issues::add, limit);
        stream.run();
        return new Report(stream.complete, stream.truncated, stream.fields, issues);
    }

    static void strict(InputStream input, AfpScanner.Sink fields, Consumer<AfpScanner.Diagnostic> report)
            throws IOException {
        new ValidationStream(input, Objects.requireNonNull(fields), issue ->
                report.accept(new AfpScanner.Diagnostic(issue.byteOffset(), 0, issue.describe())), 0).run();
    }
}
