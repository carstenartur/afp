"""Check actual PDF output on white paper at four samples per point."""
from PIL import Image
import subprocess
import sys

for renderer in sys.argv[1:]:
    for kind,x in [('sweep',5),('linear',14),('radial',21),('nested',5),('solid',5)]:
        src = f'target/print-{kind}.svg'
        dst = f'target/{renderer}-{kind}'
        pdf = dst+'.pdf'
        if renderer=='inkscape':
            cmd = ['inkscape',src,'--export-filename='+pdf]
        else:
            assert renderer=='rsvg-convert'
            cmd = [renderer,'-f','pdf','-o',pdf,src]
        subprocess.run(cmd,check=True,timeout=30)
        subprocess.run(['pdftoppm','-singlefile','-r','288','-x','144','-y','227',
                        '-W','29','-H','51','-png',pdf,dst],check=True,timeout=30)
        color = Image.open(dst+'.png').convert('RGB').getpixel((x,25))
        print(renderer,kind,color)
        expected = {'solid':(0,0,255),'nested':(127,127,255)}.get(kind,(128,96,223))
        assert all(abs(a-b)<20 for a,b in zip(color,expected)), (renderer,kind,color)
