"""Use the packed consumer modules, including on native Safari."""
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from threading import Thread
import os
import shutil
import sys
import re

def check_native(browser):
    # Safari automation can deny canvas extraction. Capture what the browser
    # actually displays and independently check the alpha in the print file.
    from base64 import b64decode
    from io import BytesIO
    from xml.etree import ElementTree
    from PIL import Image
    results = browser.execute_script('return window.printResults')
    strip = browser.find_element('css selector','body > div')
    shot = Image.open(BytesIO(strip.screenshot_as_png)).convert('RGB')
    print('Safari screenshot',shot.size)
    for i,(kind,x) in enumerate([('linear',14),('radial',21),('nested',5),('sweep',5)]):
        image = ElementTree.fromstring(results[kind]).find('.//{http://www.w3.org/2000/svg}image')
        href = image.attrib['{http://www.w3.org/1999/xlink}href']
        png = Image.open(BytesIO(b64decode(href.split(',')[1]))).convert('RGBA')
        rgba = png.getpixel((x,25))
        print(kind,rgba)
        if kind=='nested':
            assert abs(rgba[3]-128)<5,rgba
        else:
            assert all(abs(a-b)<12 for a,b in zip(rgba,(51,0,204,159))),rgba
        expected = tuple(round(255+(c-255)*rgba[3]/255) for c in rgba[:3])
        for offset in (0,1):
            px = round((2*i+offset+(x+0.5)/29)*shot.width/8)
            rgb = shot.getpixel((px,shot.height//2))
            assert all(abs(a-b)<20 for a,b in zip(rgb,expected)), (kind,offset,rgb,expected)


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
            browser.set_window_size(1180,800)
            browser.get(url+'?native')
            WebDriverWait(browser,60).until(lambda b:b.title.startswith(('passed','failed')))
            assert browser.title=='passed', browser.title
            check_native(browser)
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
