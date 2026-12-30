# SPDX-License-Identifier: MIT
"""Navigation tests against the viewer shipped with the sample print jobs."""


def check_contents(tab, url):
    from playwright.sync_api import expect
    tab.goto(url + '?sample=meer')
    status = tab.locator('output')
    entries = tab.locator('#contents-list li')
    expect(status).to_have_text('Page 1 of 1000', timeout=30000)
    expect(entries).to_have_count(11, timeout=15000)
    expect(tab.locator('#contents-list')).not_to_contain_text('BLOCK 09')
    tab.locator('#contents-labels').check()
    expect(tab.locator('#contents-list')).to_contain_text('Messungen = 0801 bis 0900', timeout=15000)
    search = tab.locator('#contents-search')
    search.fill('block 09')
    expect(entries).to_have_count(1)
    entries.locator('.destination').click()
    expect(status).to_have_text('Page 801 of 1000', timeout=15000)
    tab.locator('#contents-here').click()
    current = tab.locator('#contents-list [aria-current=page]')
    expect(current).to_have_text('Page 801')
    assert entries.count() <= 60
    search.fill('1000')
    expect(entries).to_have_count(1)
    entries.locator('.destination').click()
    expect(tab.locator('main')).to_contain_text('1000 / 1000')
    tab.locator('#contents-here').click()
    expect(current).to_have_text('Page 1000')
    tab.locator('#previous').click()
    expect(current).to_have_text('Page 999')
    expect(status).to_have_text('Page 999 of 1000')
    tab.set_viewport_size(dict(width=390, height=844))
    assert tab.evaluate('document.documentElement.scrollWidth <= innerWidth')
    tab.locator('#contents-close').click()
    expect(tab.locator('#contents-labels')).not_to_be_checked()
    expect(entries).to_have_count(0)
    expect(status).to_have_text('Page 999 of 1000')
    tab.locator('#cancel').click()


def check_safari_contents(browser, url):
    from selenium.webdriver.support.ui import WebDriverWait
    browser.get(url + '?sample=meer')
    wait = WebDriverWait(browser, 45)
    wait.until(lambda b: b.find_element('css selector', 'output').text == 'Page 1 of 1000')
    wait.until(lambda b: len(b.find_elements('css selector', '#contents-list li')) == 11)
    link = browser.find_element('css selector', '#contents-list li:nth-child(3) .destination')
    assert 'Group 2' in link.text
    link.click()
    wait.until(lambda b: b.find_element('css selector', 'output').text == 'Page 101 of 1000')
    wait.until(lambda b: '0101 / 1000' in b.find_element('css selector', 'main').get_attribute('textContent'))
    print('Safari opened page 101 from the second page group')
