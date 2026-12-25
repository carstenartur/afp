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

## Reusable raster experiment

[CI evidence](https://github.com/carstenartur/afp/actions/runs/51844049980),
revision c2633096def89e497a21eea32a302cbd39ac025a.
Ten measured passes per backend, same runner and workload.

| Java2D variant | Median ms / 10,000 pages | Median bytes/page |
| --- | ---: | ---: |
| Fresh raster | 1936.423 | 775064.31 |
| Reused and cleared raster | 941.729 | 54235.84 |

Elapsed time decreased 51.37%, allocation decreased 93.00%.
The regression test compares ARGB pixels across a line-bearing page,
an empty page of equal dimensions and a differently sized empty page.
All CI workflows passed. The experiment is test-only; production
integration must define buffer ownership and synchronous consumption.
