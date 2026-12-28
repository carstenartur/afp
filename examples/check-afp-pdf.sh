#!/bin/sh
# Run from the repository root after building the runtime classpath.
set -eu

if [ "$#" -ne 1 ] || [ ! -r "$1" ] || [ ! -f "$1" ]; then
    echo "Usage: sh examples/check-afp-pdf.sh path/to/embeddable.ttf" >&2
    exit 2
fi
for tool in java pdfinfo pdftotext; do
    command -v "$tool" >/dev/null || { echo "Missing command: $tool" >&2; exit 2; }
done

deps=$(cat target/classpath.txt)
cp="target/classes:$deps"
dir=$(mktemp -d target/afp-pdf.XXXXXXXX)
java -cp "$cp" examples/RenderAfp.java --write-sample "$dir/hello.afp"
java -cp "$cp" tools/AfpPdf.java "$dir/hello.afp" "$dir/hello.pdf" "$1"

# Check the serialized file with an independent reader.
LC_ALL=C pdfinfo "$dir/hello.pdf" > "$dir/info.txt"
grep -Eq '^Pages:[[:space:]]+1[[:space:]]*$' "$dir/info.txt" || {
    echo "Expected exactly one page in $dir/hello.pdf" >&2
    exit 1
}
actual=$(pdftotext -enc UTF-8 -nopgbrk "$dir/hello.pdf" -)
if [ "$actual" != 'Hello, AFP!' ]; then
    echo "Unexpected PDF text in $dir/hello.pdf" >&2
    exit 1
fi
printf 'PASS  %s  (1 page, Hello, AFP!)\n' "$dir/hello.pdf"
