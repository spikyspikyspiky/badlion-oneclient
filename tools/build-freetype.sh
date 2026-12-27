#!/usr/bin/env bash
# Builds the mod's FreeType library (FreeType 2.13.2, the version Badlion's libfreetype-jni links statically, plus the
# flat shim tools/native/blft.c) from source for every bundled platform, into src/main/resources/natives/<os-arch>/:
#   macos-aarch64, macos-x86_64   libblft.dylib   Xcode clang, macOS 11.0 minimum (as dav1d, tools/build-dav1d.sh)
#   linux-x86_64                  libblft.so      zig cc, glibc 2.17
#   windows-x86_64                blft.dll        zig cc, MinGW ABI (no MSVC runtime needed beyond msvcrt)
# FreeType is built with its default configuration (all default modules, default ftoption.h: built-in zlib for WOFF,
# no bzip2/png/harfbuzz/brotli), the same rendering code paths as a default build.
#
# Requires: Xcode command-line tools (clang), zig (brew install zig) for Linux and Windows.
# Usage: tools/build-freetype.sh
set -euo pipefail

FT_VERSION=2.13.2
FT_SHA256=12991c4e55c506dd7f9b765933e62fd2be2e06d421505d7950a132e4f1bb484d  # freetype-2.13.2.tar.xz
REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
RES="$REPO_ROOT/src/main/resources/natives"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

curl -fsSL "https://download.savannah.gnu.org/releases/freetype/freetype-$FT_VERSION.tar.xz" -o "$WORK/ft.tar.xz"
echo "$FT_SHA256  $WORK/ft.tar.xz" | shasum -a 256 -c - || { echo "freetype tarball hash mismatch"; exit 1; }
tar -xJf "$WORK/ft.tar.xz" -C "$WORK"
FT="$WORK/freetype-$FT_VERSION"

# docs/INSTALL.ANY's file list for the default module set (include/freetype/config/ftmodule.h).
SOURCES=(
  base/ftsystem.c base/ftinit.c base/ftdebug.c base/ftbase.c base/ftbbox.c base/ftglyph.c base/ftbitmap.c
  base/ftmm.c base/ftsynth.c base/fttype1.c base/ftfstype.c base/ftgasp.c base/ftpatent.c
  autofit/autofit.c truetype/truetype.c type1/type1.c cff/cff.c cid/type1cid.c pfr/pfr.c type42/type42.c
  winfonts/winfnt.c pcf/pcf.c bdf/bdf.c psaux/psaux.c psnames/psnames.c pshinter/pshinter.c sfnt/sfnt.c
  smooth/smooth.c raster/raster.c sdf/sdf.c svg/svg.c gzip/ftgzip.c lzw/ftlzw.c
)
FILES=("$REPO_ROOT/tools/native/blft.c")
for s in "${SOURCES[@]}"; do FILES+=("$FT/src/$s"); done
COMMON=(-O2 -fvisibility=hidden -DFT2_BUILD_LIBRARY -I"$FT/include")

build() {
  local dir="$1" name="$2"; shift 2
  mkdir -p "$RES/$dir"
  echo "==> $dir/$name"
  "$@" "${COMMON[@]}" -shared -o "$RES/$dir/$name" "${FILES[@]}"
}

for arch in arm64 x86_64; do
  dir=macos-aarch64; [ "$arch" = x86_64 ] && dir=macos-x86_64
  build "$dir" libblft.dylib clang -arch "$arch" -mmacosx-version-min=11.0 -install_name @rpath/libblft.dylib
  codesign -s - -f "$RES/$dir/libblft.dylib"
  otool -l "$RES/$dir/libblft.dylib" | awk '/LC_BUILD_VERSION/{f=1} f&&/minos/{print "    minos "$2; f=0}'
done
build linux-x86_64 libblft.so zig cc -target x86_64-linux-gnu.2.17 -fPIC -s
build windows-x86_64 blft.dll zig cc -target x86_64-windows-gnu -s
rm -f "$RES/windows-x86_64/"*.lib "$RES/windows-x86_64/"*.pdb
cp "$FT/docs/FTL.TXT" "$REPO_ROOT/licenses/freetype-FTL.txt"
echo "==> Done"
