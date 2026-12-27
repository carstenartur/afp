"""Measure pinned xAFP reference overlap for native PDF and count JPEG objects."""
from hashlib import sha256
from pathlib import Path
import sys
import fitz
import numpy as np
from check_xafp import ink,overlap,references,sources

corpus,directory=map(Path,sys.argv[1:])
for name,(pages,digest) in sources.items():
    source=corpus/name
    assert sha256(source.read_bytes()).hexdigest()==digest
    with fitz.open(directory/(name+'.pdf')) as pdf:
        assert len(pdf)==pages
        scores=[]
        check=sha256()
        seen=set()
        count=0
        for n,page in enumerate(pdf,1):
            for image in page.get_images():
                xref=image[0]
                if image[8]=='DCTDecode':
                    seen.add(xref)
                    count+=1
            if n>15:
                continue
            ref=corpus/source.stem/'baseline'/f'{source.stem}-{n}.jpg'
            check.update(ref.read_bytes())
            width,height=[round(x*96/72) for x in (page.rect.width,page.rect.height)]
            bitmap=page.get_pixmap(dpi=96,colorspace=fitz.csGRAY)
            pixels=np.frombuffer(bitmap.samples,dtype=np.uint8).reshape(bitmap.height,bitmap.width)
            scores.append(overlap(pixels[:height,:width]<192,ink(ref,(width,height))))
        assert check.hexdigest()==references[name][1]
        print(name,pages,'unique JPEG objects',len(seen),'page references',count,
              'median PDF/reference IoU',round(float(np.median(scores)),4))
