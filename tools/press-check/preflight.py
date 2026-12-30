# SPDX-License-Identifier: MIT
"""Offline, partial PDF/X-4 and PDF/VT-1 gate for local print files."""
import argparse
import datetime
import io
import json
import math
import re
import struct
import xml.etree.ElementTree as ET

import pypdf
from pypdf.generic import (ArrayObject, ContentStream, DictionaryObject, IndirectObject,
                           NameObject, StreamObject, TextStringObject)

NS = {
    'dc': 'http://purl.org/dc/elements/1.1/', 'pdf': 'http://ns.adobe.com/pdf/1.3/',
    'pdfxid': 'http://www.npes.org/pdfx/ns/id/', 'pdfvtid': 'http://www.npes.org/pdfvt/ns/id/',
    'xmp': 'http://ns.adobe.com/xap/1.0/', 'xmpMM': 'http://ns.adobe.com/xap/1.0/mm/',
    'rdf': 'http://www.w3.org/1999/02/22-rdf-syntax-ns#',
}
INTENTS = {'/AbsoluteColorimetric','/RelativeColorimetric','/Saturation','/Perceptual'}
FILTERS = {'/ASCIIHexDecode','/ASCII85Decode','/FlateDecode','/RunLengthDecode','/CCITTFaxDecode',
           '/JBIG2Decode','/DCTDecode','/JPXDecode'}
ACTIONS = {'/GoTo','/GoToR','/GoToE','/Launch','/Thread','/URI','/Sound','/Movie','/Hide',
           '/Named','/SubmitForm','/ResetForm','/ImportData','/JavaScript','/SetOCGState',
           '/Rendition','/Trans','/GoTo3DView'}
OPERATORS = set(b"""q Q cm w J j M d ri i gs m l c v y h re S s f F f* B B* b b* n W W*
BT ET Tc Tw Tz TL Tf Tr Ts Td TD Tm T* Tj TJ ' " CS cs SC SCN sc scn G g RG rg K k sh
Do MP DP BMC BDC EMC BX EX""".split())


class Finding(Exception):
    pass


def require(condition, rule, detail):
    if not condition:
        raise Finding(rule, detail)


def resolve(value):
    return value.get_object() if isinstance(value, IndirectObject) else value


def ref(value):
    if isinstance(value, IndirectObject):
        return value.idnum, value.generation
    return None


def unpack(data, offset, fmt='I'):
    return struct.unpack_from('>'+fmt, data, offset)[0]


def box(value):
    require(isinstance(value,list) and len(value)==4 and
            all(isinstance(v,(int,float)) and math.isfinite(v) for v in value) and
            value[0]<value[2] and value[1]<value[3], 'X6.12.geometry','Expected a positive rectangular area')
    return value


def inside(a,b):
    return b[0] <= a[0] and b[1] <= a[1] and b[2] >= a[2] and b[3] >= a[3]


def check_boxes(page):
    media = box(page.get('/MediaBox'))
    crop = box(page.get('/CropBox',media))
    require(('/TrimBox' in page) != ('/ArtBox' in page), 'X6.12.trim','Specify exactly one TrimBox or ArtBox')
    trim = box(page['/TrimBox'] if '/TrimBox' in page else page['/ArtBox'])
    bleed = box(page.get('/BleedBox',trim))
    require(inside(trim,bleed) and inside(bleed,crop) and inside(crop,media),
            'X6.12.nesting','Fit the finished area inside bleed, crop and media boundaries')
    for item in resolve(page.get('/Annots',[])):
        annotation = resolve(item)
        kind = annotation.get('/Subtype')
        require(kind != '/TrapNet','scope.trapnet','TrapNet appearance requires independent review')
        region = trim if kind == '/PrinterMark' else bleed
        x,y,r,t = box(annotation.get('/Rect'))
        require(x>=region[2] or y>=region[3] or r<=region[0] or t<=region[1],
                'X6.17.annotation','Annotation intersects the printed area')


def xml(stream):
    require(isinstance(stream, StreamObject) and stream.get('/Subtype') == '/XML' and '/Filter' not in stream,
            'X6.10.packet','Use an unfiltered XML metadata stream')
    data = stream.get_data()
    require(len(data) <= 4_194_304 and b'<!DOCTYPE' not in data and b'\x00' not in data,
            'scope.xml','Only bounded UTF-8 XML without a DTD is supported')
    require(not re.search(rb'<\?xpacket\s+[^?]*\b(?:bytes|encoding)\s*=',data),
            'X6.10.packet','Remove deprecated XMP packet attributes')
    try:
        for _,(prefix,uri) in ET.iterparse(io.BytesIO(data),events=['start-ns']):
            if uri in NS.values() and uri != NS['rdf']:
                require(NS.get(prefix) == uri, 'X6.10.prefix','Unexpected XMP namespace prefix')
        return ET.fromstring(data)
    except ET.ParseError as error:
        raise Finding('X6.10.packet','Malformed XML metadata') from error


def metadata(root, info):
    tree = xml(resolve(root.get('/Metadata')))
    properties = {}
    def add(key, value):
        require(key not in properties,'X6.10.packet','Ambiguous duplicate metadata property')
        properties[key] = value
    for desc in tree.findall('.//rdf:RDF/rdf:Description',NS):
        for key,value in desc.attrib.items():
            if not key.startswith('{'+NS['rdf']+'}'):
                add(key,value)
        for obj in desc:
            value = obj.text
            if obj.tag in ('{'+NS['dc']+'}title','{'+NS['dc']+'}description'):
                value = obj.findtext('rdf:Alt/rdf:li[@{http://www.w3.org/XML/1998/namespace}lang="x-default"]',None,NS)
            elif obj.tag=='{'+NS['dc']+'}creator':
                authors = obj.findall('rdf:Seq/rdf:li',NS)
                value = authors[0].text if len(authors)==1 else None
            add(obj.tag,value)
    def prop(prefix,name):
        return properties.get('{'+NS[prefix]+'}'+name) or ''
    pdfx_ns = '{'+NS['pdfxid']+'}'
    require(prop('pdfxid','GTS_PDFXVersion') == 'PDF/X-4' and
            sum(key.startswith(pdfx_ns) for key in properties) == 1 and '/GTS_PDFXConformance' not in info,
            'X6.11.version','Expected PDF/X-4 identification only')
    require(prop('pdf','Trapped') in ('True','False'),'X6.9.trapping','Specify the trapping status')
    require(prop('dc','title').strip(),'X6.10.title','Provide a default-language title')
    for key in ('DocumentID','VersionID','RenditionClass'):
        require(prop('xmpMM',key).strip(),'X6.10.identification','Missing xmpMM:'+key)
    for key in ('CreateDate','ModifyDate','MetadataDate'):
        try:
            datetime.datetime.fromisoformat(prop('xmp',key))
        except ValueError as error:
            raise Finding('X6.10.date','Missing or invalid xmp:'+key) from error
    for key,prefix,field in [('Title','dc','title'),('Creator','xmp','CreatorTool'),('Producer','pdf','Producer'),
                             ('Trapped','pdf','Trapped'),('GTS_PDFXVersion','pdfxid','GTS_PDFXVersion'),
                             ('Keywords','pdf','Keywords'),('Subject','dc','description'),('Author','dc','creator')]:
        if '/'+key in info:
            value = str(info['/'+key])
            if key == 'Trapped':
                value = value.removeprefix('/')
            require(value == prop(prefix,field),'X6.10.info','Info and XMP disagree on '+key)
    for name,key in [('/ModDate','ModifyDate'),('/CreationDate','CreateDate')]:
        if name in info:
            timestamp = str(info[name]).removeprefix('D:').replace("'","")
            try:
                source = datetime.datetime.strptime(timestamp,'%Y%m%d%H%M%S%z')
                require(source==datetime.datetime.fromisoformat(prop('xmp',key)),
                        'X6.10.info','Info and XMP dates disagree')
            except ValueError as error:
                raise Finding('scope.date','Expected full date with time zone') from error
    vt = any(k.startswith('{'+NS['pdfvtid']+'}') for k in properties)
    if vt or '/DPartRoot' in root:
        require(prop('pdfvtid','GTS_PDFVTVersion')=='PDF/VT-1','VT6.3.version','Missing PDF/VT-1 identifier')
        require(prop('pdfvtid','GTS_PDFVTModDate')==prop('xmp','ModifyDate'),
                'VT6.3.dates','Match the PDF/VT and XMP modification timestamps')
        return True
    return False


def output_profile(root):
    output = [resolve(x) for x in resolve(root.get('/OutputIntents',[])) if resolve(x).get('/S')=='/GTS_PDFX']
    require(len(output)==1,'X6.4.2.intent','Use exactly one GTS_PDFX output intent')
    target = output[0]
    identifier = target.get('/OutputConditionIdentifier')
    require(isinstance(identifier,TextStringObject) and identifier.strip(),
            'X6.4.2.intent','Provide a nonempty printing condition identifier')
    if target.get('/RegistryName') != 'http://www.color.org':
        require(isinstance(target.get('/Info'),TextStringObject) and target['/Info'].strip(),
                'X6.4.2.intent','Provide Info for a local printing condition')
    stream = resolve(target.get('/DestOutputProfile'))
    require(isinstance(stream,StreamObject) and '/DestOutputProfileRef' not in target,
            'X6.4.2.profile','Embed the output profile without an external reference')
    data = stream.get_data()
    require(132<=len(data)<=32*1024*1024 and len(data)==unpack(data,0) and data[36:40]==b'acsp' and
            data[12:16]==b'prtr' and data[20:24] in {b'XYZ ',b'Lab '} and data[8] in (2,4),
            'X6.4.2.profile','Invalid ICC output class, header, PCS or size')
    models = {b'CMYK':(4,'/DeviceCMYK'), b'RGB ':(3,'/DeviceRGB'), b'GRAY':(1,'/DeviceGray')}
    model = models.get(data[16:20])
    require(model and model[0]==stream.get('/N'),'X6.4.2.channels','ICC and PDF component counts must agree')
    return model,data


def tag_table(data):
    count = unpack(data,128)
    require(1<=count<=4096 and 132+count*12<=len(data),'X6.4.2.tags','Invalid ICC tag count')
    tags = {}
    for i in range(count):
        name,start,size = struct.unpack_from('>4sII',data,132+i*12)
        require(name not in tags and start%4==0 and 132+count*12<=start and size>=8 and start+size<=len(data),
                'X6.4.2.tags','Duplicate or out-of-range ICC tag')
        tags[name] = memoryview(data)[start:start+size]
    return tags


def check_tags(model, data):
    tags = tag_table(data)
    required = {b'cprt',b'desc',b'wtpt'}
    lut = {b'A2B0',b'A2B1',b'A2B2',b'B2A0',b'B2A1',b'B2A2',b'gamt'}
    required.update(lut if model[0]>1 else {b'kTRC'})
    missing = ', '.join(t.decode('ascii') for t in sorted(required-set(tags)))
    require(not missing,'X6.4.2.tags','Missing required ICC output tags: '+missing)
    for name in sorted(lut & required):
        value = tags[name]
        inputs,outputs = ((3,1) if name==b'gamt' else (model[0],3) if name.startswith(b'A') else (3,model[0]))
        allowed = {b'mft1',b'mft2'}
        if data[8] == 4:
            allowed.add(b'mAB ' if name.startswith(b'A') else b'mBA ')
        require(len(value)>=32 and bytes(value[:4]) in allowed and (value[8],value[9])==(inputs,outputs),
                'X6.4.2.transforms','Invalid ICC transform type or channels')
        if value[:4] in (b'mft1', b'mft2'):
            n = value[10]
            if value[:4] == b'mft1':
                needed = 48+256*(inputs+outputs)+n**inputs*outputs
            else:
                require(len(value)>=52,'X6.4.2.transforms','Truncated ICC LUT header')
                needed = 52+2*(unpack(value,48,'H')*inputs+n**inputs*outputs+unpack(value,50,'H')*outputs)
            require(n>=2 and len(value)>=needed,'X6.4.2.transforms','Truncated ICC color table')


def hierarchy(root,pages):
    head = root.get('/DPartRoot')
    require(ref(head) and head.get_object().get('/Type','/DPartRoot')=='/DPartRoot',
            'VT6.5.root','Missing indirect DPartRoot')
    tree = resolve(head)
    levels = resolve(tree.get('/NodeNameList'))
    require(isinstance(levels,list) and levels and all(isinstance(x,NameObject) and
            re.fullmatch(r'/[\w:.\-]+',x) for x in levels),'VT6.5.levels','Expected a name for each DPart level')
    record = tree.get('/RecordLevel')
    require(record is None or isinstance(record,int) and 0<=record<len(levels),
            'VT6.5.record','RecordLevel is outside the named levels')
    index = {ref(page.indirect_reference):i for i,page in enumerate(pages)}
    require(len(index)==len(pages),'VT6.5.range','Page tree contains duplicate page references')
    cursor = depth = records = 0
    visited = set()

    def visit(reference,parent,level):
        nonlocal cursor,depth,records
        identity = ref(reference)
        require(identity and identity not in visited and level<128,
                'VT6.5.tree','DPart cycle, shared child, direct child or nesting limit')
        visited.add(identity)
        depth = max(depth,level+1)
        records += level == record
        node = resolve(reference)
        require(node.get('/Type','/DPart')=='/DPart' and ref(node.get('/Parent'))==ref(parent),
                'VT6.5.parent','Broken parent link in DPart hierarchy')
        if '/DPM' in node:
            metadata = resolve(node['/DPM'])
            require(isinstance(metadata,DictionaryObject) and not isinstance(metadata,StreamObject),
                    'VT6.6.dpm','DPM must be a dictionary')
        if '/DParts' in node:
            children = node['/DParts']
            require(isinstance(children,list) and children and '/Start' not in node and '/End' not in node,
                    'VT6.5.children','Internal DPart needs children and no range')
            for n,chunk in enumerate(children):
                chunk = resolve(chunk)
                require(isinstance(chunk,list) and 1<=len(chunk)<=8192 and (len(chunk)==8192 or n==len(children)-1),
                        'VT6.5.children','Invalid DPart child array size')
                for child in chunk:
                    visit(child,reference,level+1)
        else:
            start = index.get(ref(node.get('/Start')))
            end = index.get(ref(node.get('/End'))) if '/End' in node else start
            require(start==cursor and end is not None and (end>start or '/End' not in node),
                    'VT6.5.range','Ranges must follow page order with End only for multiple pages')
            for i in range(start,end+1):
                require(ref(pages[i].get('/DPart'))==identity,'VT6.5.backlink',
                        f'Page {i+1} must refer to its covering DPart leaf')
            cursor = end+1

    visit(tree.get('/DPartRootNode'),head,0)
    require(cursor==len(pages),'VT6.5.range','Page tree contains unassigned pages')
    require(depth==len(levels),'VT6.5.levels','NodeNameList length does not match the tree depth')
    return records


def font_program(font):
    require(font.get('/Subtype')=='/Type0' and font.get('/Encoding')=='/Identity-H' and
            len(font.get('/DescendantFonts',[]))==1,'scope.font','Expected Identity-H Type0 text')
    cid = resolve(font['/DescendantFonts'][0])
    require(cid.get('/Subtype')=='/CIDFontType2','scope.font','Expected a TrueType CID font')
    desc = resolve(cid.get('/FontDescriptor',{}))
    stream = resolve(desc.get('/FontFile2'))
    require(isinstance(stream,StreamObject),'X6.5.1.embedding','Embed the TrueType font program')
    require(font['/BaseFont']==cid['/BaseFont']==desc['/FontName'],'X6.5.1.embedding','Inconsistent font names')
    raw = stream.get_data()
    require(raw[:4] in (b'\0\1\0\0',b'true') and stream.get('/Length1',len(raw))==len(raw),
            'X6.5.1.embedding','Invalid TrueType header or program length')
    tables = {}
    for i in range(unpack(raw,4,'H')):
        name,_,offset,size = struct.unpack_from('>4sIII',raw,12+16*i)
        require(offset+size<=len(raw) and name not in tables,'X6.5.1.embedding','Invalid sfnt directory')
        tables[name] = memoryview(raw)[offset:offset+size]
    require({b'head',b'maxp',b'hhea',b'hmtx',b'loca',b'glyf'}<=tables.keys(),
            'X6.5.1.embedding','Missing TrueType outline or metric table')
    em = unpack(tables[b'head'],18,'H')
    count = unpack(tables[b'maxp'],4,'H')
    metrics = unpack(tables[b'hhea'],34,'H')
    require(1<=metrics<=count and 16<=em<=16384 and len(tables[b'hmtx'])>=4*metrics,
            'X6.5.3.width','Invalid TrueType metric bounds')
    mapping = cid.get('/CIDToGIDMap','/Identity')
    gids = None if mapping=='/Identity' else resolve(mapping).get_data()
    require(gids is None or len(gids)%2==0,'X6.5.2.glyph','Incomplete CID to glyph mapping')
    widths = {}
    values = iter(cid.get('/W',[]))
    for first in values:
        item = resolve(next(values))
        if isinstance(item,list):
            require(0<=first<=65535 and first+len(item)<=65536,'X6.5.3.width','Invalid CID width array')
            widths.update(enumerate(item,first))
        else:
            width = next(values)
            require(0<=first<=item<=65535,'X6.5.3.width','Invalid CID width range')
            widths.update(dict.fromkeys(range(first,item+1),width))
    checked = set()

    def glyphs(text):
        values = text.original_bytes if isinstance(text,TextStringObject) else bytes(text)
        require(len(values)%2==0,'X6.5.2.glyph','Odd byte count in Identity-H text')
        for (code,) in struct.iter_unpack('>H',values):
            if code in checked:
                continue
            gid = code if gids is None else int.from_bytes(gids[2*code:2*code+2])
            require(0<gid<count,'X6.5.2.glyph','Printed CID resolves to .notdef or an absent glyph')
            advance = unpack(tables[b'hmtx'],4*min(gid,metrics-1),'H')
            require(abs(widths.get(code,cid.get('/DW',1000))-1000*advance/em)<=0.50001,
                    'X6.5.3.width','PDF and TrueType advances disagree by over half a thousandth of an em')
            checked.add(code)
    return glyphs


def inspect_object(obj, depth=0):
    require(depth<100,'scope.depth','Excessive nesting in direct PDF objects')
    if isinstance(obj,ArrayObject):
        for item in obj:
            inspect_object(item,depth+1)
        return
    if not isinstance(obj,DictionaryObject):
        return
    subtype = obj.get('/Subtype')
    action = obj.get('/S')
    require(obj.get('/Type')!='/Action' and not (isinstance(action,str) and action in ACTIONS)
            and not {'/JavaScript','/JS','/AA'}.intersection(obj),'X6.18.actions','Remove actions and scripts')
    require('/XFA' not in obj,'X6.26.xfa','XFA forms are prohibited')
    require('/AlternatePresentations' not in obj and '/PresSteps' not in obj,
            'X6.22.presentation','Remove alternate presentations')
    require('/SeparationInfo' not in obj,'X6.1.2.separated','Review pre-separated pages')
    require(obj.get('/Subtype2')!='/PS' and subtype!='/PS','X6.14.postscript','PostScript XObject')
    require(obj.get('/Type')!='/Filespec' or '/EF' in obj,'X6.7.external','External file specification')
    if isinstance(obj,StreamObject):
        require('/F' not in obj and '/OPI' not in obj and not (subtype=='/Form' and '/Ref' in obj),
                'X6.7.external','Stream can load external content')
        filters = resolve(obj.get('/Filter',[]))
        for name in filters if isinstance(filters,list) else [filters]:
            require(name in FILTERS,'X6.8.filter','Unsupported or prohibited stream filter')
        if obj.get('/Type')=='/Metadata':
            xml(obj)
    if subtype=='/Image':
        require(not any(getattr(resolve(alt).get('/DefaultForPrinting'),'value',False)
                        for alt in resolve(obj.get('/Alternates',[]))),
                'X6.16.alternate','Alternate image selected as print default')
        require(obj.get('/Intent','/Perceptual') in INTENTS,'X6.23.intent','Unknown image rendering intent')
    if '/HalftoneType' in obj:
        require(obj['/HalftoneType'] in (1,5) and '/HalftoneName' not in obj,
                'X6.13.halftone','Invalid halftone')
    if '/ExtGState' in obj:
        for state in obj['/ExtGState'].values():
            state = resolve(state)
            require('/TR' not in state and '/HTP' not in state and state.get('/TR2','/Default')=='/Default',
                    'X6.13.transfer','Transfer function or halftone phase is prohibited')
            require(state.get('/RI','/Perceptual') in INTENTS,'X6.23.intent','Unknown rendering intent')
            blend = resolve(state.get('/BM','/Normal'))
            modes = blend if isinstance(blend,list) else [blend]
            require(all(mode in {'/Normal','/Compatible','/Multiply','/Screen','/Overlay','/Darken',
                    '/Lighten','/ColorDodge','/ColorBurn','/HardLight','/SoftLight','/Difference','/Exclusion',
                    '/Hue','/Saturation','/Color','/Luminosity'} for mode in modes),
                    'X6.20.blend','Unknown transparency blend mode')
    for child in obj.values():
        inspect_object(child,depth+1)


def numeric(values, count, rule, bounded=False):
    require(isinstance(values,list) and len(values)==count and all(
            isinstance(v,(int,float)) and math.isfinite(v) and (not bounded or 0<=v<=1)
            for v in values),rule,f'Expected {count} finite components'+(' between 0 and 1' if bounded else ''))
    return values


def rgb_profile(space):
    require(len(space)==2 and space[0]=='/ICCBased','scope.shading','Expected an ICCBased RGB shading')
    profile = resolve(space[1])
    require(isinstance(profile,StreamObject) and profile.get('/N')==3,
            'X6.4.3.rgb','Expected a three-channel ICC stream')
    data = profile.get_data()
    require(132<=len(data)<=32*1024*1024 and len(data)==unpack(data,0) and data[36:40]==b'acsp' and
            data[12:16] in (b'mntr',b'scnr') and data[16:24]==b'RGB XYZ ' and data[8] in (2,4),
            'X6.4.3.rgb','Expected a matrix-based RGB source with XYZ PCS')
    tags = tag_table(data)
    missing = {b'cprt',b'desc',b'wtpt',b'rXYZ',b'gXYZ',b'bXYZ',b'rTRC',b'gTRC',b'bTRC'} - tags.keys()
    require(not missing,'X6.4.3.tags','Missing required ICC matrix tags: '+
            ', '.join(t.decode('ascii') for t in sorted(missing)))
    matrix = []
    for key in (b'rXYZ',b'gXYZ',b'bXYZ'):
        column = tags[key]
        require(len(column)>=20 and column[:4]==b'XYZ ','X6.4.3.matrix','Invalid XYZ matrix column')
        matrix.extend(struct.unpack_from('>iii',column,8))
    a,b,c,d,e,f,g,h,i = matrix
    require(a*(e*i-h*f)-b*(d*i-f*g)+c*(d*h-e*g)!=0,'X6.4.3.matrix','Singular RGB matrix')
    for key in (b'rTRC',b'gTRC',b'bTRC'):
        curve = tags[key]
        require(len(curve)>=12,'X6.4.3.curve','Truncated curve header')
        if curve[:4]==b'para':
            method = unpack(curve,8,'H')
            require(method<5 and len(curve)>=12+4*(1,3,4,5,7)[method],
                    'X6.4.3.curve','Invalid parametric curve')
        else:
            require(curve[:4]==b'curv' and len(curve)>=12+2*unpack(curve,8),
                    'X6.4.3.curve','Invalid sampled curve')
    return 3


def function(obj, colors, level=0):
    require(level<16 and isinstance(obj,DictionaryObject),'scope.function','Expected a bounded shading function')
    lo,hi = numeric(obj.get('/Domain'),2,'pdf.domain')
    require(lo<hi,'pdf.domain','Invalid function domain')
    if '/Range' in obj:
        numeric(obj['/Range'],2*colors,'pdf.range')
    if obj.get('/FunctionType')==2:
        n = obj.get('/N')
        require(isinstance(n,(float,int)) and math.isfinite(n) and n>0,
                'scope.function','Expected a positive interpolation exponent')
        for key,default in [('/C0',[0]),('/C1',[1])]:
            numeric(obj.get(key,default),colors,'pdf.components',True)
    else:
        require(obj.get('/FunctionType')==3,'scope.function','Expected interpolation or stitching')
        functions = obj.get('/Functions')
        require(isinstance(functions,list) and functions,'pdf.stitch','Missing functions in stitched gradient')
        bounds = numeric(obj.get('/Bounds'),len(functions)-1,'pdf.stitch')
        require(all(a<b for a,b in zip([lo]+bounds,bounds+[hi])),'pdf.stitch','Unordered stitching bounds')
        numeric(obj.get('/Encode'),2*len(functions),'pdf.stitch')
        for child in functions:
            function(resolve(child),colors,level+1)


def soft_mask(mask, parent, colors):
    require(isinstance(mask,StreamObject) and mask.get('/Subtype')=='/Image' and
            mask.get('/Type','/XObject')=='/XObject' and mask.get('/ColorSpace')=='/DeviceGray' and
            not getattr(mask.get('/ImageMask'),'value',False) and not {'/Mask','/SMask'}.intersection(mask),
            'pdf.smask','Use a DeviceGray image without nested masks')
    require(mask.get('/BitsPerComponent')==8 and mask.get('/Filter','/FlateDecode')=='/FlateDecode',
            'scope.smask','Only raw or Flate 8-bit soft masks are covered')
    w,h = mask.get('/Width'),mask.get('/Height')
    require(all(isinstance(v,int) and v>0 for v in (w,h)) and w*h<80_000_000 and len(mask.get_data())==w*h,
            'pdf.smask','Incorrect soft-mask geometry or decoded length')
    if '/Decode' in mask:
        numeric(mask['/Decode'],2,'pdf.smask')
    if '/Matte' in mask:
        require((w,h)==(parent['/Width'],parent['/Height']),'pdf.smask','Matte dimensions differ from image')
        numeric(mask['/Matte'],colors,'pdf.components',True)


class Press:
    def __init__(self):
        self.issues = []
        self.fonts = {}
        self.images = set()
        self.shadings = set()
        self.masks = set()
        self.pages = []
        self.model = None
        self.vt = False
        self.records = 0

    def attempt(self, scope, task, *args):
        try:
            return task(*args)
        except Finding as failure:
            rule,detail = failure.args
        except Exception as error:
            rule,detail = 'parse',f'Unexpected or unsupported PDF structure ({type(error).__name__})'
        if len(self.issues)<50:
            self.issues.append(dict(rule=rule,where=scope,detail=detail))

    def space(self, name):
        require(name==self.model[1] or name=='/DeviceGray' and self.model[0]==4,
                'X6.4.3.space','Device color conflicts with the output intent or requires color-space review')
        return 1 if name=='/DeviceGray' else self.model[0]

    def image(self,obj):
        if id(obj) in self.images:
            return
        colors = self.space(obj.get('/ColorSpace'))
        x,y,b = (obj.get(k) for k in ('/Width','/Height','/BitsPerComponent'))
        require(all(isinstance(i,int) and i>0 for i in (x,y,b)) and b in (1,2,4,8,16),
                'X6.16.image','Invalid image dimensions or bit depth')
        require(obj.get('/Filter','/FlateDecode')=='/FlateDecode' and '/Mask' not in obj,
                'scope.image','Review masks or image compression outside the Flate profile')
        size = ((x*b*colors+7)//8)*y
        require(size<80_000_000 and len(obj.get_data())==size,'X6.16.image','Incorrect decoded image size')
        if '/Decode' in obj:
            numeric(obj['/Decode'],2*colors,'pdf.components')
        if '/SMask' in obj:
            soft_mask(obj['/SMask'],obj,colors)
            self.masks.add(id(obj['/SMask']))
        self.images.add(id(obj))

    def shading(self,obj):
        if id(obj) in self.shadings:
            return
        space = resolve(obj.get('/ColorSpace'))
        colors = rgb_profile(space) if isinstance(space,list) else self.space(space)
        kind = obj.get('/ShadingType')
        require(kind in (2,3),'scope.shading','Expected axial or radial shading')
        coords = numeric(obj.get('/Coords'),4 if kind==2 else 6,'pdf.coords')
        if kind==3:
            require(min(coords[2],coords[5])>=0,'pdf.coords','Negative radial gradient radius')
        if '/Background' in obj:
            numeric(obj['/Background'],colors,'pdf.components',True)
        lo,hi = numeric(obj.get('/Domain',[0,1]),2,'pdf.domain')
        require(lo<hi,'pdf.domain','Invalid shading domain')
        if '/Extend' in obj:
            flags = obj['/Extend']
            require(isinstance(flags,list) and len(flags)==2 and
                    all(isinstance(getattr(f,'value',None),bool) for f in flags),
                    'pdf.extend','Expected two shading extension flags')
        transfer = resolve(obj.get('/Function'))
        if isinstance(transfer,list):
            require(len(transfer)==colors,'pdf.components','Expected one function per component')
            for item in transfer:
                function(resolve(item),1)
        else:
            function(transfer,colors)
        self.shadings.add(id(obj))

    def paint(self,stream,resources,level=0,paint=('/DeviceGray','/DeviceGray',None)):
        require(level<32,'scope.form','Excessive or recursive form nesting')
        if stream is None:
            return
        resources = resolve(resources)
        require(not any(k in resolve(resources.get('/ColorSpace',{})) for k in
                        ('/DefaultGray','/DefaultRGB','/DefaultCMYK')),
                'scope.defaults','Review device color remapping')
        stack = []
        fill,stroke,face = paint
        text = False
        for args,op in stream.operations:
            require(op in OPERATORS,'X6.19.operator','Unknown operator or unsupported inline image')
            if op==b'q':
                stack.append((fill,stroke,face))
            elif op==b'Q':
                require(stack,'pdf.graphics','Unmatched graphics-state restore')
                fill,stroke,face = stack.pop()
            elif op==b'BT' or op==b'ET':
                require(text==(op==b'ET'),'pdf.text','Unbalanced text object')
                text = not text
            elif op==b'ri':
                require(args[0] in INTENTS,'X6.23.intent','Unknown rendering intent')
            elif op.lower() in (b'rg',b'g',b'k',b'cs'):
                if op.lower()==b'cs':
                    require(len(args)==1,'pdf.components','Expected a color space name')
                    kind = args[0]
                else:
                    numeric(args,{b'rg':3,b'g':1,b'k':4}[op.lower()],'pdf.components',True)
                    kind = {b'rg':'/DeviceRGB',b'g':'/DeviceGray',b'k':'/DeviceCMYK'}[op.lower()]
                if op.islower():
                    fill = kind
                else:
                    stroke = kind
            elif op.lower() in (b'sc',b'scn'):
                numeric(args,self.space(fill if op.islower() else stroke),'pdf.components',True)
            elif op in (b'Do',b'gs',b'sh',b'Tf'):
                category = {b'Do':'/XObject',b'gs':'/ExtGState',b'sh':'/Shading',b'Tf':'/Font'}[op]
                entry = resolve(resources.get(category,{})).get(args[0])
                require(entry is not None,'X6.3.resource','Unresolved '+category+' resource')
                obj = resolve(entry)
                if op==b'Tf':
                    key = ref(entry) or id(obj)
                    if key not in self.fonts:
                        self.fonts[key] = font_program(obj)
                    face = self.fonts[key]
                elif op==b'Do':
                    if obj.get('/Subtype')=='/Image':
                        self.image(obj)
                    else:
                        require(obj.get('/Subtype')=='/Form','X6.14.postscript','Unexpected XObject subtype')
                        if '/Group' in obj and '/CS' in obj['/Group']:
                            self.space(obj['/Group']['/CS'])
                        self.paint(ContentStream(obj,self.reader),obj.get('/Resources',resources),
                                   level+1,(fill,stroke,face))
                elif op==b'sh':
                    self.shading(obj)
            elif op in (b'Tj',b'TJ',b"'",b'"'):
                require(text and face is not None,'X6.5.1.embedding','Text without a selected font')
                self.space(fill)
                for data in args[-1] if op==b'TJ' else [args[-1]]:
                    if isinstance(data,(bytes,str)):
                        face(data)
            else:
                if op in (b'f',b'F',b'f*',b'b',b'b*',b'B',b'B*'):
                    self.space(fill)
                if op in (b'S',b's',b'b',b'b*',b'B',b'B*'):
                    self.space(stroke)
        require(not stack and not text,'pdf.graphics','Unclosed graphics or text state')

    def page(self, page):
        require(page.get('/Type')=='/Page' and ref(page.get('/Parent')),
                'pdf.pages','Invalid page type or missing page parent')
        if '/Group' in page and '/CS' in page['/Group']:
            self.space(page['/Group']['/CS'])
        self.paint(page.get_contents(),page.get('/Resources',{}))

    def inspect(self, source):
        reader = self.reader = pypdf.PdfReader(source,strict=True)
        require(not reader.is_encrypted,'X6.15.encryption','Encrypted file')
        require(reader.pdf_header=='%PDF-1.6','scope.header','Expected PDF 1.6 in this export profile')
        root = reader.root_object
        self.pages = list(reader.pages)
        require(self.pages,'pdf.pages','No pages')
        ids = resolve(reader.trailer.get('/ID',[]))
        require(isinstance(ids,list) and len(ids)==2 and all(isinstance(s,(bytes,TextStringObject)) and s for s in ids),'X6.10.id','Missing pair of trailer identifiers')
        require(set(resolve(root.get('/Perms',{})))<={'/UR','/UR3'},'X6.15.permissions','Restricted permissions')
        require('/OCProperties' not in root,'scope.layers','Optional content requires independent review')
        prefs = resolve(root.get('/ViewerPreferences',{}))
        for key in ('/ViewArea','/ViewClip','/PrintArea','/PrintClip'):
            value = prefs.get(key,'/MediaBox')
            require(value=='/MediaBox' or (value=='/BleedBox' and all('/BleedBox' in p for p in self.pages)),
                    'X6.21.preferences','Invalid viewer area preference')
        self.vt = bool(self.attempt('catalog',metadata,root,resolve(reader.trailer.get('/Info',{}))))
        if self.vt:
            self.records = self.attempt('document parts',hierarchy,root,self.pages)
        output = self.attempt('catalog',output_profile,root)
        if output:
            self.model,data = output
            self.attempt('output ICC',check_tags,self.model,data)
        for generation,entries in reader.xref.items():
            if generation==65535:
                continue
            for number in entries:
                if number:
                    self.attempt(f'object {number}',inspect_object,reader.get_object(IndirectObject(number,generation,reader)))
        for number in reader.xref_objStm:
            self.attempt(f'object {number}',inspect_object,reader.get_object(number))
        for n,page in enumerate(self.pages,1):
            self.attempt(f'page {n}',check_boxes,page)
            if self.model:
                self.attempt(f'page {n}',self.page,page)


def check(source):
    checker = Press()
    checker.attempt('file',checker.inspect,source)
    return dict(pypdf=pypdf.__version__,result='review' if checker.issues else 'subset-passed',
                pages=len(checker.pages),vt=checker.vt,records=checker.records,
                fonts=len(checker.fonts),images=len(checker.images),softMasks=len(checker.masks),
                shadings=len(checker.shadings),issues=checker.issues)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('files',nargs='+')
    parser.add_argument('--require-vt', action='store_true',help='Expect PDF/VT-1 identification on every input')
    options = parser.parse_args()
    failed = False
    for i,path in enumerate(options.files,1):
        output = check(path)
        if options.require_vt and not output['vt']:
            output['issues'].append(dict(rule='VT6.3.version', where='catalog', detail='Expected PDF/VT-1'))
            output['result'] = 'review'
        print(json.dumps(dict(input=i,**output),ensure_ascii=False))
        failed |= bool(output['issues'])
    raise SystemExit(int(failed))
