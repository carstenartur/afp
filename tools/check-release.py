# SPDX-License-Identifier: MIT
"""Compare the release artifacts with one checkout, offline and without extracting them."""
import argparse
import json
from pathlib import Path
import re
import tarfile
import xml.etree.ElementTree as ET
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]


def require(condition, message):
    if not condition:
        raise SystemExit(f"Release check failed for {message}")


def verify(version, assets):
    require(re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+-alpha\.[0-9]+", version), "alpha version")
    pom = (ROOT / "pom.xml").read_bytes()
    require(ET.fromstring(pom).findtext("{*}version") == version, "root POM version")
    require((assets / f"afp-{version}.pom").read_bytes() == pom, "release POM")
    copyright_text = (ROOT / "LICENSE").read_bytes()
    require(f"version: {version}" in (ROOT / "CITATION.cff").read_text().splitlines(), "citation")
    notes = ROOT / f"docs/releases/{version}.md"
    require(notes.read_text(encoding="utf-8").splitlines()[0] == f"# AFP for Java {version}", "notes")
    with ZipFile(assets / f"afp-{version}.jar") as jar:
        require(jar.read("META-INF/LICENSE") == copyright_text, "JAR license")
        require(jar.read("META-INF/maven/io.github.carstenartur/afp/pom.xml") == pom, "JAR POM")
        require(jar.read("META-INF/services/io.github.carstenartur.afp.render.DocumentReaderProvider").strip(),
                "reader service")
        require(not any(n.lower().endswith((".icc", ".icm", ".afp", ".ttf", ".otf", ".ttc", ".pfb"))
                        for n in jar.namelist()), "unexpected data in JAR")

    source = ROOT / "tools/teavm/npm"
    package = json.loads((source / "package.json").read_bytes())
    require(package["name"] == "@carstenhammer/afp" and package["version"] == version, "npm version")
    files = set(package["files"]) - {"licenses"}
    files.update({"LICENSE", "README.md", "package.json", "licenses/FreeType.txt",
                  "licenses/LittleCMS.txt", "licenses/ANTLR.txt", "licenses/Apache-2.0.txt",
                  "licenses/Unicode.txt"})
    extras = {"demo.html", "demo.mjs", "index.html", "viewer.mjs", "inspector.mjs", "validator.mjs", "fields.mjs", "outline.mjs", "outline-worker.mjs", "outline-model.mjs", "text-search.mjs", "compare.mjs", "extract.mjs", "nop-profile.mjs", "start_demo.py"}
    extras.update(f"samples/{name}.{ext}" for name in ("stadt", "meer", "reise") for ext in ("afp", "png"))
    extras.update({"demo.css", "samples/muster.zip", "samples/muster.png"})
    with tarfile.open(assets / f"carstenhammer-afp-{version}.tgz", "r:gz") as archive, \
            ZipFile(assets / f"afp-demo-{version}.zip") as demo:
        members = archive.getmembers()
        require(all(m.isfile() for m in members) and
                sorted(m.name for m in members) == sorted("package/" + n for n in files), "npm inventory")
        require(sorted(n.filename for n in demo.infolist() if not n.is_dir()) == sorted(files | extras),
                "demo inventory")
        for name in sorted(files):
            data = archive.extractfile("package/" + name).read()
            require(data and data == demo.read(name), f"npm and demo file {name}")
            if name == "LICENSE":
                require(data == copyright_text, "browser license")
            elif (source / name).is_file():
                require(data == (source / name).read_bytes(), f"checkout file {name}")
    print(f"Verified AFP {version} JAR, POM, npm package and demo with {len(files)} shared files")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("version")
    parser.add_argument("assets", type=Path)
    args = parser.parse_args()
    verify(args.version, args.assets)
