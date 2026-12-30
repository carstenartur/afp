"""Smoke-test search, keyboard navigation, small screens and viewer help on staged Pages."""
# SPDX-License-Identifier: MIT
import os
import sys
from playwright.sync_api import expect, sync_playwright

url = sys.argv[1]
with sync_playwright() as pw:
    browser = pw.chromium.launch(executable_path=os.environ.get('CHROME_BIN'))
    page = browser.new_page(viewport={'width': 1360, 'height': 850})
    errors = []
    page.on('pageerror', lambda error: errors.append(str(error)))
    page.on('console', lambda message: errors.append(message.text) if message.type == 'error' else None)
    page.goto(url + 'docs/')
    page.keyboard.press('/')
    query = page.locator('#query')
    expect(query).to_be_focused()
    query.fill('PDF/X-4')
    hit = page.locator('#matches a[href="production-pdf.html#export-pdfx-4"]')
    expect(hit).to_be_visible()
    query.press('Escape')
    expect(page.locator('#results')).to_be_hidden()
    query.fill('D3EEEE')
    page.locator('#matches a').first.wait_for()
    query.press('ArrowDown')
    expect(page.locator('#matches a').first).to_be_focused()
    page.keyboard.press('Enter')
    expect(page.locator('article :target')).to_be_visible()
    page.set_viewport_size({'width': 375, 'height': 812})
    for guide in ['index', 'compatibility', 'npm', 'cookbook', 'browser-rendering']:
        page.goto(url + 'docs/' + guide + '.html')
        expect(page.locator('.browse')).to_be_visible()
        assert page.evaluate('document.documentElement.scrollWidth <= innerWidth'), guide
    page.locator('.mobile-toc summary').click()
    page.locator('.mobile-toc a[href="#search-page-text"]').click()
    expect(page.locator('article :target')).to_have_text('Search page text')
    page.goto(url + 'viewer.html?sample=meer')
    expect(page.locator('#contents-toggle')).to_be_visible(timeout=30000)
    page.locator('#validation summary').click()
    with page.expect_popup() as popup:
        page.locator('#validation .help').click()
    help_page = popup.value
    expect(help_page.locator('article :target')).to_have_text('Find the byte in the browser')
    assert help_page.evaluate('window.opener === null && !document.referrer')
    help_page.close()
    expect(page.locator('#contents-toggle')).to_be_visible()
    page.goto(url + '?sample=muster')
    expect(page.locator('output')).to_have_text('Seite 1 von 3')
    page.locator('#recipient').select_option(index=1)
    expect(page.locator('output')).to_have_text('Seite 3 von 3')
    expect(page.locator('#paper image')).to_have_count(2)
    page.locator('.paths a[href$="ppml.html"]').click()
    expect(page.locator('article h1')).to_have_text('PPML print jobs')
    assert not errors, errors
    browser.close()
    print('Portal search, mobile layout and viewer help passed')
