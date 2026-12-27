#!/usr/bin/env python3
"""Decrypts the installed Badlion Client's BLClient.dat into a plain jar, for the badlionDiff harness only.

Usage: badlion-decode.py <out.jar>

BLClient.dat is an AES archive whose entries are AES-encrypted class files. The keys aren't stored anywhere: they are
derived at run time from the installed launcher's libbadlion_js.dylib, by evaluating the few instructions that build the
key/IV strings before its SetEncodedKey/SetEncodedIV calls (otool disassembly, a tiny register/memory interpreter). The
keys are never printed or written; only the decrypted jar is, to the path given (the harness keeps it in build/).
Exits 2 (with a note) when Badlion or its launcher isn't installed. macOS only (otool, CommonCrypto).
"""
import ctypes, io, re, subprocess, sys, zipfile
from pathlib import Path

HOME = Path.home()
LAUNCHERS = [
    Path('/Applications/Badlion Client.app'),
    HOME / 'Applications/Badlion Client.app',
    HOME / '.lunarclient/launcher-cache/Badlion Client/Badlion Client.app',
]
DAT = HOME / 'Library/Application Support/minecraft/versions/BLClient/PRODUCTION4/1.8.9/BLClient.dat'
# The two key-building functions' address ranges in libbadlion_js.dylib (classes, then the archive).
CLASS_RANGE, ARCHIVE_RANGE = (0x3640, 0x39b0), (0x3d98, 0x4210)


def params(dis, start, end):
    r = {'sp': 0x10000}
    mem = {}
    found = {}

    def val(s):
        s = s.strip()
        return int(s[1:], 0) if s.startswith('#') else r.get(s.replace('w', 'x', 1), 0)

    def read(addr, n):
        return sum(mem.get(addr + i, 0) << (i * 8) for i in range(n))

    def write(addr, v, n):
        for i in range(n):
            mem[addr + i] = (v >> (8 * i)) & 255

    def cstring(addr):
        return bytes(mem.get(addr + i, 0) for i in range(128)).split(b'\0')[0]

    for line in dis.splitlines():
        m = re.match(r'([0-9a-f]{16})\s+(\S+)\s+(.*)', line)
        if not m or not start <= int(m[1], 16) <= end:
            continue
        op = m[2]
        a = m[3].split(';')[0].strip()
        args = [s.strip() for s in a.split(',')]
        if op == 'mov':
            r[args[0].replace('w', 'x', 1)] = val(args[1])
        elif op == 'movk':
            reg = args[0].replace('w', 'x', 1)
            shift = int(args[2].split('#')[1]) if len(args) > 2 else 0
            r[reg] = (r.get(reg, 0) & ~(65535 << shift)) | (val(args[1]) << shift)
        elif op in ('add', 'sub'):
            r[args[0]] = val(args[1]) + (1 if op == 'add' else -1) * val(args[2])
        elif op == 'eor.16b':
            r[args[0].replace('v', 'q')] = r.get(args[1].replace('v', 'q'), 0) ^ r.get(args[2].replace('v', 'q'), 0)
        elif op in ('str', 'stp', 'ldr', 'ldp', 'stur', 'ldur'):
            mm = re.match(r'(.*), \[([^\]]+)\]', a)
            if not mm:
                continue
            regs = mm[1].split(', ')
            parts = mm[2].split(', ')
            addr = val(parts[0]) + (val(parts[1]) if len(parts) > 1 else 0)
            for reg in regs:
                n = 16 if reg.startswith('q') else 4 if reg.startswith('w') else 8
                reg = reg.replace('w', 'x', 1)
                if op.startswith('st'):
                    write(addr, r.get(reg, 0), n)
                else:
                    r[reg] = read(addr, n)
                addr += n
        elif op == 'bl':
            for name in ['SetEncodedKey', 'SetEncodedIV']:
                if name in a:
                    found[name] = cstring(r['x1'])
    if set(found) != {'SetEncodedKey', 'SetEncodedIV'}:
        raise SystemExit('badlion-decode: the launcher library changed; key derivation failed')
    return found


_crypt = None


def decrypt(data, p):
    global _crypt
    if _crypt is None:
        lib = ctypes.CDLL('/usr/lib/system/libcommonCrypto.dylib')
        _crypt = lib.CCCrypt
        _crypt.argtypes = [ctypes.c_int, ctypes.c_int, ctypes.c_int, ctypes.c_void_p, ctypes.c_size_t, ctypes.c_void_p,
                           ctypes.c_void_p, ctypes.c_size_t, ctypes.c_void_p, ctypes.c_size_t,
                           ctypes.POINTER(ctypes.c_size_t)]
    key = bytes.fromhex(p['SetEncodedKey'].decode())
    iv = bytes.fromhex(p['SetEncodedIV'].decode())
    out = ctypes.create_string_buffer(len(data) + 16)
    n = ctypes.c_size_t()
    # kCCDecrypt, kCCAlgorithmAES, kCCOptionPKCS7Padding (CBC)
    if _crypt(1, 0, 1, key, len(key), iv, data, len(data), out, len(out), ctypes.byref(n)):
        raise ValueError('AES failure')
    return out.raw[:n.value]


def main():
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    lib = next((l / 'Contents/native-modules/libbadlion_js.dylib' for l in LAUNCHERS
                if (l / 'Contents/native-modules/libbadlion_js.dylib').is_file()), None)
    if lib is None or not DAT.is_file():
        print('badlion-decode: Badlion Client (launcher and 1.8.9 game) isn\'t installed')
        sys.exit(2)
    dis = subprocess.check_output(['otool', '-tvV', str(lib)], text=True)
    classes, archive = params(dis, *CLASS_RANGE), params(dis, *ARCHIVE_RANGE)
    plain = decrypt(DAT.read_bytes(), archive)
    out = Path(sys.argv[1])
    out.parent.mkdir(parents=True, exist_ok=True)
    tmp = out.with_suffix('.tmp')
    with zipfile.ZipFile(io.BytesIO(plain)) as z, zipfile.ZipFile(tmp, 'w', zipfile.ZIP_DEFLATED) as o:
        for n in z.namelist():
            data = z.read(n)
            if data and not n.endswith('/'):
                try:
                    data = decrypt(data, classes)
                except ValueError:
                    pass  # resources stored in the clear
            o.writestr(n, data)
    tmp.replace(out)
    print('badlion-decode: wrote', out.name)


if __name__ == '__main__':
    main()
