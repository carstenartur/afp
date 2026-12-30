// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.AfpValidator;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/** Validate a local print file without opening resources or rendering pages. */
public final class AfpValidate {
    private AfpValidate() {}

    public static void main(String[] args) {
        boolean json = args.length == 2 && "--json".equals(args[1]);
        if (!json && args.length != 1) {
            System.err.println("Usage: AfpValidate input.afp [--json]");
            System.exit(2);
            return;
        }
        try {
            AfpValidator.Report report;
            try (var input = new BufferedInputStream(Files.newInputStream(Path.of(args[0])))) {
                report = AfpValidator.validate(input);
            }
            if (json) {
                System.out.println(report.json());
            } else {
                for (var issue : report.issues()) System.out.println(issue.describe());
                System.out.printf("%s | %d fields | %d findings | %s%s%n",
                        AfpValidator.PROFILE, report.fields(), report.issues().size(),
                        report.valid() ? "PASS" : "FAIL", report.complete() ? "" : " (incomplete)");
            }
            if (System.out.checkError()) System.exit(2);
            if (!report.valid()) System.exit(1);
        } catch (IOException | InvalidPathException failure) {
            System.err.println("Cannot read the AFP input. Check the path and read permissions.");
            System.exit(2);
        }
    }
}
