"""Run with the same two single-page inputs and batch sizes as GocaTiming.java."""
from pathlib import Path
from statistics import median
import sys
from time import perf_counter_ns

from readafp.parser import iter_fields
from readafp.ptoca import extract_pages
from readafp.render import page_to_svg

inputs = [Path(file).read_bytes() for file in sys.argv[1:]]
if len(inputs) != 2:
    raise ValueError('Expected two GOCA examples')
times = []
chars = 0
for batch in range(-5, 9):
    start = perf_counter_ns()
    for _ in range(100):
        for data in inputs:
            page, = extract_pages(list(iter_fields(data)))
            chars += len(page_to_svg(page))
    if batch >= 0:
        times.append(perf_counter_ns() - start)
print('readAFP median us/page', median(times)/200000, 'total chars', chars)
