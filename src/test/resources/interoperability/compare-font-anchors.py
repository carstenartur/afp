import pathlib, re, sys, xml.etree.ElementTree as ET
variant = sys.argv[1]
print(f'Font experiment: {variant}')
root = pathlib.Path("target/interoperability")
pdf = ET.parse(root / "reference-text.html")
pages = pdf.findall(".//{*}page")
anchors = {}
all_marks = {}
current = None
for line in (root / (variant + ".log")).read_text().splitlines():
    page = re.search(r"AFP page=(\d+)", line)
    if page:
        current = int(page.group(1))
    mark = re.search(r"AFP text x=([\d.]+) y=([\d.]+) size=([\d.]+) value=(.*)", line)
    if mark and current is not None:
        all_marks.setdefault(current, []).append(mark.groups())
        anchors.setdefault(current, mark.groups())
assert len(pages) == len(anchors) == 2, "Missing reference or AFP anchors"
for index, page in enumerate(pages, 1):
    word = page.find(".//{*}word")
    x, y, size, value = anchors[index]
    assert value.split()[0] == word.text, "First word mismatch"
    dx = float(x) - float(word.attrib["xMin"])
    dy = float(y) - float(word.attrib["yMax"])
    print(f"Page {index}: horizontal delta={dx:.3f} pt; baseline minus PDF word bottom={dy:.3f} pt")
    assert abs(dx) <= 1.0, "Horizontal anchor differs by more than 1 pt"
    words = page.findall(".//{*}word")
    marks = all_marks[index]
    assert [m[3] for m in marks] == [w.text for w in words], "Word sequence mismatch"
    deltas = []
    baseline_offsets = []
    for mark, word in zip(marks, words):
        delta = float(mark[0]) - float(word.attrib["xMin"])
        deltas.append(delta)
        baseline_offsets.append(float(mark[1]) - float(word.attrib['yMax']))
        print(f"Page {index} word {word.text!r}: horizontal delta={delta:.3f} pt")
    print(f"Page {index}: words={len(words)} max_abs_dx={max(map(abs, deltas)):.3f} pt")
    print(f"Page {index}: baseline-minus-word-bottom range={min(baseline_offsets):.3f}..{max(baseline_offsets):.3f} pt")
    if variant == "liberation":
        assert max(map(abs, deltas)) <= 1.0, "Liberation word placement exceeds 1 pt"
