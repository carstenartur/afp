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

## Controlled comparison result

[Successful ABBA workflow](https://github.com/carstenartur/afp/actions/runs/51841036688)
compared baseline 2569844a11c60330d633e4d5cc4e9d0248e7d661 against
the optimized revision 5e11f9ed6d7ece8c5f5fd29fbc9a4e3597805216.

| Metric | Baseline | Optimized |
| --- | ---: | ---: |
| Measured passes | 20 | 20 |
| Median ms per million pages | 307.683 | 290.925 |
| Minimum ms | 299.353 | 285.745 |
| Maximum ms | 324.047 | 302.452 |
| Median allocated bytes/page | 1480.00 | 1400.00 |

Observed median elapsed time decreased 5.45%, equivalent to a 5.76%
increase in throughput. Allocation decreased 5.41% (80 bytes/page).
These results concern synthetic empty pages on one hosted runner, not
production AFP workloads or rendering. Independent repeated runner
sessions and richer workloads are needed before generalizing.

## JFR-guided optimization comparison

[Controlled comparison](https://github.com/carstenartur/afp/actions/runs/51842242065)
at optimized revision 3586531d9775c56683d06fcd17033122842a17d8.
The structural baseline is 2569844a11c60330d633e4d5cc4e9d0248e7d661;
the mixed baseline is 26cc86a54f43cc972c2d6825d2086949f8f6f542.
Each profile compares 20 measured passes per variant on its own runner.

| Profile | Baseline median ms | Optimized median ms | Baseline bytes/page | Optimized bytes/page |
| --- | ---: | ---: | ---: | ---: |
| Structure (1 million pages) | 251.474 | 222.542 | 1464.17 | 1208.00 |
| Mixed (100,000 pages, 40 lines and one 8x2 image per page) | 1418.472 | 1196.646 | 60616.03 | 44920.03 |

Median elapsed time decreased 11.50% and 15.64%, respectively.
Allocation decreased 17.50% and 25.89%. Baselines differ by profile,
so these are not additive improvements or a comparison between profiles.
Regular CI, all 16 load scenarios and JFR profiling also passed for
the optimized revision. Results do not establish production rendering
performance or AFP specification conformance.
