#!/usr/bin/env bash
set -euo pipefail
root=$PWD
mkdir -p target/ft target/viewer/licenses
cd target/ft
if [[ ! -f ft.tar.gz ]]; then
  curl -fsSL --retry 3 https://download.savannah.gnu.org/releases/freetype/freetype-2.14.1.tar.gz -o ft.tar.gz
fi
echo '174d9e53402e1bf9ec7277e22ec199ba3e55a6be2c0740cb18c0ee9850fc8c34  ft.tar.gz' | sha256sum -c
tar xzf ft.tar.gz
cd freetype-2.14.1
# Compile only sfnt, Type 1 and smooth rendering. No system font or compressed container access.
sed -i -E '/^#define FT_CONFIG_OPTION_(USE_ZLIB|USE_LZW|MAC_FONTS|SVG|ENVIRONMENT_PROPERTIES)/d' include/freetype/config/ftoption.h
sed -i -E '/FT_USE_MODULE/ { / (tt_driver|cff_driver|t1_driver|sfnt_module|psaux_module|psnames_module|pshinter_module|ft_smooth_renderer)_class /!d; }' include/freetype/config/ftmodule.h
# Abort this WASM call on a failed validator instead of unwinding a C stack.
sed -i -E "s/^#define ft_longjmp .*/#define ft_longjmp(b,v) __builtin_trap()/;s/^#define ft_setjmp.*/#define ft_setjmp(b) 0/" include/freetype/config/ftstdlib.h
out="$root/target/viewer"
python3 -m ziglang cc -target wasm32-wasi -mllvm -wasm-enable-sjlj -mexception-handling -mexec-model=reactor -Oz -g0 -DNDEBUG -DFT2_BUILD_LIBRARY -Iinclude -Isrc/base \
  src/base/{ftbase,ftbitmap,ftfstype,ftinit,ftsystem,ftdebug,ftmm,md5}.c src/{truetype/truetype,cff/cff,type1/type1,sfnt/sfnt,psaux/psaux,psnames/psnames,pshinter/pshinter,smooth/smooth}.c \
  "$root/tools/teavm/fonts.c" -Wl,--max-memory=134217728 -o "$out/fonts.wasm"
lib=$(python3 -c 'import ziglang,os;print(os.path.dirname(ziglang.__file__))')/lib/libc
{
  cat docs/FTL.TXT
  sed -n '9,31p' src/base/fthash.c
  head -n 22 src/base/md5.c
  cat "$lib/wasi/libc-bottom-half/cloudlibc/LICENSE"
  head -n 6 "$lib/wasi/emmalloc/emmalloc.c"
  echo "This build disables unused modules and makes validator failures trap in WASM."
  cat "$lib/musl/COPYRIGHT" "$lib/wasi/LICENSE" "$lib/wasi/LICENSE-MIT" "$lib/wasi/LICENSE-APACHE" "$lib/wasi/LICENSE-APACHE-LLVM"
} > "$out/licenses/FreeType.txt"
