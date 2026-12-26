"""Use the packed consumer modules, including on native Safari."""
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from threading import Thread
import os
import shutil
import sys
import re

root = Path('target/consumer')
shutil.copyfile('tools/teavm/compat.mjs',root/'compat.mjs')
(root/'compat.html').write_text((root/'index.html').read_text().replace('viewer.mjs','compat.mjs'))
engine = sys.argv[1]
with ThreadingHTTPServer(('127.0.0.1',0),partial(SimpleHTTPRequestHandler,directory=str(root))) as server:
    Thread(target=server.serve_forever,daemon=True).start()
    url = f'http://127.0.0.1:{server.server_port}/compat.html'
    if engine=='safari':
        from selenium import webdriver
        from selenium.webdriver.support.ui import WebDriverWait
        with webdriver.Safari() as browser:
            print(browser.capabilities['browserVersion'])
            browser.get(url)
            WebDriverWait(browser,60).until(lambda b:b.title.startswith(('passed','failed')))
            assert browser.title=='passed', browser.title
    else:
        from playwright.sync_api import sync_playwright, expect
        with sync_playwright() as pw:
            exe = (os.getenv('CHROME_BIN') or shutil.which('google-chrome')) if engine=='chromium' else None
            browser = getattr(pw,engine).launch(executable_path=exe)
            print(engine,browser.version)
            tab = browser.new_page()
            tab.on('pageerror',lambda error:print(error))
            tab.goto(url)
            expect(tab).to_have_title(re.compile("^(passed|failed)"),timeout=60000)
            assert tab.title()=='passed', tab.title()
            if engine=='chromium':
                for kind,svg in tab.evaluate('printResults').items():
                    Path('target/print-'+kind+'.svg').write_text(svg)
            browser.close()
    server.shutdown()
