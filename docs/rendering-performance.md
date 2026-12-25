# Rendering performance baseline

[CI evidence](https://github.com/carstenartur/afp/actions/runs/51843545259),
revision 7d35305d93ba4d0ba39fa65dda9f69de302242fa.

Java 25, 128 MiB heap, headless, same runner, balanced order
none/SVG/Java2D/Java2D/SVG/none. Each invocation has three warmups
and five measured passes of 10,000 synthetic pages with 40 text lines
and one 8x2 image.

| Backend | Median ms | Median allocated bytes/page |
| --- | ---: | ---: |
| Parser only | 151.243 | 44896.52 |
| SVG | 1657.298 | 169620.11 |
| Java2D | 1739.509 | 775099.51 |

SVG includes StringWriter and PNG encoding; Java2D includes a new
72 dpi ARGB output buffer per page. These are different output contracts,
not interchangeable renderers. Allocations are cumulative thread allocations,
not peak retained memory. Visual equivalence and external AFP conformance
are not established. Future experiments should separate output buffer reuse,
font reuse and encoding costs, with pixel or XML regression tests.
