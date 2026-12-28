from pathlib import Path
import csv, subprocess, hashlib
out=Path('target/cases')
out.mkdir(parents=True,exist_ok=True)
with open('tools/compatibility/rafptor.tsv') as handle:
    for row in csv.DictReader(handle, delimiter='\t'):
        url=row['source']
        assert url.startswith('https://raw.githubusercontent.com/')
        owner,repo,rev,path=url.split('/',3)[-1].split('/',3)
        assert owner+'/'+repo in ('apache/xmlgraphics-fop','yan74/afplib','audreyt/parse-afp')
        assert path.endswith('.afp') and len(rev)==40
        result=subprocess.run(['gh','api','-H','Accept: application/vnd.github.raw+json',f'repos/{owner}/{repo}/contents/{path}?ref={rev}'],capture_output=True,timeout=25)
        data=result.stdout
        if result.returncode or hashlib.sha256(data).hexdigest()!=row['sha256']:
            data=subprocess.check_output(['curl','-fsSL','--max-time','20','--max-filesize','1048576',url])
        assert len(data)==int(row['bytes']) and hashlib.sha256(data).hexdigest()==row['sha256']
        (out/row['name']).write_bytes(data)
print('Verified',len(list(out.glob("*.afp"))),'upstream SHA-256 digests')
