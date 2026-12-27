"""Validate generated JVM/browser PDFs, or compare the two PostScript outputs."""
import subprocess
import sys
from pathlib import Path
import fitz
import numpy as np


def validate(tool,path):
    report=subprocess.run([tool,'--format','text','-f','2b',str(path)],check=True,
                          capture_output=True,text=True,timeout=300)
    assert any(line.startswith('PASS ') and line.endswith(' 2b') for line in report.stdout.splitlines()),report
    print(report.stdout.strip(),flush=True)


def compare(left,right):
    with fitz.open(left) as a,fitz.open(right) as b:
        assert len(a)==len(b)>0 and not a.is_repaired and not b.is_repaired
        exact=0
        worst=1.
        for n in range(len(a)):
            assert a[n].rect==b[n].rect
            x,y=[np.frombuffer(doc[n].get_pixmap(dpi=96,colorspace=fitz.csGRAY).samples,dtype=np.uint8)
                 for doc in (a,b)]
            if np.array_equal(x,y):
                exact+=1
                continue
            m,k=x<192,y<192
            if (m|k).any():
                worst=min(worst,(m&k).sum()/(m|k).sum())
        print(left.name,len(a),'pages, identical',exact,'minimum IoU',worst,flush=True)
        assert worst>.99


if __name__=='__main__':
    tool,first,second=sys.argv[1:]
    first,second=Path(first),Path(second)
    pairs=[(first,second)] if first.is_file() else [(p,second/p.name) for p in first.glob('*.pdf')]
    assert pairs
    for a,b in pairs:
        validate(tool,a)
        validate(tool,b)
        compare(a,b)
