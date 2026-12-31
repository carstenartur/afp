# Inspecting print resources

Run the document-core PrintTool with `inspect afp input.afp` to obtain JSON,
or call `new AfpPrintInput().inspect(stream,612,792)`. The reader uses each
page descriptor. An explicitly configured `AfpPageReader` can supply real font
mappings. Default IBM500 fallback use is reported as a substitution.

For logical text the report lists family, first and last page, page count, run
count, mapped code points and mapping gaps (replacement characters or unpaired
surrogates). Font outlines already converted to graphics have no recoverable
font identity. Repeated immutable symbols are counted by identity within a page.
This counts opportunities for reuse, independent of renderer cache policy.

The ARGB estimate charges four bytes per raster pixel, including repeats, and
reports the largest individual raster. It excludes JVM overhead and encoded
data. The inventory never decodes JPEGs or requests pixel values. The output
contains resource names but omits printed text. Truncation is indicated when
there are more than 256 font labels or substitutions, a label exceeds 192 UTF-16
units, or a page contains over 4,096 distinct symbol identities.
