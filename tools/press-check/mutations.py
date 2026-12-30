# SPDX-License-Identifier: MIT
"""Serialize negative cases in memory. Start with one X-4 and one VT-1 sample."""
import argparse
from io import BytesIO

from pypdf import PdfReader, PdfWriter
from pypdf.generic import ArrayObject, BooleanObject, DictionaryObject, NameObject as Name, NumberObject, TextStringObject
from preflight import check


def replace_stream(owner, key, payload):
    owner[key].set_data(payload)


def challenge(path, vt=False):
    base = PdfReader(path, strict=True)
    results = check(path)
    if results['issues']:
        raise ValueError(f"{path} needs a positive control before mutation: {results['issues'][:3]}")
    if vt != results['vt']:
        raise ValueError("Provide PDF/X-4 first, then PDF/VT-1")
    count = 0

    def case(rule, change, number=0):
        nonlocal count
        writer = PdfWriter(clone_from=base)
        writer.pdf_header = base.pdf_header
        root = writer.root_object
        page = writer.pages[number]
        if change:
            change(root, page)
        memory = BytesIO()
        writer.write(memory)
        memory.seek(0)
        checked = check(memory)
        found = {finding['rule'] for finding in checked['issues']}
        if (rule and rule not in found) or (not rule and found):
            raise AssertionError(f'Expected {rule}, found {checked["issues"][:4]}')
        count += int(rule is not None)

    def setkey(d, key, value):
        d[Name(key)] = value

    def xmp(a, b):
        def change(root, page):
            raw = root['/Metadata'].get_data()
            if a not in raw:
                raise ValueError(f'Missing expected XMP fragment {a!r}')
            replace_stream(root,'/Metadata', raw.replace(a,b))
        return change

    def cid(p):
        font = next(iter(p['/Resources']['/Font'].values())).get_object()
        return font['/DescendantFonts'][0].get_object()

    text_page = next((i for i,p in enumerate(base.pages) if '/Font' in p['/Resources']),None)
    def font_case(rule, change):
        case(rule,change,text_page)

    case(None, None)  # pypdf reserialization alone must pass
    if text_page is not None:
        font_case('X6.5.1.embedding',lambda r,p: cid(p)['/FontDescriptor'].pop('/FontFile2'))
        font_case('X6.5.2.glyph',lambda r,p: replace_stream(cid(p),'/CIDToGIDMap',bytes(8)))
        font_case('X6.5.3.width',lambda r,p: setkey(cid(p),'/W',ArrayObject([NumberObject(1),ArrayObject([NumberObject(1234)])])))
    if vt:
        case('VT6.3.version',xmp(b'PDF/VT-1',b'PDF/VT-2'))
        case('VT6.5.tree',lambda r,p: r['/DPartRoot']['/DPartRootNode']['/DParts'][0].append(
             r['/DPartRoot'].raw_get('/DPartRootNode')))
        case('VT6.5.root',lambda r,p: r.pop('/DPartRoot'))
        case('VT6.3.dates',xmp(b'GTS_PDFVTModDate=',b'NotTheDate='))
        case('VT6.5.levels',lambda r,p: r['/DPartRoot']['/NodeNameList'].append(Name('/Extra')))
        case('VT6.5.record',lambda r,p: setkey(r['/DPartRoot'],'/RecordLevel',NumberObject(-1)))
        case('VT6.5.backlink',lambda r,p: p.pop('/DPart'))
        case('VT6.5.parent',lambda r,p: p['/DPart'].pop('/Parent'))
        case('VT6.5.range',lambda r,p: setkey(p['/DPart'],'/End',p.indirect_reference))
        case('VT6.5.children',lambda r,p: r['/DPartRoot']['/DPartRootNode']['/DParts'].clear())
        case('VT6.6.dpm',lambda r,p: setkey(p['/DPart'],'/DPM',NumberObject(55)))
        return count

    def intent(r):
        return r['/OutputIntents'][0].get_object()

    def image(p):
        return next(iter(p['/Resources']['/XObject'].values())).get_object()

    def edit_profile(r,p):
        oi = intent(r)
        raw = oi['/DestOutputProfile'].get_data()
        replace_stream(oi,'/DestOutputProfile',raw.replace(b'gamt',b'gone',1))

    def inject(command):
        return lambda r,p: replace_stream(p,'/Contents',p.get_contents().get_data() + b'\n' + command)

    def group(rule, attr, value):
        case(rule,lambda r,p: setkey(p['/Resources'],'/ExtGState',
             DictionaryObject({Name('/State'):DictionaryObject({Name(attr):value})})))

    group('X6.13.transfer','/TR',Name('/Identity'))
    group('X6.20.blend','/BM',Name('/UnknownMode'))
    group('X6.23.intent','/RI',Name('/Custom'))
    case('X6.21.preferences',lambda r,p: setkey(r,'/ViewerPreferences',
            DictionaryObject({Name('/PrintClip'):Name('/ArtBox')})))
    case('X6.22.presentation',lambda r,p: setkey(p,'/PresSteps',DictionaryObject()))
    case('X6.15.permissions',lambda r,p: setkey(r,'/Perms',DictionaryObject({Name('/DocMDP'):NumberObject(1)})))
    case('X6.17.annotation',lambda r,p: setkey(p,'/Annots',ArrayObject([
            DictionaryObject({Name('/Subtype'):Name('/Text'),Name('/Rect'):p['/TrimBox']})])))
    case('X6.10.title',xmp(b'xml:lang="x-default"',b'xml:lang="en"'))
    case('X6.10.packet',xmp(b'<?xpacket begin=',b'<?xpacket encoding="UTF-8" begin='))
    case('X6.10.prefix',xmp(b'pdfxid',b'alias'))
    case('X6.11.version',xmp(b'PDF/X-4',b'PDF/X-1'))
    case('X6.9.trapping',xmp(b'pdf:Trapped="False"',b'pdf:Trapped="Unknown"'))
    case('X6.10.identification',xmp(b'xmpMM:VersionID=',b'xmpMM:Ignore='))
    case('X6.4.2.intent',lambda r,p: r.pop('/OutputIntents'))
    case('X6.4.2.intent',lambda r,p: r['/OutputIntents'].append(r['/OutputIntents'][0]))
    case('X6.4.2.profile',lambda r,p: intent(r).pop('/DestOutputProfile'))
    case('X6.4.2.tags',edit_profile)
    case('X6.4.2.profile',lambda r,p: setkey(intent(r),'/DestOutputProfileRef',DictionaryObject()))
    case('X6.4.2.intent',lambda r,p: intent(r).pop('/OutputConditionIdentifier'))
    case('X6.4.2.channels',lambda r,p: setkey(intent(r)['/DestOutputProfile'],'/N',NumberObject(3)))
    case('X6.12.trim',lambda r,p: p.pop('/TrimBox'))
    case('X6.12.trim',lambda r,p: setkey(p,'/ArtBox',p['/TrimBox']))
    case('X6.12.nesting',lambda r,p: setkey(p,'/BleedBox',ArrayObject(map(NumberObject,[0,0,1,1]))))
    case('X6.18.actions',lambda r,p: setkey(r,'/OpenAction',DictionaryObject({Name('/S'):Name('/JavaScript')})))
    case('X6.26.xfa',lambda r,p: setkey(r,'/AcroForm',DictionaryObject({Name('/XFA'):TextStringObject('data')})))
    case('X6.4.3.space',inject(b'1 0 0 rg 0 0 1 1 re f'))
    case('X6.19.operator',inject(b'BX UnknownPaint EX'))
    for op in (b'k',b'K'):
        case('pdf.components',inject(b'0 0 0 '+op))
        case('pdf.components',inject(b'0 -0.02 0 0 '+op))
        case('pdf.components',inject(b'0 0 1.01 0 '+op))
    case('X6.3.resource',inject(b'/Ghost Do'))
    case('X6.4.3.space',lambda r,p: setkey(image(p),'/ColorSpace',Name('/DeviceRGB')))
    case('X6.16.image',lambda r,p: setkey(image(p),'/Width',NumberObject(image(p)['/Width']+1)))
    case('X6.7.external',lambda r,p: setkey(image(p),'/OPI',DictionaryObject()))
    case('X6.16.alternate',lambda r,p: setkey(image(p),'/Alternates',ArrayObject([
            DictionaryObject({Name('/DefaultForPrinting'):BooleanObject(True)})])))
    case('X6.14.postscript',lambda r,p: setkey(image(p),'/Subtype',Name('/PS')))
    case('X6.8.filter',lambda r,p: setkey(image(p),'/Filter',Name('/Crypt')))
    if '/SMask' in image(base.pages[0]):
        def mask(p):
            return image(p)['/SMask']
        case('pdf.smask',lambda r,p: setkey(mask(p),'/ColorSpace',Name('/DeviceCMYK')))
        case('pdf.smask',lambda r,p: setkey(mask(p),'/Width',NumberObject(mask(p)['/Width']+1)))
        case('pdf.smask',lambda r,p: setkey(mask(p),'/Mask',ArrayObject()))
        case('pdf.smask',lambda r,p: setkey(mask(p),'/ImageMask',BooleanObject(True)))
        case('scope.smask',lambda r,p: setkey(mask(p),'/BitsPerComponent',NumberObject(4)))
        case('pdf.components',lambda r,p: setkey(mask(p),'/Matte',ArrayObject(map(NumberObject,[0,0,1]))))
    if '/Shading' in base.pages[0]['/Resources']:
        def shade(p, rgb=True):
            for entry in p['/Resources']['/Shading'].values():
                obj = entry.get_object()
                if isinstance(obj['/ColorSpace'],list)==rgb:
                    return obj
            raise ValueError('The vector control needs RGB and CMYK gradients')

        def change_tag(name):
            def mutation(r,p):
                profile = shade(p)['/ColorSpace'][1].get_object()
                raw = profile.get_data()
                profile.set_data(raw.replace(name,b'bad!',1))
            return mutation

        def radial(p,radius):
            gradient = shade(p)
            setkey(gradient,'/ShadingType',NumberObject(3))
            coords = ArrayObject(map(NumberObject,[0,0,0,50,50,radius]))
            setkey(gradient,'/Coords',coords)

        case(None,lambda r,p: radial(p,50))  # Valid radial counterpart
        case('pdf.coords',lambda r,p: radial(p,-1))
        case('pdf.coords',lambda r,p: shade(p)['/Coords'].pop())
        case('pdf.extend',lambda r,p: shade(p)['/Extend'].pop())
        case('X6.4.3.tags',change_tag(b'cprt'))
        case('X6.4.3.tags',change_tag(b'gXYZ'))
        case('X6.4.3.tags',change_tag(b'rTRC'))
        case('X6.4.3.rgb',lambda r,p: setkey(shade(p)['/ColorSpace'][1].get_object(),'/N',NumberObject(4)))
        case('pdf.components',lambda r,p: shade(p)['/Function']['/C0'].pop())
        case('pdf.components',lambda r,p: shade(p,False)['/Function']['/Functions'][1]['/C1'].pop())
        case('pdf.stitch',lambda r,p: shade(p,False)['/Function']['/Bounds'].clear())
        case('pdf.stitch',lambda r,p: shade(p,False)['/Function']['/Encode'].pop())
    return count


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('x4')
    parser.add_argument('vt1')
    args = parser.parse_args()
    total = challenge(args.x4) + challenge(args.vt1, True)
    print(f'{total} independent mutations detected. Both reserialized controls passed.')
