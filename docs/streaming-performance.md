# AFP streaming performance

## Scope

These workloads measure the initial MO:DCA page reader with synthetic empty
pages, a synchronous counting receiver and a generated input stream holding
one encoded page. They do not measure text/image rendering, disk I/O or full
AFP conformance.

## Historical CI observations

All four workloads completed with a 128 MiB Java heap limit. Allocation is
measured on the parsing thread, not across the entire process.

| Pages | Baseline bytes/page | Copy-on-write bytes/page | Reduced descriptor copies bytes/page |
| ---: | ---: | ---: | ---: |
| 1,000 | 3144.55 | 3096.62 | 3063.52 |
| 10,000 | 1819.29 | 1771.31 | 1739.56 |
| 100,000 | 1588.82 | 1534.12 | 1510.38 |
| 1,000,000 | 1458.89 | 1411.40 | 1379.51 |

Evidence:
- [Baseline](https://github.com/carstenartur/afp/actions/runs/51840480532)
- [Copy-on-write](https://github.com/carstenartur/afp/actions/runs/51840587783)
- [Reduced descriptor copies](https://github.com/carstenartur/afp/actions/runs/51840764264)

The observed million-page durations were 607.357, 758.732 and 470.339 ms.
These runs used separate hosted runners and are not a controlled speedup
measurement. Heap snapshots are not process RSS or simultaneous peak heap.

## Controlled comparison

The Streaming comparison workflow checks out the pre-optimization baseline
and uses the same measurement harness for both revisions on one runner.
It executes baseline/optimized/optimized/baseline in separate JVMs, with
five warmups and ten measured million-page passes per invocation. It reports
median, minimum and maximum durations and median allocation per page.
Raw logs are retained as workflow artifacts.

Do not claim a throughput improvement until this comparison is evaluated.
Future workloads should cover text, raster images, resource mapping and
real documents; rendering should be measured separately from parsing.
