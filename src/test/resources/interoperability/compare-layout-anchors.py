import pathlib, re, xml.etree.ElementTree as ET
root = pathlib.Path("target/interoperability/layout")
pages = ET.parse(root / "reference-text.html").findall(".//{*}page")
assert len(pages) == 2
actual = {}
current = None
for line in (root / "probe.log").read_text().splitlines():
    page = re.search(r"AFP page=(\d+)", line)
    if page:
        current = int(page.group(1))
    mark = re.search(r"AFP text x=([\d.]+) y=([\d.]+) size=([\d.]+) value=(.*)", line)
    if mark and current is not None:
        actual.setdefault(current, []).append(mark.groups())
for index, names in enumerate((("Layout", "Centered", "Right", "Indented", "Item", "Amount", "Example", "42.50"), ("Landscape", "Second")), 1):
    words = pages[index-1].findall(".//{*}word")
    for name in names:
        ref = [w for w in words if w.text == name]
        marks = [m for m in actual[index] if m[3].split() and m[3].split()[0] == name]
        assert len(ref) == len(marks) == 1, (index, name)
        delta = float(marks[0][0]) - float(ref[0].attrib["xMin"])
        print(f"Layout page {index} anchor {name}: dx={delta:.3f} pt")
        assert abs(delta) <= 1.0, (index, name, delta)
