# SPDX-License-Identifier: MIT
"""Navigation tests against the viewer shipped with the sample print jobs."""


def check_contents(tab, url):
    from pathlib import Path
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
    tab.locator('#document').set_input_files(Path('target/consumer/samples/reise.afp'))
    expect(status).to_have_text('Page 1 of 2', timeout=30000)
    tab.locator('#text-search summary').click()
    tab.locator('#text-query').fill('ticket 02/02')
    tab.locator('#text-run').click()
    hit = tab.locator('#text-results button')
    expect(hit).to_have_count(1, timeout=15000)
    hit.click()
    expect(status).to_have_text('Page 2 of 2')
    expect(tab.locator('main')).to_contain_text('02/02')
    tab.locator('#inspect summary').click()
    tab.locator('#field-follow').check()
    expect(tab.locator('#field-list button').first).to_contain_text('Page 2 · Byte')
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
    browser.find_element('css selector','#inspect summary').click()
    browser.find_element('id','field-follow').click()
    wait.until(lambda b: 'Page 101 · Byte' in b.find_element('id','field-list').text)
    print('Safari opened page 101 from the second page group')


def check_document_tools(tab, load, field, page):
    """Use one print job to check page/field offsets, disclosure and PDF destinations."""
    from pathlib import Path
    from playwright.sync_api import expect
    import subprocess
    doc = field('d3a8a8', 'DOCUMENT'.encode('cp500') + bytes(2))
    group = field('d3a8ad', 'PRIVATE1'.encode('cp500'))
    end, close = field('d3a9ad'), field('d3a9a8')
    note = field('d3eeee', b'ACME:7123|001')
    second = page('Two <test>').replace(field('d3a8af'), field('d3a8af') + note)
    # Two adjacent TRNs spell one word on the same baseline.
    prefix = bytes.fromhex('d3012c07e50064000500')
    split = prefix + b'\x06\xdb' + 'Rech'.encode('cp500') + b'\x06\xda' + 'nung'.encode('cp500')
    before = page('One').replace(field('d3ee9b',prefix+b'\x05\xda'+'One'.encode('cp500')), field('d3ee9b',split))
    job = doc + before + group + second + group + page('Three') + end + end + close + doc + page('Four') + close
    load(job, 'Page 1 of 4')
    tab.locator('#contents-toggle').click()
    tree = tab.locator('#contents-list')
    expect(tree).to_contain_text('Group 1')
    expect(tree).not_to_contain_text('7123')
    tab.locator('#nop-options summary').click()
    profile = tab.locator('#nop-profile')
    profile.set_input_files(dict(name='mail.properties',mimeType='text/plain',
        buffer=b'name=Mail\nformat=delimited\nsignature=ACME:\nscope=PAGE\ncolumns=id,batch'))
    # A profile reload starts at page 1. Search includes collapsed groups.
    expect(tab.locator('#nop-clear')).to_be_visible()
    tab.locator('#contents-search').fill('id = 7123')
    expect(tree).to_contain_text('NOP · batch = 001')
    expect(tree).not_to_contain_text('PRIVATE1')
    tree.locator('.destination').click()
    expect(tab.locator('output')).to_have_text('Page 2 of 4')
    tab.locator('#nop-clear').click()
    expect(tree).to_contain_text('Page 2')
    expect(tree).not_to_contain_text('7123')
    expect(tab.locator('#contents-search')).to_have_value('')

    tab.locator('#text-search summary').click()
    tab.locator('#text-query').fill('Rechnung')
    tab.locator('#text-run').click()
    expect(tab.locator('#text-results mark')).to_have_text('Rechnung')
    tab.locator('#text-query').fill('7123')
    tab.locator('#text-run').click()
    expect(tab.locator('#text-summary')).to_contain_text('4 of 4 pages checked · No matches')
    tab.locator('#text-query').fill('TWO <test>')
    tab.locator('#text-query').press('Enter')
    expect(tab.locator('#text-results mark')).to_have_text('Two <test>')
    expect(tab.locator('#text-results test')).to_have_count(0)
    tab.locator('#text-query').fill('four')
    tab.locator('#text-run').click()
    tab.locator('#text-results [data-page="4"]').click()
    expect(tab.locator('output')).to_have_text('Page 4 of 4')
    expect(tab.locator('#contents-position')).to_contain_text('Document 2')
    tab.locator('#text-search summary').click()
    expect(tab.locator('#text-query')).to_have_value('')

    tab.locator('#inspect summary').click()
    rows = tab.locator('#field-list button')
    expect(rows).to_have_count(1)
    rows.first.click()
    expect(tab.locator('#field-jump')).to_have_text('Show page 2')
    tab.locator('#field-jump').click()
    expect(tab.locator('output')).to_have_text('Page 2 of 4')
    tab.locator('#field-follow').check()
    expect(rows.first).to_contain_text('BPG')
    expect(rows.first).to_contain_text('Page 2 · Byte '+str(job.index(second)))
    expect(tab.locator('#field-bytes')).to_be_empty()
    expect(tab.locator('main [data-afp-source]')).to_have_count(0)
    tab.locator('#field-trace').check()
    text=tab.locator('main [data-afp-source] text')
    text.scroll_into_view_if_needed()
    x,y=text.evaluate('''node=>{
      const r=node.getExtentOfChar(0)
      const point=new DOMPoint(r.x+r.width/2,r.y+r.height/2).matrixTransform(node.getScreenCTM())
      return [point.x,point.y]
    }''')
    tab.mouse.click(x,y)
    start = job.index(second) + second.index(bytes.fromhex('d3012c07e50064000500')) - 9
    expect(tab.locator('#field-location')).to_contain_text('PTX · Byte '+str(start))
    expect(tab.locator('#field-summary')).to_contain_text('TRN at byte '+str(start+19))
    expect(tab.locator('#field-summary')).to_contain_text('IBM500 preview fallback')
    expect(tab.locator('#field-summary')).to_contain_text('Byte '+str(start+21)+' = 0xE3 → U+0054')
    expect(tab.locator('#field-bytes')).to_contain_text('D3 01 2C')
    expect(tab.locator('#field-summary')).not_to_contain_text('7123')
    tab.locator('#next').click()
    expect(rows.first).to_contain_text('Page 3 · Byte '+str(job.index(page('Three'))))
    expect(rows.last).to_contain_text('EPG')
    expect(tab.locator('#contents-position')).to_contain_text('Page 3 of 3')
    tab.locator('#inspect summary').click()

    font = Path('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf')
    tab.locator('[aria-label="Export Group 1 as PDF"]').click()
    expect(tab.locator('#pdf-range')).to_have_value('selection')
    expect(tab.locator('#pdf-bookmarks')).to_be_checked()
    tab.locator('#pdf-font').set_input_files(font)

    def download_pdf():
        with tab.expect_download(timeout=30000) as downloaded:
            tab.locator('#pdf').click()
        path = downloaded.value.path()
        return path.read_bytes(), subprocess.check_output(['pdftotext',path,'-']).decode()

    pdf, printed = download_pdf()
    assert 'Two <test>' in printed and 'Three' in printed and 'Rech' not in printed and 'Four' not in printed
    assert b'/Outlines ' in pdf and pdf.count(b'/Dest [') == 2
    # PDF object order is independent of the outline. Check actual page references.
    import re
    kids = re.search(rb'/Type /Pages /Count 2 /Kids \[([^\]]+)\]', pdf).group(1)
    pages = re.findall(rb'(\d+) 0 R',kids)
    links = re.findall(rb'/Title <FEFF([0-9A-F]+)> [^\n]+?/Dest \[(\d+) 0 R',pdf)
    targets = {bytes.fromhex(title.decode()).decode('utf-16-be'):dest for title,dest in links}
    assert targets == {'Group 1':pages[0], 'Group 2':pages[1]}
    tab.locator('[aria-label="Export Document 2 as PDF"]').click()
    pdf, printed = download_pdf()
    assert 'Four' in printed and 'Three' not in printed and pdf.count(b'/Dest [') == 1
    tab.locator('#pdf-range').select_option('page')
    pdf, printed = download_pdf()
    assert 'Three' in printed and 'Four' not in printed and b'/Outlines ' not in pdf
    tab.locator('#cancel').click()
    expect(tab.locator('#text-results')).to_be_empty()
    expect(tab.locator('#field-follow')).not_to_be_checked()
    expect(tab.locator('#pdf-range')).to_have_value('all')
    expect(tab.locator('#pdf-bookmarks')).not_to_be_checked()
    expect(tab.locator('#pdf-font')).to_have_value('')
    print('Local search, NOP opt-in, page fields and PDF ranges passed', flush=True)

    # Export an interior page of the second group from the shipped viewer example.
    load(Path('target/consumer/samples/meer.afp').read_bytes(), 'Page 1 of 1000')
    tab.locator('[type=number]').fill('137')
    tab.locator('[type=number]').press('Enter')
    expect(tab.locator('output')).to_have_text('Page 137 of 1000')
    tab.locator('#afp-export summary').click()
    for button in ['afp-page', 'afp-group']:
        with tab.expect_download(timeout=30000) as downloaded:
            tab.locator('#' + button).click()
        saved = downloaded.value.path().read_bytes()
        assert ('0137 / 1000'.encode('cp500') in saved and '0100 / 1000'.encode('cp500') not in saved
                and '0201 / 1000'.encode('cp500') not in saved)
        if button == 'afp-page':
            assert '0136 / 1000'.encode('cp500') not in saved
    load(saved, 'Page 1 of 100')
    expect(tab.locator('main')).to_contain_text('0101 / 1000')
    tab.locator('#cancel').click()
    print('Native AFP page and group extraction passed', flush=True)


def check_comparison(tab, load, field, page):
    """Check user-visible output of the real pair of local AFP workers."""
    from playwright.sync_api import expect
    import re
    begin, end = field('d3a8a8'), field('d3a9a8')
    note = field('d3eeee', b'ACME:7123|001')
    second = page('Two').replace(field('d3a8af'), field('d3a8af') + note)
    job = begin + page('One') + second + end
    load(job, 'Page 1 of 2')
    panel = tab.locator('#compare > summary')
    panel.click()
    score, info = tab.locator('#compare-score'), tab.locator('#compare-info')
    canvas = tab.locator('#compare-canvas')

    def compare(data):
        tab.locator('#compare-file').set_input_files(
            dict(name='revision.afp', mimeType='application/octet-stream', buffer=data))

    compare(job.replace(b'7123', b'9111'))
    expect(score).to_contain_text('Page 1 · 0 changed pixels', timeout=30000)
    expect(info).to_contain_text('Decoded text matches · Page fields match')
    tab.locator('#compare-check').click()
    expect(tab.locator('#compare-structure')).to_contain_text('NOP differs')
    expect(tab.locator('#compare')).not_to_contain_text('9111')
    tab.locator('#compare-jump').click()
    expect(score).to_contain_text('Page 2 · 0 changed pixels')
    expect(info).to_contain_text('NOP differs')
    compare(begin + page('New <test>') + end)
    expect(score).to_contain_text('Page 2 is missing')
    expect(canvas).to_have_count(0)
    tab.locator('#previous').click()
    expect(score).to_have_text(re.compile(r'Page 1 · [1-9]\d* changed pixels.*'))
    expect(info).to_contain_text('Decoded text differs')
    expect(tab.locator('#compare-after')).to_contain_text('New <test>')
    expect(tab.locator('#compare-after test')).to_have_count(0)
    tab.locator('#compare-view').select_option('split')
    expect(tab.locator('#compare-split')).to_be_visible()
    tab.locator('#compare-split').press('Home')
    before = canvas.evaluate('c => c.toDataURL()')
    tab.locator('#compare-split').press('End')
    assert before != canvas.evaluate('c => c.toDataURL()')
    tab.locator('#compare-tolerance').press('End')
    expect(score).to_contain_text('Page 1 · 0 changed pixels')
    tab.locator('#compare-tolerance').press('Home')
    tab.locator('#compare-ignore').fill('0 0 100 50')
    expect(score).to_contain_text('Page 1 · 0 changed pixels')
    expect(score).to_contain_text('ignored')
    expect(info).to_contain_text('Decoded text differs')
    tab.locator('#compare-ignore').fill('0 0 101 50')
    expect(canvas).to_have_count(0)
    tab.locator('#compare-ignore').fill('')
    expect(canvas).to_be_visible()
    panel.click()
    expect(canvas).to_have_count(0)
    expect(tab.locator('#compare-after')).to_be_empty()
    expect(tab.locator('main svg')).to_be_visible()
    panel.click()
    changed = job.replace(bytes.fromhex('0009f6000ce4'), bytes.fromhex('0009f60009f6'))
    assert changed != job
    compare(changed)
    expect(score).to_contain_text('Page size differs', timeout=15000)
    expect(info).to_contain_text('PGD differs')
    tab.locator('#compare-check').click()
    expect(tab.locator('#compare-structure')).to_contain_text('boundaries, tags and NOPs match')
    compare(b'bad')
    expect(tab.locator('#compare-count')).to_contain_text('Cannot open second job')
    compare(job)
    tab.locator('#cancel').click()
    expect(tab.locator('#compare')).to_be_hidden()
    expect(tab.locator('#compare-count')).to_be_empty()
    expect(canvas).to_have_count(0)
    print('Local comparison, field changes, divider, tolerance and resets passed', flush=True)
