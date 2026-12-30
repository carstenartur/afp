"""Exercise the staged or live Pages entry point with touch input."""
from pathlib import Path
from playwright.sync_api import sync_playwright, expect
import os
import sys
import time

url = sys.argv[1]
with sync_playwright() as pw:
    browser = (pw.chromium.launch(executable_path=os.environ['CHROME_BIN'])
               if 'CHROME_BIN' in os.environ else pw.webkit.launch())
    for name in ['iPad Mini','iPad Pro 11 landscape']:
        print(name,url,flush=True)
        page = browser.new_page(**pw.devices[name])
        for attempt in range(10):
            response = page.goto(url)
            if response.ok:
                break
            time.sleep(4)
        assert response.ok, response.status
        status = page.locator('output')
        expect(status).to_have_text('Seite 1 von 2',timeout=30000)
        expect(page.locator('#paper')).to_contain_text('HANNOVER HBF')
        assert page.evaluate('document.documentElement.scrollWidth <= innerWidth')
        page.locator('#next').tap()
        expect(status).to_have_text('Seite 2 von 2')
        page.locator('#plus').tap()
        expect(page.locator('#fit')).to_have_text('125 %')
        page.locator('#fit').tap()
        page.locator('[data-id=meer]').tap()
        expect(status).to_have_text('Seite 1 von 1000',timeout=30000)
        page.locator('#number').fill('1000')
        page.locator('#number').press('Enter')
        expect(page.locator('#paper')).to_contain_text('1000 / 1000')
        page.locator('[type=file]').set_input_files(Path('target/viewer/samples/stadt.afp'))
        expect(page.locator('#paper')).to_contain_text('STADTMUSEUM',timeout=15000)
        page.locator('#close').tap()
        expect(page.locator('#paper svg')).to_have_count(0)
        page.locator('footer a').first.tap()
        expect(page.locator('h1')).to_have_text('AFP & PPML · Local preview')
        page.locator('a[lang=de]').tap()
        expect(status).to_have_text('Seite 1 von 2',timeout=30000)
        page.close()
    browser.close()
