"""Private, in-memory pixel comparisons. No page images in logs or artifacts."""
from base64 import b64decode
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from io import BytesIO
import os
from pathlib import Path
import subprocess
from core_classpath import portable, with_portable
import sys
from tempfile import TemporaryDirectory
from threading import Thread

from PIL import Image
from external_icc import RENDER, encode, selenium_render, wrap

root = Path(os.environ["ICC_INPUTS"])
bim = root / "bim.afp"
source = encode(wrap(bim.read_bytes()))
profiles = ["default_cmyk", "ps_cmyk"]
references = {}
safari = {}
results = []


def require(condition, message):
    if not condition:
        raise AssertionError(message)


def summary(line):
    if os.getenv("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as out:
            print(line, file=out)


def prepare(folder):
    subprocess.run(["javac", "--release", "21", "-sourcepath",
                    "src/main/java", '-cp', portable(), "-d", folder,
                    "tools/teavm/IccGrid.java", "tools/teavm/IccReference.java"], check=True)
    for name in profiles:
        out = folder / name
        subprocess.run(["java", "-cp", with_portable(folder), "io.github.carstenartur.afp.IccReference",
                        root / (name + ".icc"), out, bim], check=True)
        references[name] = (out / "image0.rgb").read_bytes()
        require(len(references[name]) == 711 * 497 * 3, "Unexpected JVM raster size")
    require(references[profiles[0]] != references[profiles[1]], "JVM profiles produced identical output")


def check(engine, version, render):
    print("BROWSER", engine, version, flush=True)
    for name in profiles:
        profile = encode((root / (name + ".icc")).read_bytes())
        expected = references[name]
        for runtime in ["js", "wasm"]:
            url = render([source, profile, runtime])
            if not isinstance(url, str) or not url.startswith("data:image/png;base64,"):
                raise RuntimeError(f"Missing PNG for {engine} {name} {runtime}")
            with Image.open(BytesIO(b64decode(url.split(",", 1)[1], validate=True))) as im:
                require(im.size == (711, 497), "Unexpected browser raster size")
                require(im.convert("RGBA").getchannel("A").getextrema() == (255, 255), "Unexpected alpha")
                actual = im.convert("RGB").tobytes()
            delta = bytes(abs(a-b) for a,b in zip(actual, expected, strict=True))
            same = delta.count(0)
            mean = sum(delta)/len(delta)
            maximum = max(delta)
            if engine == "safari" and runtime == "js":
                safari[name] = actual
            other = sum(a != b for a,b in zip(actual, safari[name], strict=True))
            print(f"RESULT {engine} {runtime} {name} pixels={len(actual)//3} "
                  f"mean={mean:.10f} max={maximum} equalChannels={same}/{len(delta)} "
                  f"channelsDifferentFromSafariJS={other}", flush=True)
            summary(f"| {engine} {version} | {runtime} | {name}.icc | {mean:.10f} | {maximum} | "
                    f"{same}/{len(delta)} | {other} |")
            results.append(mean < 0.1 and maximum <= 3 and other == 0)
    require(safari[profiles[0]] != safari[profiles[1]], "Safari profiles produced identical output")


with TemporaryDirectory() as work, ThreadingHTTPServer(
        ("127.0.0.1", 0), partial(SimpleHTTPRequestHandler, directory="target/consumer")) as server:
    prepare(Path(work))
    summary("## CMYK to sRGB regression against Java 25")
    summary("")
    summary("| Browser | Runtime | Profile | Mean absolute error | Max | Exact JVM channels | Differences vs Safari JS |")
    summary("| --- | --- | --- | ---: | ---: | ---: | ---: |")
    Thread(target=server.serve_forever, daemon=True).start()
    url = f"http://127.0.0.1:{server.server_port}/index.html"
    from selenium import webdriver
    with webdriver.Safari() as browser:
        browser.get(url)
        check("safari", browser.capabilities["browserVersion"],
              lambda args: selenium_render(browser, args))

    subprocess.run([sys.executable, "-m", "playwright", "install", "firefox", "chromium",
                    "--only-shell"], check=True)
    from playwright.sync_api import sync_playwright
    with sync_playwright() as pw:
        for engine in ["firefox", "chromium"]:
            browser = getattr(pw, engine).launch()
            try:
                tab = browser.new_page()
                tab.goto(url)
                check(engine, browser.version, lambda args: tab.evaluate(RENDER, args))
            finally:
                browser.close()
    server.shutdown()
    require(len(results) == 12 and all(results), "ICC regression failed. Check the comparison table.")
