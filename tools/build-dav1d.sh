#!/usr/bin/env bash
# Builds libdav1d from source for every bundled platform into src/main/resources/natives/<os-arch>/:
#   macos-aarch64, macos-x86_64   libdav1d.dylib   Xcode clang, macOS 11.0 minimum (the Homebrew bottle we shipped
#                                                  first was built for macOS 26 and dlopen refused it on older systems)
#   linux-x86_64                  libdav1d.so      zig cc, glibc 2.17
#   windows-x86_64                dav1d.dll        zig cc, MinGW ABI
#
# Requires: a C compiler (Xcode CLT), ninja, python3 (a meson venv is created automatically), nasm (x86_64 asm), and
# zig (brew install zig) for Linux and Windows.
#
# Usage:  [ONLY=macos|zig] tools/build-dav1d.sh [DAV1D_VERSION DAV1D_SHA256]      (default 1.5.3 with its pinned hash)
set -euo pipefail

DAV1D_VERSION="${1:-1.5.3}"
# sha256 of dav1d-1.5.3.tar.bz2 from code.videolan.org (the same pin as Homebrew's dav1d formula). Another version
# needs its own hash as the second argument.
if [ "$DAV1D_VERSION" = "1.5.3" ]; then
  DAV1D_SHA256="${2:-e099f53253f6c247580c554d53a13f1040638f2066edc3c740e4c2f15174ce22}"
else
  DAV1D_SHA256="${2:?pass the release tarball sha256 for dav1d $DAV1D_VERSION}"
fi
MACOS_MIN="11.0"
REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
RES="$REPO_ROOT/src/main/resources/natives"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

echo "==> Building dav1d $DAV1D_VERSION for macOS $MACOS_MIN+ in $WORK"

# A throwaway venv just for meson (Homebrew's python refuses system-wide pip installs, PEP 668).
python3 -m venv "$WORK/venv"
"$WORK/venv/bin/pip" install --quiet --upgrade pip meson
MESON="$WORK/venv/bin/meson"

# Fetch the exact dav1d release tarball from the videolan mirror and check its pinned sha256.
SRC="$WORK/dav1d"
curl -fsSL "https://code.videolan.org/videolan/dav1d/-/archive/$DAV1D_VERSION/dav1d-$DAV1D_VERSION.tar.bz2" -o "$WORK/dav1d.tar.bz2"
echo "$DAV1D_SHA256  $WORK/dav1d.tar.bz2" | shasum -a 256 -c - || { echo "dav1d tarball hash mismatch"; exit 1; }
mkdir -p "$SRC"
tar -xjf "$WORK/dav1d.tar.bz2" -C "$SRC" --strip-components=1

build_arch() {
  local arch="$1" out_subdir="$2"
  if [ "$arch" = "x86_64" ] && ! command -v nasm >/dev/null 2>&1; then
    echo "==> Skipping x86_64 (nasm not installed; 'brew install nasm' to enable it)"
    return 0
  fi
  local b="$WORK/build-$arch"
  local flags="-arch $arch -mmacosx-version-min=$MACOS_MIN"
  local cross=()
  # When building for an arch other than the host's, meson needs a cross file so it selects that cpu's code paths
  # (otherwise it compiles the host's asm under -arch <other> and fails). The compiler is clang with -arch <arch>.
  if [ "$arch" != "$(uname -m)" ]; then
    local cpu_family="$arch"; [ "$arch" = "arm64" ] && cpu_family="aarch64"
    local cf="$WORK/cross-$arch.ini"
    cat > "$cf" <<EOF
[binaries]
c = ['clang', '-arch', '$arch']
cpp = ['clang++', '-arch', '$arch']
ar = 'ar'
strip = 'strip'
$( command -v nasm >/dev/null 2>&1 && echo "nasm = 'nasm'" )
[host_machine]
system = 'darwin'
cpu_family = '$cpu_family'
cpu = '$arch'
endian = 'little'
EOF
    cross=(--cross-file "$cf")
  fi
  echo "==> meson setup ($arch)"
  CFLAGS="$flags" LDFLAGS="$flags" "$MESON" setup "$b" "$SRC" ${cross[@]+"${cross[@]}"} \
    --buildtype release --default-library shared \
    -Denable_tools=false -Denable_tests=false \
    -Dc_args="$flags" -Dc_link_args="$flags"
  ninja -C "$b"
  local dylib
  dylib="$(find "$b/src" -name 'libdav1d.*.dylib' | head -1)"
  test -n "$dylib" || { echo "no dylib produced for $arch"; exit 1; }
  # Fix the install name so it loads by the name libraryLookup passes (a plain file path), and ad-hoc sign it.
  install_name_tool -id "@rpath/libdav1d.dylib" "$dylib"
  codesign -s - -f "$dylib"
  mkdir -p "$RES/$out_subdir"
  cp "$dylib" "$RES/$out_subdir/libdav1d.dylib"
  echo "==> Wrote $out_subdir/libdav1d.dylib"
  otool -l "$RES/$out_subdir/libdav1d.dylib" | awk '/LC_BUILD_VERSION/{f=1} f&&/minos/{print "    minos "$2; f=0}'
}

# ONLY=macos or ONLY=zig builds just that group.
if [ "${ONLY:-}" != zig ]; then
  build_arch arm64 macos-aarch64
  build_arch x86_64 macos-x86_64
fi

# Linux and Windows x64 with zig cc as the cross compiler (nasm assembles the x86_64 asm for ELF/Win64).
build_zig() {
  local target="$1" system="$2" out_subdir="$3" out_name="$4"
  local b="$WORK/build-$out_subdir" cf="$WORK/cross-$out_subdir.ini"
  cat > "$cf" <<EOF2
[binaries]
c = ['zig', 'cc', '-target', '$target']
ar = ['zig', 'ar']
strip = 'strip'
nasm = 'nasm'
[built-in options]
c_link_args = ['-s']
[host_machine]
system = '$system'
cpu_family = 'x86_64'
cpu = 'x86_64'
endian = 'little'
EOF2
  # The Windows DLL's .rc only adds version info, and zig has no GNU windres; leave it out.
  if [ "$system" = windows ]; then sed -i.bak 's/libdav1d_rc_obj = winmod.compile_resources(rc_file)//' "$SRC/src/meson.build"; fi
  echo "==> meson setup ($out_subdir)"
  "$MESON" setup "$b" "$SRC" --cross-file "$cf" --buildtype release --default-library shared \
    -Denable_tools=false -Denable_tests=false
  ninja -C "$b"
  local lib
  if [ "$system" = windows ]; then lib="$(find "$b/src" -type f -name '*.dll' | head -1)"; else lib="$(find "$b/src" -type f -name 'libdav1d.so.*.*.*' | head -1)"; fi
  test -n "$lib" || { echo "no library produced for $out_subdir"; exit 1; }
  mkdir -p "$RES/$out_subdir"
  cp "$lib" "$RES/$out_subdir/$out_name"
  echo "==> Wrote $out_subdir/$out_name"
}

if [ "${ONLY:-}" != macos ]; then
  build_zig x86_64-linux-gnu.2.17 linux linux-x86_64 libdav1d.so
  build_zig x86_64-windows-gnu windows windows-x86_64 dav1d.dll
fi

echo "==> Done"
