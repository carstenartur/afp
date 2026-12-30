"""Use the packed consumer modules, including on native Safari."""
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from threading import Thread
import os
import re
import shutil
import sys
from check_ppml import check_ppml, sample as ppml_sample
from check_contents import check_contents, check_safari_contents
from external_icc import RENDER, check_external, selenium_render

def check_native(browser):
    # Safari automation can deny canvas extraction. Capture what the browser
    # actually displays and independently check the alpha in the print file.
    from base64 import b64decode
    from io import BytesIO
    from xml.etree import ElementTree
    from PIL import Image
    icc = browser.execute_script('return window.iccResult')
    url = browser.execute_script('return window.iccPng')
    pixel = Image.open(BytesIO(b64decode(url.split(',')[1]))).convert('RGBA').getpixel((10,10))
    print('ICC', icc, pixel)
    assert pixel[3] == 255 and all(abs(a-b) <= 3 for a,b in zip(pixel,icc['rgb'])), pixel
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


def check_demo(tab, url, engine):
    from playwright.sync_api import expect
    requests = []
    tab.on('request',lambda r:requests.append((r.method,r.url)))
    tab.goto(url)
    status = tab.locator('output')
    expect(status).to_have_text('Seite 1 von 2',timeout=30000)
    expect(tab.locator('#paper image')).to_have_count(1)
    tab.locator('#next').click()
    expect(status).to_have_text('Seite 2 von 2')
    tab.locator('[data-id=stadt]').click()
    expect(status).to_have_text('Seite 1 von 1')
    expect(tab.locator('#paper')).to_contain_text('STADTMUSEUM')
    tab.locator('[data-id=meer]').click()
    expect(status).to_have_text('Seite 1 von 1000')
    tab.locator('#number').fill('1000')
    tab.locator('#number').press('Enter')
    expect(status).to_have_text('Seite 1000 von 1000')
    expect(tab.locator('#paper svg')).to_have_count(1)
    expect(tab.locator('#paper')).to_contain_text('1000 / 1000')
    tab.locator('#plus').click()
    expect(tab.locator('#fit')).to_have_text('125 %')
    tab.set_viewport_size(dict(width=390,height=844))
    tab.locator('#fit').click()
    assert tab.evaluate('document.documentElement.scrollWidth <= innerWidth')
    if engine=='chromium':
        with tab.expect_download() as download:
            tab.locator('#save').click()
        assert '1000 / 1000' in download.value.path().read_text()
    tab.locator('[data-id=muster]').click()
    expect(status).to_have_text('Seite 1 von 3')
    expect(tab.locator('#sample')).to_have_attribute('href','samples/muster.zip')
    expect(tab.locator('#save')).to_be_hidden()
    expect(tab.locator('#paper image')).to_have_count(2)
    tab.locator('#recipient').select_option(index=1)
    expect(status).to_have_text('Seite 3 von 3')
    tab.locator('#prev').click()
    expect(status).to_have_text('Seite 2 von 3')
    expect(tab.locator('#recipient')).to_have_value('1')
    assert tab.evaluate('document.documentElement.scrollWidth <= innerWidth')
    local = tab.locator('[type=file]')
    local.set_input_files(root/'samples/muster.zip')
    expect(status).to_have_text('Seite 1 von 3')
    expect(tab.locator('#sample')).to_be_hidden()
    local.set_input_files(dict(name='private.afp',mimeType='application/octet-stream',buffer=b'bad'))
    expect(status).to_contain_text('Öffnen fehlgeschlagen')
    local.set_input_files(dict(name='private.afp',mimeType='application/octet-stream',
                               buffer=(root/'samples/reise.afp').read_bytes()))
    expect(status).to_have_text('Seite 1 von 2')
    expect(tab.locator('#sample')).to_be_hidden()
    expect(tab.locator('#recipients')).to_be_hidden()
    expect(tab.locator('#save')).to_be_enabled()
    tab.locator('#close').click()
    expect(tab.locator('#paper svg')).to_have_count(0)
    assert all(method=='GET' and 'private.afp' not in path for method,path in requests)


root = Path('target/consumer')
(root/'sample.zip').write_bytes(ppml_sample()[2])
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
            check_external(lambda args: selenium_render(browser,args))
            check_safari_contents(browser,url.replace('compat.html','index.html'))
            browser.get(url.replace('compat.html','demo.html'))
            WebDriverWait(browser,30).until(lambda b:b.find_element('css selector','output').text=='Seite 1 von 2')
            browser.find_element('id','next').click()
            WebDriverWait(browser,30).until(lambda b:b.find_element('css selector','output').text=='Seite 2 von 2')
    else:
        from playwright.sync_api import expect, sync_playwright
        with sync_playwright() as pw:
            exe = (os.getenv('CHROME_BIN') or shutil.which('google-chrome')) if engine=='chromium' else None
            browser = getattr(pw,engine).launch(executable_path=exe)
            print(engine, browser.version, flush=True)
            tab = browser.new_page()
            tab.on('crash', lambda page: print(engine, 'page crashed', flush=True))
            tab.on('pageerror', lambda error: print(error, flush=True))
            tab.on('console', lambda message: print(message.text, flush=True)
                   if message.text.startswith('AFP check ') else None)
            tab.goto(url)
            # Playwright 1.51 evaluates wait_for_function in the page. The viewer
            # deliberately disallows unsafe-eval. Observe the title from the driver.
            expect(tab).to_have_title(re.compile(r'^(passed|failed)'), timeout=60000)
            assert tab.title()=='passed', tab.title()
            print('ICC', tab.evaluate('iccResult'))
            check_external(lambda args: tab.evaluate(RENDER,args))
            if engine=='chromium':
                for kind,svg in tab.evaluate('printResults').items():
                    Path('target/print-'+kind+'.svg').write_text(svg)
            check_demo(tab,url.replace('compat.html','demo.html'),engine)
            check_contents(tab,url.replace('compat.html','index.html'))
            check_ppml(tab,url.replace('compat.html','index.html'))
            browser.close()
    server.shutdown()
