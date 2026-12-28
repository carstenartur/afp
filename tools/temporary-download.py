from pathlib import Path
import subprocess, hashlib, json, urllib.request
out = Path('target/cases')
out.mkdir(parents=True,exist_ok=True)
def get(url,limit):
    with urllib.request.urlopen(url,timeout=20) as stream:
        data=stream.read(limit+1)
    if len(data)>limit: raise ValueError("size")
    return data
def tree(repo,revision):
    x=json.loads(subprocess.check_output(['gh','api',f'repos/{repo}/git/trees/{revision}?recursive=1']))
    if x['truncated']: raise ValueError('incomplete tree')
    return {i['path']:i['sha'] for i in x['tree'] if i['type']=='blob' and i['path'].lower().endswith('.afp')}
pinned={'afplib':('yan74/afplib','770eec9e745199cee5c69fddfaae595defa9e59f'),
        'fop':('apache/xmlgraphics-fop','4029fff9b470f11e8b7b9ee3dedb28888bf261f8'),
        'parseafp':('audreyt/parse-afp','591fe04f209a2c3bb8a367e4f856043a443b9373')}
reference=tree('aiskool/rafptor','5054d9338b8f327da57cd67466dc7b92c90b0522')
sizes={"afplib_ende":368655,"afplib_start":368661,"afplib_C0X00006":151928,"afplib_IPDSpan":5239,"afplib_asciiAndEbcdicComment":207,"afplib_asciiComment":50,"afplib_bim":260651,"afplib_cs":425,"afplib_fnirg10":57609,"afplib_hello":61,"afplib_repeatingGroupVariableLength":369,"afplib_unknownSF":359,"fop_F1SAMPLE":834,"fop_expected_named_resource":21494,"fop_expected_resource":21511,"fop_resource_any_name":15613,"fop_resource_name_match":15619,"fop_resource_name_mismatch":15617,"fop_resource_no_end_name":15611,"parseafp_in":752}
for group,(repo,revision) in pinned.items():
    orig=tree(repo,revision)
    for name,size in sizes.items():
        if not name.startswith(group+'_'): continue
        blob=reference.get('src/converter/src/test/resources/afp-corpus/'+name+'.afp')
        matches=[p for p,sha in orig.items() if sha==blob and p.rsplit('/',1)[-1].lower()==name.split('_',1)[1].lower()+'.afp']
        if not matches:
            print("NO_MATCH",name,blob,[p for p in orig if name.split('_',1)[1].lower() in p.lower()][:3])
            continue
        path=matches[0]
        data=get(f'https://raw.githubusercontent.com/{repo}/{revision}/{path}',size)
        if len(data)!=size or hashlib.sha1(f'blob {size}\0'.encode()+data).hexdigest()!=blob: raise ValueError(name)
        print("PIN",name,path,hashlib.sha256(data).hexdigest(),flush=True)
        (out/(name+'.afp')).write_bytes(data)
