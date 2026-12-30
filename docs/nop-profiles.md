# Reading private NOP metadata

[Documentation](README.md) · [Logical tags and indexes](metadata-tags.md) · [Java profiles](../src/main/java/io/github/carstenartur/afp/NopProfile.java)

An AFP NOP (`D3EEEE`) can contain arbitrary bytes. Its presence does not
change the printed page. The [MO:DCA reference, p. 299](https://www.afpconsortium.org/uploads/1/1/8/4/118458708/modca-reference-10.pdf#page=331)
allows processing systems to discard NOPs. Confirm the producer's contract
before using them to split jobs, route mail or index customer records.

## Select a profile

Without a decoder, `AfpMetadata` reports NOPs as undecoded records. Use
`AfpScanner` to preserve each physical field, including the original flags,
extension and padding. Never log private payloads or export all attributes
by default.

For this **synthetic** archive, an EBCDIC prefix identifies a fixed record
between the beginning of a named page group and its first page. Save this
UTF-8 Java properties file as `archive.properties`.

```properties
name=Archive
format=fixed
signature=ARCHIV01
scope=PAGE_GROUP
encoding=IBM273
fields=contract:8:12,type:20:4,date:24:8:yyyyMMdd
```

With JDK 25 and the library on the class path, the following method counts
the decoded contract numbers without displaying any. It requires the caller
to supply a diagnostic handler. The caller retains ownership of both streams.

```java
import io.github.carstenartur.afp.*;
import java.io.*;
import java.nio.charset.Charset;
import java.util.List;
import java.util.function.Consumer;

class CountContracts {
    static long count(InputStream afp, InputStream config,
                      Consumer<AfpScanner.Diagnostic> report) throws IOException {
        var profile = NopProfile.load(config);
        long[] count = {0};
        AfpMetadata.read(afp, AfpScanner.Mode.COMPATIBLE, Charset.forName("IBM500"),
                List.of(profile.decoder()), item -> {
                    if (item.source() == AfpMetadata.Source.NOP
                            && "contract".equals(item.name())) count[0]++;
                }, report);
        return count[0];
    }
}
```

Reuse the immutable profile across files. Create a fresh decoder with
`profile.decoder()` for each scan. The fallback character set passed to
`AfpMetadata.read` controls logical tags. The profile separately specifies
the encoding of private data. A group NOP has no implied inheritance.
`PAGE_GROUP` also matches records between or after pages within a group.
A producer's exact placement policy may require additional checks.

## Search private NOPs in the browser

Open an AFP file in the [viewer](https://carstenartur.github.io/afp/viewer.html),
choose **Contents**, then select a local file under **Private NOP profile**.
This explicitly enables matching NOP labels independently of **Show names and
tags**. Select **Remove profile**, close Contents or change the AFP file to
clear the profile. Private NOP labels stay out of PDF bookmarks.

The fixed archive example above works in the browser. For a different
producer, suppose a page contains a NOP with the UTF-8 bytes of
`ACME:7123|001`. Save the following as `mail.properties` and select it.
Searching for `id = 7123` now locates that page. All examples are synthetic.

```properties
name=Mail
format=delimited
signature=ACME:
scope=PAGE
columns=id,batch
```

Only select a profile you trust. A delimited profile displays every declared
column. Use fixed slices to expose just the byte ranges you need. A signature
or scope mismatch produces no labels. A malformed matching record contributes
no partial values.

The browser accepts a subset of the Java format.

- Use UTF-8 properties up to 64 KiB with one literal `key=value` per line.
  Blank lines and lines starting with `#` or `!` are ignored. Duplicate
  keys, escapes and continuations are rejected.
- Choose `fixed` or `delimited` and supply exactly one nonempty `signature`
  or `signatureHex` of up to 256 bytes. Use `UTF-8` (default), `IBM500`,
  `IBM273` or `IBM037`. The available scopes are `DOCUMENT`, `PAGE_GROUP`,
  `PAGE` and `ANY` (default, within the document hierarchy).
- Use up to 16 fields per record with names up to 128 characters and values
  up to 1,024 UTF-16 code units. A fixed slice spans at most 4,096 bytes.
  The viewer rejects control and formatting characters in labels and applies
  its [overall outline limits](browser-rendering.md#navigate-a-print-job).
- Use Java for additional formats, index scope or private multipart records.

## Define the record layout

The required keys are `name` and `format`. Profile names may contain up to
128 characters. Unknown options fail at load time. Use `signature` for
a literal prefix in the selected code page or `signatureHex` for exact
bytes without spaces. A profile with neither matches every NOP in scope.
Prefer a narrow signature, particularly on streams from multiple systems.

`scope` accepts `ANY` (default), `DOCUMENT` (outside groups, pages and indexes),
`PAGE_GROUP` (outside pages), `PAGE`, and `INDEX`. Each matching profile runs
in the order supplied. Duplicate names remain separate. The field payload
excludes the introducer, its extension and padding. For fixed records the
offsets include the prefix. All other generic decoders consume the bytes
after the prefix. Text defaults to UTF-8. Invalid byte sequences fail decoding.

| Format | Options and interpretation |
|---|---|
| `fixed` | `fields=name:offset:width,...` with zero-based byte offsets and positive widths. The optional fourth component `yyyyMMdd` validates an eight-digit date and returns ISO form. Spaces are retained. |
| `pairs` | `a=1;b=2` uses `separator=;` and `assignment==`. Only the first assignment per pair separates the name and value. No quoting or empty pair is allowed. |
| `delimited` | `columns=branch,id,year` requires exactly three fields, separated by a literal vertical bar by default. Change `separator` to suit the input. Empty values are retained. |
| `tlv` | Each record has an unsigned one-byte tag and two-byte big-endian value length. Both the tag and the arbitrary value bytes are returned as lower-case hexadecimal strings. |
| `json` | Objects or arrays yield scalar values with slash paths, including zero-based array indices. Booleans, numbers and null use their literal text. Strings are unescaped. |
| `xml` | Text and attributes use slash paths such as `/record/@id`. Direct text in mixed content is concatenated. Repeated elements remain separate. DTDs and external entity resolution are disabled. |
| `infoprint` | Uses the InfoPrint XT signature and level described below. Defaults to IBM500 for text. |

JSON and XML paths escape tilde and slash as `~0` and `~1`. The built-in
decoders cap each output at 1,024 values, 1,024 characters per key and
1,048,576 combined key and value characters. The nesting limit is 32.
A profile can contain up to 256 columns or slices. The configuration
file limit is 64 KiB.

## Multiple NOPs

`multipart=true` enables a **private example convention** for the generic
profiles. Each field begins with the same optional signature followed by a
one-byte part number starting at 1 and a one-byte total count. Both numbers
are unsigned. The reader keeps the signature once, removes these control
bytes and joins data bytes before text decoding. It accepts up to 64 adjacent
fields in the same scope and up to 1 MiB including the retained signature.
The decoded values are reported on the completing field. Missing, reordered
or interrupted parts cause a diagnostic. Check the original physical events
for the exact location of each part.

This convention is separate from MO:DCA structured-field segmentation.
Use one mechanism per record. For another company's layout, implement
[NopDecoder](../src/main/java/io/github/carstenartur/afp/NopDecoder.java)
and define its signature, scope, limits and end-of-stream checks explicitly.
Malformed matching data throws `IOException` from the decoder. Compatible
inspection reports the problem and can continue. Strict inspection stops.

## RICOH InfoPrint XT

Use `NopProfile.infoPrintXt().decoder()` or select `format=infoprint`.
The decoder follows [InfoPrint XT for AIX, G550-1339-07, pp. 92–95](https://help.ricohsoftware.com/swinfocenter/infoprint-xt/en-us/pdfs/G550-1339-07.pdf#page=94).
It matches the EBCDIC `AIOX2AFP` signature, checks level zero and verifies
the keyword-specific data length. It exposes header indicators (`CTLHEADR`),
operator messages and their suspension flag (`XRXOTEXT`), comment text
(`XRXCDJDE`), and hexadecimal resource level and ink bytes (`AFPRLEVL`,
`XRXHCINK`). No operator command is executed. Select the producer's code
page with `encoding` when needed. The signature and keywords stay EBCDIC.

The [tests](../src/test/java/io/github/carstenartur/afp/NopProfileTest.java)
use original synthetic records. No customer data, vendor code or product
fixtures are distributed. Validate each profile against authorized producer
samples before using the decoded values in production.
