"""One-off comparison of external BIM data. Keep inputs and rendered pixels local."""
import base64
from pathlib import Path
import os
import subprocess
from core_classpath import portable, with_portable
from tempfile import TemporaryDirectory


def field(code, data=b''):
    return b'\x5a' + (8 + len(data)).to_bytes(2, 'big') + bytes.fromhex(code) + bytes(3) + data


def wrap(image):
    descriptor = field('d3a6af', bytes.fromhex('000009600960000700000900000000'))
    return (field('d3a8a8') + field('d3a8af') + field('d3a8c9') + descriptor +
            field('d3a9c9') + image + field('d3a9af') + field('d3a9a8'))


def encode(data):
    return base64.b64encode(data).decode()


RENDER = """async ([source, profile, runtime, control]) => {
  const blob = s => {
    const raw = atob(s), bytes = new Uint8Array(raw.length)
    for (let i=0; i<raw.length; i++) bytes[i] = raw.charCodeAt(i)
    return new Blob([bytes])
  }
  const {openAfp} = await import(new URL('./index.mjs', location.href).href)
  const doc = await openAfp(blob(source), {runtime, cmykProfile:blob(profile)})
  try {
    const page = await doc.page(1)
    if (!control) return page.querySelector('image').href.baseVal
    if (doc.pageCount !== 1) return false
    const plain = await openAfp(blob(source), {runtime})
    // The viewer isolates embedded fonts with a random prefix for each open.
    const normalized = svg => svg.outerHTML.replace(/afp[0-9a-f]{32}/g,'afp')
    try { return normalized(await plain.page(1)) === normalized(page) }
    finally { plain.close() }
  } finally { doc.close() }
}"""


def selenium_render(browser, args):
    browser.set_script_timeout(60)
    # Read large PNG data URLs in bounded WebDriver messages.
    script = '(' + RENDER + """)(arguments[0]).then(value => {
      if (typeof value !== 'string') return arguments[1](value)
      window.iccDataUrl = value
      arguments[1](value.length)
    }, e => arguments[1](String(e)))"""
    result = browser.execute_async_script(script, args)
    if type(result) is not int:
        return result
    try:
        return ''.join(browser.execute_script(
            'return window.iccDataUrl.slice(arguments[0],arguments[0]+131072)', offset)
            for offset in range(0, result, 131072))
    finally:
        browser.execute_script('delete window.iccDataUrl')


def compare(render, image, profile):
    """Render a raw image object in both preview runtimes and compare against Java."""
    with TemporaryDirectory() as folder:
        root = Path(folder)
        java = Path(os.environ['JAVA_HOME'])/'bin'
        subprocess.run([java/'javac', '--release', '21', '-sourcepath',
                        'src/main/java', '-cp', portable(), '-d', root,
                        'tools/teavm/IccGrid.java', 'tools/teavm/IccReference.java'], check=True)
        reference = [java/'java', '-cp', with_portable(root), 'io.github.carstenartur.afp.IccReference']
        subprocess.run(reference + [profile, root, image], check=True)
        for runtime in ['js', 'wasm']:
            url = render([encode(wrap(image.read_bytes())), encode(profile.read_bytes()), runtime])
            if not url.startswith('data:image/png;base64,'):
                raise ValueError('Failed to render external image in ' + runtime)
            png = root/'actual.png'
            png.write_bytes(base64.b64decode(url.split(',', 1)[1], validate=True))
            print('External ICC', runtime, flush=True)
            subprocess.run(reference + ['--check', root/'image0.rgb', png], check=True)


def controls(render, files, profile):
    """Check that complete non-CMYK documents are unchanged by enabling ICC."""
    for path in files:
        for runtime in ['js', 'wasm']:
            result = render([encode(path.read_bytes()), encode(profile.read_bytes()), runtime, True])
            if result is not True:
                raise AssertionError('Profile changed document without CMYK images')
            print('Profile-independent page', path.name, runtime, flush=True)


def check_external(render):
    """External files are local, opt-in and never staged under target/consumer."""
    path = os.getenv('AFP_TEST_BIM')
    if not path:
        return
    profile = Path(os.getenv('AFP_TEST_PROFILE', 'target/consumer/synthetic.icc'))
    compare(render, Path(path), profile)
    if os.getenv('AFP_TEST_CONTROLS'):
        controls(render, map(Path, os.environ['AFP_TEST_CONTROLS'].split(os.pathsep)), profile)
