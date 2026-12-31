# Review recurring forms

Run the print tool with `review afp FILE` to inspect repeated page layouts. Check the `forms` object once the complete scan has succeeded. The shared [FormStudy](../document-core/src/main/java/io/github/carstenartur/document/analysis/FormStudy.java) reads the same RGB strips as the coverage analysis and keeps tile fingerprints instead of retaining the rendered pages.

Each family lists its raster dimensions, a numeric identifier and the one-based output pages assigned to it. Equal paper geometry is required. The closest family needs at least one third of the occupied tiles in the union to match the first page of that family. Blank pages form a separate family per raster size. Grouping depends on emission order and rendering resolution. The index admits up to 64 layouts and 100,000 sides. Additional unmatched sides contribute to `unclassified`.

Read `regions` left to right from the top of the page using `columns` and `rows`. The current grid has 12 columns and 16 rows.

| Symbol | Region |
|---|---|
| `.` | White throughout |
| `?` | Printed on a page that has no other family member yet |
| `F` | Fixed visible marks throughout the family |
| `V` | Variable marks or missing content on one or more pages |

Each entry in `outliers` is a pair of the zero-based tile index and the one-based page number. It identifies a region where at least two other members agree and only this page differs. For example, `[191,7]` suggests checking the bottom right corner of page 7. A page may be flagged in several regions.

Treat isolated changes and single-member layouts as prompts for human review. A change to a variable field can be intentional. Tile fingerprints can collide, and this analysis cannot establish recipient identity or exact image equality.
