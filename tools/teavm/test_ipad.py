"""Open the deployed site in Apple's iPad simulator and check the visible ticket."""
import json
import subprocess
import sys
import time
from PIL import Image


def sim(*args):
    start = time.monotonic()
    try:
        return subprocess.check_output(['xcrun','simctl',*args],text=True,timeout=180)
    finally:
        print(f'simctl {args[0]} took {time.monotonic()-start:.1f}s', flush=True)


devices = json.loads(sim('list','devices','available','-j'))['devices']
ipads = [(runtime,device) for runtime,items in devices.items() if '.iOS-' in runtime
         for device in items if device['name'].startswith('iPad')]
runtime,device = max(ipads,key=lambda pair:tuple(map(int,pair[0].split('iOS-')[1].split('-'))))
print(runtime,device['name'],flush=True)
udid = device['udid']
sim('bootstatus',udid,'-b')
# A booted simulator can still be cold when the first URL is handed off.
# Start Mobile Safari separately. Only open the deployed URL once.
try:
    sim('launch',udid,'com.apple.mobilesafari')
except (subprocess.CalledProcessError, subprocess.TimeoutExpired) as error:
    if isinstance(error, subprocess.CalledProcessError) and error.returncode != 60:
        raise
    print('Safari launch timed out. Checking URL delivery separately.', flush=True)
try:
    sim('openurl',udid,sys.argv[1])
except (subprocess.CalledProcessError, subprocess.TimeoutExpired):
    # Preserve the screen at failure as well as the original exit status.
    try:
        sim('io',udid,'screenshot','ipad.png')
    except subprocess.SubprocessError as capture:
        print('Screenshot unavailable', capture, flush=True)
    raise
for attempt in range(15):
    time.sleep(4)
    sim('io',udid,'screenshot','ipad.png')
    with Image.open('ipad.png') as shot:
        image = shot.convert('RGB')
        # Preserve small ticket text on the 13-inch iPad's two-column layout.
        # At 600 pixels the downsampled strokes blend into the paper.
        image.thumbnail((1200,1200))
        # Locate the large cream skyline, separate from the small gallery icon.
        pixels = image.load()
        w,h = image.size
        sky = []
        for y in range(h):
            for x in range(w):
                r,g,b = pixels[x,y]
                if r>235 and 205<g<246 and 140<b<202:
                    sky.append(y*w+x)
        if len(sky)<w*h*.012:
            continue
        row = sorted(i//w for i in sky)[len(sky)//2]
        cols = [i%w for i in sky if i//w==row]
        left,right = min(cols),max(cols)
        if right-left<w*.35:
            continue
        # The ticket contains black text and two long horizontal rules below the art.
        rows = [[pixels[x,y] for x in range(left,right)] for y in range(row,h)]
        paper = [line for line in rows if sum(min(c)>235 for c in line)>.75*len(line)]
        if len(paper)>h*.09 and sum(any(max(c)<155 for c in line) for line in paper)>8:
            print('Visible AFP ticket with panorama and printed content',image.size,flush=True)
            break
else:
    raise AssertionError('No rendered ticket in iPad Safari screenshot')
