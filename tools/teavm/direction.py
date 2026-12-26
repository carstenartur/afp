"""Generate UAX #9 strong direction intervals from the build host's Unicode data."""
import json
import unicodedata

print('// Unicode', unicodedata.unidata_version, 'bidi classes. See licenses/Unicode.txt.')
ranges = []
last = None
for cp in range(0x110000):
    direction = {'L': 1, 'R': 2, 'AL': 2}.get(unicodedata.bidirectional(chr(cp)), 0)
    if direction != last:
        ranges.append(cp * 4 + direction)
        last = direction
print('export default', json.dumps(ranges, separators=(',', ':')))
