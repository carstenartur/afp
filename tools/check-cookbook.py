#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""Compile and exercise the Java cookbook using only the local build and JDK."""
import csv
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
EXAMPLES = ("CreateLetters", "MakeCookbookJob", "CountFields", "ScanGroups", "SplitRecipients",
            "CompareJobs", "InspectCmyk")


def check(ok, message):
    if not ok:
        raise SystemExit(message)


def verify_parts(directory):
    index = json.loads((directory / "index.json").read_text(encoding="utf-8"))
    with (directory / "index.csv").open(newline="", encoding="utf-8") as file:
        csv_rows = list(csv.DictReader(file))
    check(len(index) == len(csv_rows) == 2, "Expected two recipients in both manifests")
    for group, (first, last) in enumerate(((1, 2), (3, 3)), start=1):
        name = f"part-{group:06d}.pdf"
        pdf = (directory / name).read_bytes()
        count = last - first + 1
        check(pdf.startswith(b"%PDF-") and f"/Count {count} ".encode() in pdf,
              f"Wrong PDF or page count in {name}")
        row = dict(file=name, document=1, group=group, firstPage=first, lastPage=last,
                   sha256=hashlib.sha256(pdf).hexdigest())
        check(index[group - 1] == dict(row, attributes={}), f"Unexpected JSON entry for {name}")
        check(csv_rows[group - 1] == {k: str(v) for k, v in row.items()},
              f"Unexpected CSV entry for {name}")


def run(work):
    classes = ROOT / "target/classes"
    dependencies = ROOT / "target/classpath.txt"
    check(classes.is_dir() and dependencies.is_file(), "Build the runtime classpath first (docs/cookbook.md)")
    cp = os.pathsep.join((str(classes), dependencies.read_text(encoding="utf-8").strip()))
    sources = [ROOT / "examples" / f"{name}.java" for name in EXAMPLES]
    subprocess.run(["javac", "-Xlint:all", "-Werror", "-cp", cp, "-d", work,
                    *sources, ROOT / "tools/AfpNative.java", ROOT / "tools/AfpValidate.java"], check=True, cwd=ROOT)

    def java(name, *args, failure=None):
        result = subprocess.run(
            ["java", "-Djava.awt.headless=true", "-Duser.language=en", "-Duser.country=US",
             "-cp", str(work) + os.pathsep + cp, name, *args],
            cwd=ROOT, capture_output=True, text=True, timeout=60)
        if failure is None:
            check(result.returncode == 0, f"{name} failed\n{result.stderr}")
        else:
            check(result.returncode != 0 and failure in result.stderr,
                  f"{name} should reject this input with {failure}\n{result.stderr}")
        return result.stdout.strip()

    data = work / "fixtures"
    java("MakeCookbookJob", data)
    job = data / "job.afp"
    validation = json.loads(java("AfpValidate", job, "--json"))
    check(validation["valid"] and validation["complete"] and validation["fields"] == 51,
          f"Invalid cookbook job: {validation}")
    counts = dict(row.split() for row in java("CountFields", job).splitlines())
    check(counts.get("D3A8AF") == "3" and counts.get("D3EEEE") == "1"
          and sum(map(int, counts.values())) == 51, "Incorrect physical field counts")
    check(java("ScanGroups", job).splitlines() == [
        "document=1 group=1 pages=1-2 route=true",
        "document=1 group=2 pages=3-3 route=true"], "Unexpected recipients or missing route")

    native = work / "second.afp"
    java("AfpNative", "groups", job, native, "2")
    check(java("ScanGroups", native) == "document=1 group=1 pages=1-1 route=true",
          "Expected only the second recipient")
    check("D3EEEE" not in java("CountFields", native), "Another recipient's private note survived")
    check("pixels=9216" in java("AfpNative", "verify-groups", job, native, "2"),
          "Expected one square inch at 96 dpi")
    java("AfpNative", "verify-groups", data / "darker.afp", native, "2", failure="IOException")
    mixed = work / "mixed.afp"
    java("AfpNative", "merge", mixed, native, job)
    check("D3A8AF 4" in java("CountFields", mixed), "Lost pages while combining jobs")

    letters = work / "letters"
    check(java("CreateLetters", letters) == "Verified one visible change", "Targeted edit was invisible")
    single = letters / "letter-2.afp"
    masked = work / "masked.afp"
    java("AfpNative", "redact", single, masked, "96", "1,0,0,480,120")
    check("D3EE9B" not in java("CountFields", masked) and "D3A090" not in java("CountFields", masked),
          "Unexpected text or tags in a redacted proof")

    parts = work / "parts"
    java("SplitRecipients", job, parts)
    java("SplitRecipients", job, parts, failure="FileAlreadyExistsException")
    verify_parts(parts)
    check(java("CompareJobs", job, job) == "identical=true pages=3/3 changedPairs=0 fields=[]",
          "Self-comparison failed")
    check(java("CompareJobs", job, data / "revision.afp") ==
          "identical=false pages=3/3 changedPairs=0 fields=[STREAM, METADATA]",
          "NOP change should only affect fingerprints")
    changed = java("CompareJobs", job, data / "darker.afp")
    check("changedPairs=1 fields=[STREAM, RESOURCE]" in changed
          and re.search(r"page=3 .*changedPixels=[1-9]", changed), "Expected darker pixels on page 3")
    check(java("InspectCmyk", data / "image.afp").splitlines() == [
        "8x8 first C=64 M=128 Y=32 K=96 alpha=255", "Verified process samples = 64"],
        "Native CMYK sample check failed")
    java("InspectCmyk", job, failure="IOException")
    truncated = data / "truncated.afp"
    truncated.write_bytes(job.read_bytes()[:-1])
    java("CountFields", truncated, failure="EOFException")
    java("SplitRecipients", truncated, work / "invalid", failure="EOFException")
    check(not (work / "invalid").exists(), "Truncated job published output")


if __name__ == "__main__":
    with tempfile.TemporaryDirectory(prefix="afp-cookbook-") as directory:
        run(Path(directory))
    print("Cookbook passed: fields, groups, PDF split, comparisons, native CMYK and failure handling")
