#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Build data/ar_sa.csv for the Arabic translation of Monster Girl Encounters.

The CSV stores SHAPED (contextual presentation forms) text in LOGICAL order;
the game reorders each wrapped display line with a small UBA implementation
in data/scripts/arabic_rtl.lua (added by tools/make_files.py).

Pipeline:
  translations/batch*.json  ->  merge with original/en_us.json (key order)
  validate: every key present, tag multiset identical, balanced color nesting,
            no double quotes, no bare commas, no CR
  per text: map glyphs missing from DejaVuSans (》 U+300B, ～ U+FF5E) to
            supported equivalents, then arabic_reshaper.reshape on the text
            (tags are non-Arabic so they pass through untouched)
  emit CSV (UTF-8 BOM, CRLF, header Key,Text,Notes)
"""
import json, re, sys, os, io

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)

import arabic_reshaper

TAG_RE = re.compile(r'<[^>]+>')

# Characters DejaVuSans lacks but the pixel fonts had: map to equivalents.
#  》 U+300B (narration opener)  ->  » U+00BB  (mirrored by the UBA in RTL to «)
#  ～ U+FF5E (moan tilde)        ->  ~ U+007E
CHAR_MAP = {
    '\u300b': '\u00bb',
    '\u300a': '\u00ab',
    '\uff5e': '~',
}

def shape_text(text: str) -> str:
    for a, b in CHAR_MAP.items():
        text = text.replace(a, b)
    # tags contain no Arabic letters, so the reshaper leaves them alone
    return arabic_reshaper.reshape(text)

def load_originals():
    with open(os.path.join(ROOT, 'original', 'en_us.json'), encoding='utf-8') as f:
        return json.load(f)

def load_translations():
    merged = {}
    tdir = os.path.join(ROOT, 'translations')
    files = sorted(f for f in os.listdir(tdir) if re.fullmatch(r'batch\d+\.json', f))
    if not files:
        sys.exit('no translation batches found')
    for fn in files:
        with open(os.path.join(tdir, fn), encoding='utf-8') as f:
            merged.update(json.load(f))
    return merged

def validate(orig, tr):
    errors = []
    keys = [e['key'] for e in orig]
    orig_map = {e['key']: e['text'] for e in orig}
    missing = [k for k in keys if k not in tr]
    extra = [k for k in tr if k not in orig_map]
    if missing:
        errors.append('missing keys: %s' % missing[:20])
    if extra:
        errors.append('extra keys: %s' % extra[:20])
    for k in keys:
        if k not in tr:
            continue
        o, t = orig_map[k], tr[k]
        ot, tt = TAG_RE.findall(o), TAG_RE.findall(t)
        if sorted(ot) != sorted(tt):
            errors.append('tag multiset mismatch %s: %s vs %s' % (k, ot, tt))
        depth = 0
        for tok in tt:
            if tok.startswith('<color='):
                depth += 1
            elif tok == '</color>':
                depth -= 1
            if depth < 0:
                break
        if depth != 0:
            errors.append('unbalanced color tags %s' % k)
        if o.count('\n') != t.count('\n'):
            errors.append('newline mismatch %s' % k)
        if '"' in t:
            errors.append('double quote in %s' % k)
        if ',' in t:
            errors.append('comma in %s' % k)
        if '\r' in t:
            errors.append('CR in %s' % k)
    return errors

def csv_field(s: str) -> str:
    if any(c in s for c in ',"\r\n'):
        return '"' + s.replace('"', '""') + '"'
    return s

def main():
    orig = load_originals()
    tr = load_translations()
    errs = validate(orig, tr)
    if errs:
        print('VALIDATION ERRORS:', len(errs))
        for e in errs[:40]:
            print('  ', e)
        sys.exit(1)
    print('validated %d keys' % len(tr))
    out = io.StringIO()
    out.write('Key,Text,Notes\r\n')
    for e in orig:
        k = e['key']
        v = shape_text(tr[k])
        out.write('%s,%s,%s\r\n' % (csv_field(k), csv_field(v), csv_field('')))
    path = os.path.join(ROOT, 'translations', 'ar_sa.csv')
    with open(path, 'w', encoding='utf-8-sig', newline='') as f:
        f.write(out.getvalue())
    print('wrote', path, os.path.getsize(path), 'bytes')

if __name__ == '__main__':
    main()
