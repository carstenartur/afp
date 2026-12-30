// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.AfpBatch;
import io.github.carstenartur.afp.AfpGroups;
import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.AfpResourceLibrary;
import java.io.IOException;
import java.nio.file.Path;

/** Split an image-only job. Keep recipient metadata out of both manifests. */
public class SplitRecipients {
    public static void main(String[] args) throws IOException {
        if (args.length != 2) throw new IllegalArgumentException("input.afp new-directory");
        AfpBatch.split(Path.of(args[0]), Path.of(args[1]), new AfpPageReader(),
                AfpResourceLibrary.EMPTY, AfpGroups.Selection.NONE, null, false);
    }
}
