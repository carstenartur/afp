import pathlib, re, xml.etree.ElementTree as ET
root = pathlib.Path("target/interoperability")
pages = ET.parse(root / "reference-structured.xml").findall(".//page")
actual = {}
for line in (root / "liberation.log").read_text().splitlines():
    page = re.search(r"AFP page=(\d+)", line)
    if page:
        current = int(page.group(1))
        actual[current] = []
    mark = re.search(r"AFP text x=([\d.]+) y=([\d.]+) size=([\d.]+) value=(.*)", line)
    if mark:
        actual[current].append(mark.groups())
assert len(pages) == len(actual) == 2
for index, page in enumerate(pages, 1):
    words = []
    for line in page.findall(".//line"):
        word = ""
        origin = None
        for char in line.findall(".//char"):
            c = char.attrib["c"]
            if c.isspace():
                if word:
                    words.append((word, origin))
                word, origin = "", None
            else:
                if not word:
                    origin = float(char.attrib["y"])
                word += c
        if word:
            words.append((word, origin))
    assert [w[0] for w in words] == [m[3] for m in actual[index]], "MuPDF word sequence mismatch"
    errors = [abs(float(m[1]) - w[1]) for m, w in zip(actual[index], words)]
    print(f"Page {index}: maximum baseline error={max(errors):.3f} pt")
    assert max(errors) <= 1.0, "Baseline error exceeds 1 pt"
