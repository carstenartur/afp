"""Generate original, self-contained gallery documents without external resources."""
from pathlib import Path
import math
import struct
import zlib

root = Path('target/viewer/samples')
root.mkdir(parents=True, exist_ok=True)


def u16(n):
    return struct.pack('>H', n)


def field(tag, data=b''):
    return b'\x5a' + u16(8+len(data)) + bytes.fromhex(tag) + bytes(3) + data


def landscape(kind, x, y):
    # Printed panoramas in normalized coordinates. Use the same pixels for thumbnails.
    if kind == 'reise':
        if y > .93 - .30*x + .065*math.sin(11*x):
            return 0x103538
        if y > .66 + .11*math.sin(8*x) + .05*math.cos(17*x):
            return 0x176060
        if y > .51 + .12*math.sin(11*x-1) + .06*math.cos(23*x):
            return 0x409387
        if y > .41 + .13*math.cos(15*x) + .03*math.sin(37*x):
            return 0x89bba0
        if (x-.72)**2*6.25 + (y-.32)**2 < .047:
            return 0xfa633e
        return 0xffe6ae
    if kind == 'stadt':
        if y > .96:
            return 0x262448
        for i, color in reversed(list(enumerate([0xefa774, 0xda5b52, 0x642e56, 0x262448]))):
            block = int(x*18+2.6*i)
            if y > .23 + .16*i + .17*math.sin(block*47+i*3):
                if i == 3 and int(x*108)%3 == 1 and int(y*50)%4 == 2:
                    return 0xffcf73
                return color
        return 0xffd5a5
    if y > .56:
        if abs(x-.35) < .045+(.98-y)*.06 and int(y*90)%3 == 0:
            return 0xffce81
        return [0x6bb2cd, 0x4578b6, 0x33569c, 0x20346c][min(3,int((y-.56)*9))]
    if (x-.35)**2*6.25 + (y-.51)**2 < .07:
        return 0xffce81
    return 0x302a5c if y < .20 else 0x59498b if y < .38 else 0xcc7394


def chunk(name, data):
    return struct.pack('>I',len(data)) + name + data + struct.pack('>I',zlib.crc32(name+data))


def panorama(kind):
    w, h = 800, 320
    rows = [b''.join(landscape(kind,x/w,y/h).to_bytes(3,'big') for x in range(w)) for y in range(h)]
    thumb = (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR',struct.pack('>IIBBBBB',w,h,8,2,0,0,0))
             + chunk(b'IDAT',zlib.compress(b''.join(b'\0'+row for row in rows))) + chunk(b'IEND',b''))
    (root/(kind+'.png')).write_bytes(thumb)
    raw = b''.join(rows)
    # Give the validator and the renderer the same geometry for the image.
    units = u16(1440) * 2
    size = bytes(1) + units + u16(w) + u16(h)
    area = bytes.fromhex('034301 084b0000') + units + bytes.fromhex('094c02') + w.to_bytes(3, 'big') + h.to_bytes(3, 'big')
    position = bytes.fromhex('0117 000000 000000 00002d00 00 000000 000000 00002d00 01')
    environment = (field('d3a8c7') + field('d3a66b',area) + field('d3ac6b',position)
                   + field('d3a6fb',size) + field('d3a9c7'))
    data = bytes.fromhex('70009101ff9409') + size + bytes.fromhex('950203019601189b080001000000080808')
    for start in range(0,len(raw),60000):
        part = raw[start:start+60000]
        data += b'\xfe\x92' + u16(len(part)) + part
    data += bytes.fromhex('93007100')
    return (field('d3a8fb') + environment + b''.join(field('d3eefb',data[i:i+16000]) for i in range(0,len(data),16000))
            + field('d3a9fb'))


def page(lines, image=b''):
    # 400 x 360 points at 300 units per inch.
    geometry = bytes.fromhex('00000bb80bb80006830005dc000000')
    ptx = bytearray()
    for x,y,value in lines:
        ptx += b'\x2b\xd3\x04\xc7' + u16(round(x/.24)) + b'\x04\xd3' + u16(round(y/.24))
        if isinstance(value,int):
            ptx += b'\x07\xe4'+u16(round(value/.24))+b'\x00\x03\x00'
        else:
            ptx += bytes([len(value)+2,0xda])+value.encode('cp500')
    descriptor = field('d3b19b', geometry[:14])
    return (field('d3a8af') + field('d3a8c9') + field('d3a6af',geometry) + descriptor + field('d3a9c9') + image
            + field('d3a89b') + field('d3ee9b',ptx) + field('d3a99b') + field('d3a9af'))


def document(kind, pages):
    name = kind.upper().ljust(8).encode('cp500') + bytes(2)
    (root/(kind+'.afp')).write_bytes(field('d3a8a8',name) + b''.join(pages) + field('d3a9a8'))


def ticket(start, end, times, number):
    return page([(24,188,'N O R D L I N I E'),(296,188,'TICKET  0'+str(number)+'/02'),
                 (24,201,352),(24,226,start),(191,226,'>'),(247,226,end),
                 (24,248,times[0]),(247,248,times[1]),(24,266,352),
                 (24,290,'WAGEN  05     PLATZ  24A     KLASSE  2'),
                 (24,331,'MUSTER  /  NICHT ZUR FAHRT GÜLTIG')], hills)


hills = panorama('reise')
document('reise',[ticket('HANNOVER HBF','HAMBURG HBF',('08.17 Uhr','09.36 Uhr'),1),
                  ticket('HAMBURG HBF','HANNOVER HBF',('17.24 Uhr','18.43 Uhr'),2)])
document('stadt',[page([(24,189,'STADTMUSEUM     /     ABENDPROGRAMM'),(24,205,352),
                        (24,232,'17.00     Architektur der Moderne'),
                        (24,255,'18.30     Stadt im Wandel'),
                        (24,278,'20.00     Nachtfotografie'),(24,298,352),
                        (24,328,'EINTRITT FREI                  MUSTER')],panorama('stadt'))])
sea = panorama('meer')


def report(i):
    values = [10+(i*f)%21 for f in (7,11,13,17)]
    lines = [(24,30,'KÜSTENSTATION  /  MESSREIHE'),(306,30,f'{i:04d} / 1000'),(24,48,352)]
    if i==1:
        lines = [(24,189,'KÜSTENSTATION  /  MESSREIHE'),(306,189,'0001 / 1000'),(24,202,352)]
    y = 225 if i==1 else 80
    for j,value in enumerate(values):
        lines.extend([(24,y,f'{j*6:02d}.00'),(85,y-3,value*7),(321,y,f'{value} km/h')])
        y+=22
    return page(lines+[(24,332,'WINDGESCHWINDIGKEIT  /  SIMULATION')], sea if i==1 else b'')


# Group the measurements without adding printable marks. The contents panel
# can show the block ranges even when names and tags remain hidden.
def series():
    for block in range(10):
        first = 100*block + 1
        name = f'BLOCK {block+1:02d}'.encode('cp500')
        yield field('d3a8ad',name)
        key = 'Messungen'.encode('cp500')
        value = f'{first:04d} bis {first+99:04d}'.encode('cp500')
        yield field('d3a090', bytes([4+len(key),2,11,0]) + key + bytes([4+len(value),54,0,0]) + value)
        for i in range(first, first+100):
            yield report(i)
        yield field('d3a9ad',name)


document('meer', series())
