// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.AfpGroups;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/** Use a known producer's code page. Report tag presence without disclosing its value. */
public class ScanGroups {
    public static void main(String[] args) throws IOException {
        if (args.length != 1) throw new IllegalArgumentException("input.afp");
        var groups = AfpGroups.scan(Path.of(args[0]), Charset.forName("IBM500"),
                Set.of("TLE:Route"), List.of());
        for (var group : groups) {
            System.out.printf("document=%d group=%d pages=%d-%d route=%b%n",
                    group.document(), group.group(), group.firstPage(), group.lastPage(),
                    group.attributes().containsKey("TLE:Route"));
        }
    }
}
