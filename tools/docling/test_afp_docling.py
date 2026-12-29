# SPDX-License-Identifier: MIT
import base64
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

from afp_docling import CoordOrigin, DoclingDocument, _document, _font_map, convert, main


def field(code, data=b""):
    return b"\x5a" + (8 + len(data)).to_bytes(2, "big") + bytes.fromhex(code) + bytes(3) + data


def page(title, rotated=False, picture=False, font=None):
    # 300 dpi, US Letter, TRN starting at inline 150 and baseline 300.
    descriptor = bytes.fromhex("0000 0bb8 0bb8 0009f6 000ce4 000000")
    result = field("d3a8af") + field("d3a8c9")
    if font:
        name, encoding = font
        mapping = bytes.fromhex("0012 0c028400") + name.ljust(8).encode("cp037") + bytes.fromhex("04240502")
        result += field("d3ab8a", mapping)
    result += field("d3a6af", descriptor) + field("d3a9c9")
    if title:
        text = title.encode(encoding if font else "cp500")
        orientation = bytes.fromhex("06f7 2d00 5a00") if rotated else b""
        controls = b"\x2b\xd3" + orientation + bytes.fromhex("04c70096 04d3012c")
        if font:
            controls += bytes.fromhex("03f102")
        controls += bytes([len(text) + 2, 0xda]) + text
        result += field("d3a89b") + field("d3ee9b", controls[:-1])
        result += field("d3ee9b", controls[-1:]) + field("d3a99b")
    if picture:
        # Two uncompressed RGB pixels.
        image = bytes.fromhex("70009101ff94090002d002d00002000195020301960118"
                              "9b080001000000080808fe920006ff00000000ff93007100")
        result += field("d3a8fb") + field("d3eefb", image) + field("d3a9fb")
    return result + field("d3a9af")


class AdapterTest(unittest.TestCase):
    def test_afp_to_docling_json(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "sample file.afp"
            path.write_bytes(field("d3a8a8") + page("Grüße", picture=True) + page("")
                             + page("ABC", rotated=True) + field("d3a9a8"))
            result = convert(path, charset="IBM500")
        doc = DoclingDocument.model_validate_json(result.model_dump_json(exclude_none=True))
        self.assertEqual(list(doc.pages), [1, 2, 3])
        self.assertAlmostEqual(doc.pages[1].size.width, 612)
        self.assertAlmostEqual(doc.pages[1].size.height, 792)
        self.assertEqual([item.text for item in doc.texts], ["Grüße", "ABC"])
        first, last = (item.prov[0] for item in doc.texts)
        self.assertEqual(first.charspan, (0, 5))
        self.assertEqual(first.bbox.coord_origin, CoordOrigin.TOPLEFT)
        self.assertAlmostEqual(first.bbox.l, 36)
        self.assertEqual([first.page_no, last.page_no], [1, 3])
        self.assertAlmostEqual(last.bbox.l, 538)
        self.assertAlmostEqual(last.bbox.r, 548)
        self.assertAlmostEqual(last.bbox.t, 36)
        self.assertAlmostEqual(last.bbox.b, 54)
        self.assertEqual(len(doc.pictures), 1)
        self.assertEqual(doc.pictures[0].prov[0].page_no, 1)
        self.assertEqual(len(doc.body.children), 3)

    def test_repeated_named_charsets(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "named.afp"
            output = path.with_suffix(".json")
            path.write_bytes(field("d3a8a8") + page("中文", font=("TESTCJK", "big5"))
                             + page("Grüße", font=("TESTLAT", "latin1")) + field("d3a9a8"))
            with patch("sys.argv", ["afp_docling.py", str(path), str(output), "--charset", "IBM500",
                                   "--font", "TESTCJK=Big5", "--font", "TESTLAT=ISO-8859-1"]):
                main()
            doc = DoclingDocument.model_validate_json(output.read_bytes())
        self.assertEqual([item.text for item in doc.texts], ["中文", "Grüße"])
        self.assertEqual(doc.texts[0].prov[0].charspan, (0, 2))

    def test_invalid_named_charsets(self):
        for specs in ([""], ["NOSEP"], ["=Big5"], ["FONT="], ["FONT=A=B"], ["F=A", "F=B"]):
            with self.subTest(specs=specs), self.assertRaises(ValueError):
                _font_map(specs)

    def test_truncated_record_fails_conversion(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "truncated.afp"
            path.write_bytes(field("d3a8a8") + page("Complete") + field("d3a9a8")[:-2])
            with self.assertRaises(subprocess.CalledProcessError):
                convert(path, charset="IBM500")

    def test_unicode_span_and_record_boundaries(self):
        value = "a\tb\n\U0001f600"
        payload = base64.b64encode(value.encode()).decode()
        doc = _document("sample", ["P 100 200", f"T 1 2 3 4 {payload}"])
        self.assertEqual(doc.texts[0].text, value)
        self.assertEqual(doc.texts[0].prov[0].charspan, (0, 5))

    def test_invalid_bridge_data(self):
        for records in (["I 1 2 3 4"], ["P 1 nan"], ["P 1 2", "I 2 1 0 1"],
                        ["P 1 2", "T 1 1 2 2 !!"], ["P 1 2", "unknown"]):
            with self.subTest(records=records), self.assertRaises(ValueError):
                _document("sample", records)
