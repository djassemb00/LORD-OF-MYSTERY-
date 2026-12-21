#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Repack the Arabic-patched Monster Girl Encounters executable.

MGE.exe is a LÖVE 11.5 "fused" game: the first 0xA400 bytes are the LÖVE
runtime, followed by a ZIP archive of the game directory (its EOCD sits at the
very end of the file).  To produce MGE_ar.exe we keep the runtime prefix
byte-for-byte and replace the ZIP with a fresh one built from the pristine game
tree overlaid with mge-ar/patch/game.

Usage:  pack_exe.py --pristine /tmp/mge/game --patch mge-ar/patch/game
                    --exe /tmp/mge/MGE.exe --out mge-ar/pkg/MGE_ar.exe
"""
import argparse, os, sys, zipfile

PREFIX_LEN = 0xA400


def collect_files(pristine, patch):
    """Overlay `patch` on `pristine`; return a sorted list of (arcname, src)."""
    files = {}
    for base, root in (('', pristine), ('', patch)):
        for dirpath, dirnames, filenames in os.walk(root):
            dirnames.sort()
            for fn in sorted(filenames):
                full = os.path.join(dirpath, fn)
                rel = os.path.relpath(full, root).replace(os.sep, '/')
                files[rel] = full if root == patch else files.get(rel, full)
    # second pass to guarantee patch wins regardless of walk order
    for dirpath, dirnames, filenames in os.walk(patch):
        dirnames.sort()
        for fn in sorted(filenames):
            full = os.path.join(dirpath, fn)
            rel = os.path.relpath(full, patch).replace(os.sep, '/')
            files[rel] = full
    return sorted(files.items())


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--pristine', default='/tmp/mge/game')
    ap.add_argument('--patch', required=True)
    ap.add_argument('--exe', default='/tmp/mge/MGE.exe')
    ap.add_argument('--out', required=True)
    ap.add_argument('--prefix-len', type=lambda s: int(s, 0), default=PREFIX_LEN)
    args = ap.parse_args()

    with open(args.exe, 'rb') as f:
        head = f.read(args.prefix_len)
    if len(head) != args.prefix_len:
        raise SystemExit('executable is shorter than the %#x byte LÖVE prefix' % args.prefix_len)

    files = collect_files(args.pristine, args.patch)
    os.makedirs(os.path.dirname(os.path.abspath(args.out)), exist_ok=True)
    tmp = args.out + '.tmp'
    with zipfile.ZipFile(tmp, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        # keep directory entries like the original archive (stored, trailing /)
        dirs = set()
        for arc, _src in files:
            parts = arc.split('/')[:-1]
            for i in range(1, len(parts) + 1):
                dirs.add('/'.join(parts[:i]) + '/')
        for d in sorted(dirs):
            zi = zipfile.ZipInfo(d)
            zi.external_attr = 0x10
            zi.compress_type = zipfile.ZIP_STORED
            z.writestr(zi, b'')
        for arc, src in files:
            z.write(src, arc)

    with open(args.out, 'wb') as out:
        out.write(head)
        with open(tmp, 'rb') as zf:
            while True:
                chunk = zf.read(1 << 20)
                if not chunk:
                    break
                out.write(chunk)
    os.remove(tmp)
    print('wrote %s (%d bytes, %d files)' % (args.out, os.path.getsize(args.out), len(files)))

    # sanity: the produced file must open as a zip at the prefix offset
    with open(args.out, 'rb') as f:
        f.seek(args.prefix_len)
        data = f.read()
    import io
    with zipfile.ZipFile(io.BytesIO(data)) as z:
        bad = z.testzip()
        if bad:
            raise SystemExit('corrupt entry in output archive: %s' % bad)
        names = set(z.namelist())
    for must in ('conf.lua', 'main.lua', 'data/ar_sa.csv', 'data/fonts/ar.ttf',
                 'data/scripts/arabic_rtl.lua', 'engine/components/text.lua',
                 'data/scenes/main.json', 'data/scenes/tooltip.json'):
        if must not in names:
            raise SystemExit('output archive missing %s' % must)
    print('verified: zip opens after %#x-byte prefix, %d entries' % (args.prefix_len, len(names)))


if __name__ == '__main__':
    main()
