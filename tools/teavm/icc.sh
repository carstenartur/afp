#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
out="$root/target/viewer"
mkdir -p "$root/target/icc" "$out/licenses"
cd "$root/target/icc"
if [[ ! -f lcms.tar.gz ]]; then
  curl -fsSL --retry 3 https://github.com/mm2/Little-CMS/releases/download/lcms2.20/lcms2-2.20.tar.gz -o lcms.tar.gz.tmp
  mv lcms.tar.gz.tmp lcms.tar.gz
fi
echo '18ff5504fa9cc8a2b1f3591180d90ead16c8a2ea78e530523b46eab70e1ca6b9  lcms.tar.gz' | sha256sum -c
tar xzf lcms.tar.gz lcms2-2.20/{src,include,LICENSE}
cd lcms2-2.20
# Only the MIT core. No plugins, sample programs, CGATS or PostScript generators.
python3 -m ziglang cc -target wasm32-wasi -mexec-model=reactor -Oz -g0 -DNDEBUG -DCMS_NO_PTHREADS -Iinclude \
  src/cms{alpha,cam02,cnvrt,err,gamma,gmt,half,intrp,io0,io1,lut,md5,mtrx,named,opt,pack,pcs,plugin,samp,types,virt,wtpnt,xform}.c \
  "$root/tools/teavm/icc.c" -Wl,--max-memory=67108864 -o "$out/icc.wasm"
{
  cat LICENSE
  head -n 24 src/cmsxform.c
  echo 'Zig WASI runtime notices are included in FreeType.txt.'
} > "$out/licenses/LittleCMS.txt"
