# SPDX-License-Identifier: MIT
import base64
from io import BytesIO
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

from PIL import Image

from afp_docling import CoordOrigin, DoclingDocument, _document, _font_map, convert, export_page_markdown, main


def field(code, data=b""):
    return b"\x5a" + (8 + len(data)).to_bytes(2, "big") + bytes.fromhex(code) + bytes(3) + data


def page(title, rotated=False, picture=False, font=None, runs=()):
    # 300 dpi, US Letter, TRN starting at inline 150 and baseline 300.
    descriptor = bytes.fromhex("0000 0bb8 0bb8 0009f6 000ce4 000000")
    result = field("d3a8af") + field("d3a8c9")
    if font:
        name, encoding = font
        mapping = bytes.fromhex("0012 0c028400") + name.ljust(8).encode("cp037") + bytes.fromhex("04240502")
        result += field("d3ab8a", mapping)
    result += field("d3a6af", descriptor) + field("d3a9c9")
    for x, y, value in ([(150, 300, title)] if title else []) + list(runs):
        text = value.encode(encoding if font else "cp500")
        orientation = bytes.fromhex("06f7 2d00 5a00") if rotated else b""
        controls = b"\x2b\xd3" + orientation + bytes.fromhex("04c7") + x.to_bytes(2, "big")
        controls += bytes.fromhex("04d3") + y.to_bytes(2, "big")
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
        self.assertIsNone(doc.pictures[0].image)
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


def run(x, y, value, kind="T"):
    payload = base64.b64encode(value.encode()).decode()
    return f"{kind} {x} {y} {x + len(value) * 6} {y + 10} {payload}"


class LayoutTest(unittest.TestCase):
    def test_cli_table_and_image_round_trip(self):
        # Four independently positioned TRNs in reverse paint order.
        runs = [(900, 400, "42"), (150, 400, "B"), (900, 300, "Qty"), (150, 300, "Item")]
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "data.afp"
            output = path.with_suffix(".json")
            path.write_bytes(field("d3a8a8") + page("", picture=True, runs=runs)
                             + page("") + field("d3a9a8"))
            with patch("sys.argv", ["afp_docling.py", str(path), str(output), "--charset", "IBM500",
                                   "--detect-tables", "--embed-images", "--reading-order", "rows"]):
                main()
            doc = DoclingDocument.model_validate_json(output.read_bytes())
        self.assertEqual(list(doc.pages), [1, 2])
        self.assertEqual(len(doc.tables), 1)
        self.assertEqual(doc.texts, [])
        table = doc.tables[0]
        self.assertEqual(table.prov[0].page_no, 1)
        self.assertAlmostEqual(table.prov[0].bbox.l, 36)
        self.assertEqual((table.data.num_rows, table.data.num_cols), (2, 2))
        self.assertEqual([[cell.text for cell in row] for row in table.data.grid],
                         [["Item", "Qty"], ["B", "42"]])
        self.assertAlmostEqual(table.data.grid[1][1].bbox.l, 216)
        self.assertAlmostEqual(table.data.grid[1][1].bbox.t, 88)
        image = doc.pictures[0].image
        self.assertEqual(image.mimetype, "image/png")
        pixels = image.pil_image.convert("RGBA")
        self.assertEqual(pixels.size, (2, 1))
        self.assertEqual(pixels.getpixel((0, 0)), (255, 0, 0, 255))
        self.assertEqual(pixels.getpixel((1, 0)), (0, 0, 255, 255))

    def test_embedded_jpeg_and_invalid_payload(self):
        buf = BytesIO()
        Image.new("RGB", (4, 2), "red").save(buf, "JPEG")
        payload = base64.b64encode(buf.getvalue()).decode()
        doc = _document("sample", ["P 100 200", f"I 1 1 3 2 144 {payload}"])
        image = doc.pictures[0].image
        self.assertEqual((image.mimetype, image.dpi, image.pil_image.size), ("image/jpeg", 144, (4, 2)))
        self.assertEqual(str(image.uri).split(",")[1], payload)
        for data in ("!!", "YWJj"):
            with self.subTest(data=data), self.assertRaises(ValueError):
                _document("sample", ["P 100 200", f"I 1 1 3 2 144 {data}"])

    def test_source_rows_and_columns(self):
        records = ["P 300 300", run(155, 40, "R2"), run(10, 40, "L2"), run(155, 19, "R1"),
                   run(10, 20, "L1"), run(10, 1, "Heading spanning both columns"),
                   run(10, 70, "Footnote spanning both columns"), "P 300 300", run(10, 1, "Next")]
        source = _document("sample", records)
        self.assertEqual([item.text for item in source.texts[:4]], ["R2", "L2", "R1", "L1"])
        for order, expected in (("rows", ["L1", "R1", "L2", "R2"]),
                                ("columns", ["L1", "L2", "R1", "R2"])):
            with self.subTest(order=order):
                doc = _document("sample", records, reading_order=order)
                self.assertEqual([item.text for item in doc.texts],
                                 ["Heading spanning both columns", *expected,
                                  "Footnote spanning both columns", "Next"])
                self.assertEqual(doc.tables, [])
        with self.assertRaises(ValueError):
            _document("sample", records, reading_order="unknown")

    def test_indented_sections_are_not_columns(self):
        records = ["P 300 300", run(10, 70, "D"), run(10, 50, "C"),
                   run(155, 30, "B"), run(155, 10, "A")]
        doc = _document("sample", records, reading_order="columns")
        self.assertEqual([item.text for item in doc.texts], list("ABCD"))

    def test_unreliable_grids_preserve_runs(self):
        row = [run(10, 10, "A"), run(40, 10, "B")]
        for rest in ([], [run(10, 30, "C")], [run(10, 30, "C"), run(50, 30, "D")],
                     [run(10, 30, "C", "R"), run(40, 30, "D")],
                     [run(10, 30, "long text"), run(40, 30, "D")],
                     [run(10, 100, "C"), run(40, 100, "D")],
                     ["P 100 200", run(10, 30, "C"), run(40, 30, "D")]):
            with self.subTest(rest=rest):
                records = ["P 100 200", *row, *rest]
                doc = _document("sample", records, detect_tables=True)
                self.assertEqual(doc.tables, [])
                self.assertEqual(len(doc.texts), sum(not rec.startswith("P") for rec in records))

    def test_table_between_text_keeps_body_order(self):
        records = ["P 100 200", run(10, 1, "Intro"), run(40, 34, "D"), run(10, 21, "A"),
                   run(40, 20, "B"), run(11, 34, "C"), run(10, 70, "End")]
        doc = _document("sample", records, detect_tables=True)
        self.assertEqual([child.resolve(doc) for child in doc.body.children],
                         [doc.texts[0], doc.tables[0], doc.texts[1]])
        self.assertEqual([item.text for item in doc.texts], ["Intro", "End"])
        self.assertEqual([cell.text for cell in doc.tables[0].data.table_cells], list("ABCD"))

    def test_right_aligned_amounts(self):
        records = ["P 100 200", run(10, 10, "Apple"), run(64, 10, "5.75"),
                   run(10, 24, "Orange"), run(58, 24, "12.00"), run(10, 38, "Pear"), run(70, 38, "0.5")]
        doc = _document("sample", records, reading_order="rows", detect_tables=True)
        self.assertEqual([row[1].text for row in doc.tables[0].data.grid], ["5.75", "12.00", "0.5"])
        self.assertEqual(doc.texts, [])


class MetadataTest(unittest.TestCase):
    def test_scoped_attributes_are_private_and_opt_in(self):
        # A page index entry, two group tags with one key and one profiled page field.
        iel = field("d3b2a7", bytes.fromhex("0502ca00c1 05028700d7 062d00000012"))
        tle = field("d3a090", bytes.fromhex("05020b00c2 05360000c3"))
        data = (field("d3a8a7") + iel + field("d3a9a7") + field("d3a8a8")
                + field("d3a8ad") + tle + tle)
        note = field("d3eeee", 'OPS|city=Köln;city=München'.encode())
        ticket = page("Ticket")
        data += ticket[:-9] + note + field("d3eeee", b"secret=never-export-this") + ticket[-9:]
        data += field("d3a9ad") + field("d3a9a8")
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "sample.afp"
            path.write_bytes(data)
            profile = path.with_suffix(".properties")
            profile.write_text("name=Ops\nformat=pairs\nsignature=OPS|\nscope=PAGE\n", encoding="utf-8")
            default = convert(path, charset="IBM500")
            self.assertIsNone(default.body.meta)
            with self.assertRaises(ValueError):
                convert(path, charset="IBM500", nop_profile=profile)
            output = path.with_suffix(".json")
            with patch("sys.argv", ["afp_docling.py", str(path), str(output), "--charset", "IBM500",
                                   "--metadata", "--nop-profile", str(profile)]):
                main()
            serialized = output.read_bytes()
            self.assertNotIn(b"never-export-this", serialized)
            doc = DoclingDocument.model_validate_json(serialized)
        self.assertEqual(default.texts, doc.texts)
        self.assertEqual(default.body.children, doc.body.children)
        # Docling normally serializes custom metadata into Markdown. Exclude it
        # on export, including after a JSON round trip, without changing the model.
        self.assertEqual("Ticket", default.export_to_markdown())
        self.assertEqual(default.export_to_markdown(), export_page_markdown(default))
        enriched = doc.model_dump_json()
        self.assertEqual(default.export_to_markdown(), export_page_markdown(doc))
        self.assertEqual(enriched, doc.model_dump_json())
        items = doc.body.meta.afp__metadata
        self.assertEqual([x["source"] for x in items], ["IEL", "TLE", "TLE", "NOP", "NOP"])
        self.assertEqual(items[0]["index"], 1)
        self.assertEqual([m["name"] for m in items], ["A", "B", "B", "city", "city"])
        self.assertEqual([m["value"] for m in items[1:]], ["C", "C", "Köln", "München"])
        self.assertEqual(items[1]["groups"], [1])
        self.assertEqual(items[1]["offset"], data.index(tle))
        self.assertEqual(items[2]["offset"], data.index(tle) + len(tle))
        self.assertEqual(items[-1]["page"], 1)
        self.assertEqual(items[-1]["profile"], "Ops")
        self.assertEqual(items[-1]["offset"], data.index(note))

    def test_no_profile_does_not_guess_at_bytes(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "sample.afp"
            path.write_bytes(field("d3a8a8") + field("d3eeee", b"key=secret") + page("") + field("d3a9a8"))
            doc = convert(path, charset="IBM500", metadata=True)
        self.assertIsNone(doc.body.meta)

    def test_metadata_bridge_rejects_unsolicited_and_untyped_values(self):
        data = base64.b64encode(b'{"name":"n","value":"v","source":"TLE"}').decode()
        with self.assertRaises(ValueError):
            _document("sample", ["M " + data, "P 20 20"])
        for contents in (b"[]", b"{}", b'{"name": null, "source":"NOP"}'):
            with self.subTest(contents=contents), self.assertRaises(ValueError):
                _document("sample", ["M " + base64.b64encode(contents).decode(), "P 20 20"], metadata=True)
