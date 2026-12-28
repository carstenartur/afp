"""Private, in-memory pixel comparisons. No page images in logs or artifacts."""
from base64 import b64decode
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from io import BytesIO
import os
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
from threading import Thread

from PIL import Image
from external_icc import RENDER, encode, selenium_render, wrap

root = Path(os.environ["RUNNER_TEMP"]) / "icc-inputs"
bim = root / "bim.afp"
source = encode(wrap(bim.read_bytes()))
profiles = ["default_cmyk", "ps_cmyk"]
references = {}
safari = {}


def prepare(folder):
    subprocess.run(["javac", "--release", "21", "-sourcepath",
                    "src/main/java:document-core/src/main/java", "-d", folder,
                    "tools/teavm/IccGrid.java", "tools/teavm/IccReference.java"], check=True)
    for name in profiles:
        out = folder / name
        subprocess.run(["java", "-cp", folder, "io.github.carstenartur.afp.IccReference",
                        root / (name + ".icc"), out, bim], check=True)
        references[name] = (out / "image0.rgb").read_bytes()
        assert len(references[name]) == 711 * 497 * 3
    assert references[profiles[0]] != references[profiles[1]]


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
                assert im.size == (711, 497)
                assert im.convert("RGBA").getchannel("A").getextrema() == (255, 255)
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
            assert mean < 0.1 and maximum <= 3
    assert safari[profiles[0]] != safari[profiles[1]]


with TemporaryDirectory() as work, ThreadingHTTPServer(
        ("127.0.0.1", 0), partial(SimpleHTTPRequestHandler, directory="target/consumer")) as server:
    prepare(Path(work))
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
