"""Run the documented browser integrations against an installed npm package."""
# SPDX-License-Identifier: MIT
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
from tempfile import TemporaryDirectory
from threading import Thread

from playwright.sync_api import expect, sync_playwright
from icc_fixture import profile


ROOT = Path(__file__).resolve().parents[2]
TICKET = ROOT / 'target/viewer/samples/reise.afp'


def example(path, language):
    markdown = (ROOT / path).read_text(encoding='utf-8')
    source, = re.findall(rf'^```{language}\n(.*?)^```$', markdown, re.M | re.S)
    return source


def stage(client, work):
    modules = client / 'node_modules'
    package = modules / '@carstenhammer/afp'
    metadata = json.loads((package / 'package.json').read_text(encoding='utf-8'))
    assert metadata['name'] == '@carstenhammer/afp'
    site = work / 'public'
    shutil.copytree(package, site / 'afp')
    (site / 'index.html').write_text(example('tools/teavm/npm/README.md', 'html'), encoding='utf-8')
    (site / 'typescript.html').write_text(example('docs/npm.md', 'html'), encoding='utf-8')
    (work / 'preview.mts').write_text(example('docs/npm.md', 'ts'), encoding='utf-8')
    subprocess.run([modules / '.bin/tsc', '--strict', '--module', 'nodenext',
                    '--target', 'es2022', '--outDir', 'public', 'preview.mts'], cwd=work, check=True)
    return site, metadata['version']


def check_examples(tab, url):
    for name in ('index.html', 'typescript.html'):
        tab.goto(url + name)
        tab.locator('input').set_input_files(TICKET)
        expect(tab.locator('output')).to_have_text(re.compile(r'Page 1 of 2 · (wasm|js)'), timeout=30000)
        expect(tab.locator('main > svg')).to_be_visible()
        tab.get_by_role('button', name='Close').click()
        expect(tab.locator('main')).to_be_empty()
        expect(tab.locator('output')).to_be_empty()


def check_runtimes(tab):
    results = tab.evaluate("""async () => {
        const {showFirstPage} = await import('./preview.mjs')
        const file = new File([await (await fetch('./ticket.afp')).blob()], 'ticket.afp')
        const host = document.querySelector('main')
        const results = []
        for (const runtime of ['js', 'wasm']) {
            const preview = await showFirstPage(file, host, runtime)
            results.push([preview.runtime, preview.count, Boolean(host.querySelector('svg'))])
            preview.close()
        }
        return results
    }""")
    assert results == [['js', 2, True], ['wasm', 2, True]], results


def check_export(tab, site):
    (site / 'extract.mjs').write_text(example('docs/npm.md', 'js'), encoding='utf-8')
    (site / 'synthetic.icc').write_bytes(profile())
    font = Path(os.getenv('AFP_TEST_FONT', '/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf'))
    shutil.copyfile(font, site / 'font.ttf')
    result = tab.evaluate("""async () => {
        const {extract} = await import('./extract.mjs')
        const profile = await (await fetch('./synthetic.icc')).blob()
        const font = new Uint8Array(await (await fetch('./font.ttf')).arrayBuffer())
        const file = await (await fetch('./ticket.afp')).blob()
        const {text, bytes, pdf} = await extract(file, 2, profile, font)
        const header = new Uint8Array(await bytes.slice(0, 6).arrayBuffer())
        const data = await pdf.text()
        return [text.includes('02/02'), Array.from(header.slice(3)),
                data.startsWith('%PDF-'), data.includes('/Outlines ')]
    }""")
    assert result == [True, [0xd3, 0xa8, 0xaf], True, True], result


def run(client):
    with TemporaryDirectory(dir=client) as tmp, sync_playwright() as pw:
        site, version = stage(client, Path(tmp))
        shutil.copyfile(TICKET, site / 'ticket.afp')
        handler = partial(SimpleHTTPRequestHandler, directory=site)
        with ThreadingHTTPServer(('127.0.0.1', 0), handler) as server:
            Thread(target=server.serve_forever, daemon=True).start()
            browser = pw.chromium.launch(executable_path=os.getenv('CHROME_BIN') or shutil.which('google-chrome'))
            try:
                tab = browser.new_page()
                url = f'http://127.0.0.1:{server.server_port}/'
                check_examples(tab, url)
                check_runtimes(tab)
                if version != '0.1.0-alpha.2':
                    check_export(tab, site)
                print(f'Browser examples passed against @carstenhammer/afp@{version}')
            finally:
                browser.close()
                server.shutdown()


if __name__ == '__main__':
    run(Path(sys.argv[1]).resolve())
