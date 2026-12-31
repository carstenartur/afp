# SPDX-License-Identifier: MIT
"""Publish and reinstall the Java 21 bundle with Fiji's own offline updater."""
import gzip
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET
import zipfile

PLUGIN = 'plugins/AFP_ImageIO.jar'
SITE = 'AFP Importer and Exporter'
BUNDLE = Path('afp-imageio/target/AFP_ImageIO.jar')


def database(directory, root):
    directory.mkdir(exist_ok=True, parents=True)
    (directory / 'db.xml.gz').write_bytes(gzip.compress(ET.tostring(root), mtime=0))


def configure(client, host, site, publish=False):
    config = ET.Element('pluginRecords')
    ET.SubElement(config, 'update-site', name='ImageJ', timestamp='0', url=host.as_uri() + '/')
    location = ET.SubElement(config, 'update-site', name=SITE, timestamp='0', url=site.as_uri() + '/')
    if publish:
        location.set('ssh-host', 'file:localhost')
        location.set('upload-directory', str(site))
    database(client, config)


def updater(fiji, client, *args):
    return subprocess.check_output([
        'java', '-Djava.awt.headless=true', '-Duser.timezone=UTC', f'-Dimagej.dir={client}',
        '-cp', str(fiji / 'jars/*'), 'net.imagej.updater.CommandLine', *args
    ], cwd=client, text=True)


def verify_bundle():
    with zipfile.ZipFile(BUNDLE) as jar:
        terms = jar.read('META-INF/LICENSE')
        if Path('LICENSE').read_bytes().strip() not in terms or b'Apache License' not in terms:
            raise ValueError('Missing MIT or Apache license')
        for entry in ['plugins.config', 'META-INF/ANTLR-LICENSE.txt', 'META-INF/AFP-NOTICE.txt',
                      'META-INF/NOTICE', 'META-INF/services/javax.imageio.spi.ImageReaderSpi']:
            if not jar.read(entry):
                raise ValueError(entry)
        for name in jar.namelist():
            if name.startswith(('ij/', 'net/imagej/', 'com/sun/jna/')):
                raise ValueError('Bundled host class ' + name)
            if name.endswith('.class') and int.from_bytes(jar.read(name)[6:8], 'big') > 65:
                raise ValueError('Requires newer Java than 21: ' + name)


def assemble(fiji, work, site):
    publisher, user, host = (work / key for key in ('publisher', 'user', 'host'))
    # Mirror the host API locally. Never connect the test clients to a writable remote.
    with gzip.open(fiji / 'db.xml.gz') as stream:
        records = ET.parse(stream)
    base = ET.Element('pluginRecords')
    for item in records.findall('plugin'):
        name = item.get('filename', '')
        if re.fullmatch(r'jars/ij-[0-9][^/]*\.jar', name) and (fiji / name).is_file():
            entry = ET.SubElement(base, 'plugin', filename=name)
            ET.SubElement(entry, 'version', item.find('version').attrib)
            for client in (user, publisher):
                (client / 'jars').mkdir(parents=True, exist_ok=True)
                shutil.copy2(fiji / name, client / name)
    if len(base) != 1:
        raise ValueError('Expected exactly one installed ImageJ API')
    database(host, base)
    if not (site / 'db.xml.gz').exists():
        database(site, ET.Element('pluginRecords'))
    configure(publisher, host, site, True)
    (publisher / 'plugins').mkdir()
    shutil.copyfile(BUNDLE, publisher / PLUGIN)
    print(updater(fiji, publisher, 'upload', '--update-site', SITE, PLUGIN))
    (site / 'db.xml.gz.old').unlink(missing_ok=True)
    with gzip.open(site / 'db.xml.gz') as stream:
        plugins = ET.parse(stream).findall('plugin')
    if [p.get('filename') for p in plugins] != [PLUGIN]:
        raise ValueError('Unexpected update site contents')
    version = plugins[0].find('version')
    stamp = version.get('timestamp')
    if not re.fullmatch('[0-9]{14}', stamp):
        raise ValueError('Invalid updater timestamp')
    payload = site / (PLUGIN + '-' + stamp)
    configure(user, host, site)
    print(updater(fiji, user, 'update'))
    # The updater ignores ZIP timestamps. An unchanged build can reuse a previous
    # payload, but every entry must still match the locally built artifact.
    with zipfile.ZipFile(BUNDLE) as local, zipfile.ZipFile(payload) as remote:
        if sorted(local.namelist()) != sorted(remote.namelist()) or any(
                local.read(name) != remote.read(name) for name in local.namelist()):
            raise ValueError('Published archive differs from the local classes and notices')
    if payload.read_bytes() != (user / PLUGIN).read_bytes():
        raise ValueError('Installed bytes differ from the build')
    status = updater(fiji, user, 'list-uptodate', PLUGIN)
    if PLUGIN + '\t(INSTALLED)\t' not in status:
        raise ValueError(status)
    print(status)
    (fiji / 'plugins').mkdir(exist_ok=True)
    shutil.copyfile(user / PLUGIN, fiji / PLUGIN)


if __name__ == '__main__':
    verify_bundle()
    with tempfile.TemporaryDirectory() as temp:
        assemble(Path(sys.argv[1]).resolve(), Path(temp), Path(sys.argv[2]).resolve())
