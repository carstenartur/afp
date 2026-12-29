"""Check repository links and extract compilable user guide examples."""
from pathlib import Path
import re
import sys

root = Path(__file__).resolve().parents[1]
for page in [*root.glob("*.md"), *root.glob("docs/**/*.md"),
             root / "tools/docling/README.md", root / "tools/teavm/npm/README.md"]:
    for link in re.findall(r'\]\(([^)]+)\)', page.read_text(encoding="utf-8")):
        if "://" in link or link.startswith("mailto:"):
            continue
        name, _, anchor = link.partition("#")
        target = (page.parent / name).resolve() if name else page
        if not target.is_relative_to(root) or not target.exists():
            sys.exit(f"{page.name}: broken link {link}")
        if anchor and target.suffix == ".md":
            titles = re.findall(r"^#+ (.+)$", target.read_text(encoding="utf-8"), re.M)
            if anchor not in [re.sub(r"[^\w -]", "", t.lower()).replace(" ", "-") for t in titles]:
                sys.exit(f"{page.name}: missing heading {link}")

guide = (root / "docs/user-guide.md").read_text(encoding="utf-8")
blocks = re.findall(r"^```java\n(.*?)^```", guide, re.M | re.S)
if len(blocks) < 2:
    sys.exit("Missing user guide examples")
out = root / "target/doc-examples"
out.mkdir(parents=True, exist_ok=True)
for index, source in enumerate(blocks):
    (out / f"Example{index}.java").write_text(source, encoding="utf-8")
