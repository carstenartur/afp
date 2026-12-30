# Logical tags and document indexes

[Documentation](README.md) · [Metadata API](../src/main/java/io/github/carstenartur/afp/AfpMetadata.java) · [Tag decoder](../src/main/java/io/github/carstenartur/afp/TagDecoder.java) · [Index decoder](../src/main/java/io/github/carstenartur/afp/DocumentIndex.java)

Use `AfpMetadata.read` to inspect attributes without decoding fonts or rendering
pages. The following example counts assigned inline and indexed attributes
in source order. The caller owns the stream. Choose the fallback charset for
the producing application.

```java
import io.github.carstenartur.afp.AfpMetadata;
import io.github.carstenartur.afp.AfpScanner;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;

class CountTags {
    static long count(InputStream in, Charset fallback) throws IOException {
        long[] assigned = {0};
        AfpMetadata.read(in, AfpScanner.Mode.COMPATIBLE, fallback, item -> {
            if (item.tag() != null && item.tag().value() != null) assigned[0]++;
        }, issue -> System.err.println("Check field at byte " + issue.offset()));
        return assigned[0];
    }
}
```

A tag logical element (TLE) assigns a named attribute to a page or page
group. Multiple tags can have the same name. Preserve each occurrence,
including its optional qualifier with sequence and level numbers. An empty
attribute-value triplet means the value is unassigned. A missing triplet is
a decoding error. For the inline group tags already in effect when a page
starts, implement `AfpMetadata.Sink.page`. The original tags pass through
`item` once. The receiver can use the ordered group path and page ordinal
from `item.entry().scope()` to distinguish identical names on different pages.

For an index, the begin field (BDI) can identify an external document. Each
index element (IEL) names an entry and can reference a page or group. A TLE
without a target in that index inherits its target from the preceding IEL.
Use `item.tag().reference()` for the effective target, including an explicit
override, and `item.documentReference()` for the external document name.
`item.element()` gives the most recent IEL in this index. The decoder
reports references as data. It never follows them or opens a referenced file.

The [index element](../src/main/java/io/github/carstenartur/afp/DocumentIndex.java)
stores unsigned byte and structured-field positions as `BigInteger`. Offsets
start at the begin-document field (BDT). An external object's byte offset is
null. Missing optional extents are also null. A scanner entry's own offset
counts bytes from the start of the input stream. Keep those two origins
separate. Validate all index positions against the actual data before seeking.

## Reading individual fields

For one complete, unsegmented parameter string use `TagDecoder.decode`
or `DocumentIndex.decode` with `field.payload()` and the inherited charset.
The stream API also joins bounded physical fragments. For lower-level
stateful use, feed every complete field to a fresh `TagDecoder.accept` in
order. It returns a tag only for TLE. Read `lastElement()` after IEL.
The decoder tracks the print file, document, page group, page and index
character encodings. Each character-set triplet applies to the strings
following it, so a name and a value can have different encodings.

Character names, UTF-8, UTF-16BE, ASCII, Latin-1, Windows 1250–1258 and
IBM code pages available in the JVM are supported. A graphic character
set paired with a code page selects the code page without checking
individual repertoire membership. Binary name formats, unsupported code
pages and malformed character data produce diagnostics. In compatible
mode the raw field remains available. No assumption is made about
unknown private triplets. The supported IEL attributes include the name,
page or group reference, medium map, byte and field offsets and extents.
The original field preserves additional attributes.

Only export explicitly selected attributes. Index identifiers and tag values
may contain confidential information.

## Reference

[MO:DCA Reference, AFPC-0004-10](https://www.afpconsortium.org/uploads/1/1/8/4/118458708/modca-reference-10.pdf)
describes indexing and inheritance on pp. 62–65, BDI and EDI on pp. 126
and 176, IEL on pp. 197–198, TLE on pp. 342–343 and the relevant triplets
on pp. 348–357, 381–382, 399–401 and 425. The tests use original synthetic
fields and require no customer data.
