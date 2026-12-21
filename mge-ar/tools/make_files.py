#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Generate the patched game files under mge-ar/patch/game/.

Usage:  make_files.py --pristine /tmp/mge/game --out mge-ar/patch/game

Changes (Arabic support only):
  data/scripts/arabic_rtl.lua        (pre-existing) runtime BiDi + wrapping module
  data/fonts/ar.ttf                  (pre-existing) DejaVuSans copy
  data/scripts/init.lua                   default fonts -> Arabic font; register + select ar_sa
  engine/components/text.lua              RTL rendering path (wrap/bidi/typewriter)
  data/scripts/dialogue/dialogue_text.lua Arabic sentence-end punctuation
  conf.lua                                defaultFont + Arabic window title

Background: the bundled pixel fonts 12.ttf / 20.ttf contain ZERO Arabic
codepoints (checked with fontTools), so DejaVuSans is shipped as
data/fonts/ar.ttf and registered as the default font for every text size.
"""
import argparse, json, os, re, sys

AR_FONT = 'data/fonts/ar.ttf'
AR_CSV = 'data/ar_sa.csv'


def read(path):
    with open(path, 'rb') as f:
        return f.read().decode('utf-8')


def write(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'wb') as f:
        f.write(text.encode('utf-8'))


def replace_once(text, old, new, label):
    n = text.count(old)
    if n != 1:
        raise SystemExit('patch %s: expected exactly 1 match, found %d' % (label, n))
    return text.replace(old, new, 1)


# ---------------------------------------------------------------------------
# engine/components/text.lua : RTL rendering path
# ---------------------------------------------------------------------------
def patch_text(t):
    old = "local _persist = engine.require('engine/components/persistent_data.lua')\r\n"
    new = ("local _persist = engine.require('engine/components/persistent_data.lua')\r\n"
           "local _arabicRtl = engine.require('data/scripts/arabic_rtl.lua')\r\n")
    t = replace_once(t, old, new, 'text require')

    helper = (
        "-- ARABIC PATCH: RTL rendering helpers -------------------------------------\r\n"
        "-- The Arabic CSV is SHAPED Arabic (presentation forms) stored in LOGICAL\r\n"
        "-- order.  For any string containing Arabic we wrap lines in logical order\r\n"
        "-- with the active font's advances, reorder each display line with the UBA\r\n"
        "-- (data/scripts/arabic_rtl.lua) and rebuild LOVE's colored-string list so\r\n"
        "-- colours and the typewriter reveal (which counts logical characters) stay\r\n"
        "-- attached to the right characters.  Lines are separated by '\\n' and the\r\n"
        "-- result is passed to Text:setf with the original wrap width and alignment:\r\n"
        "-- LOVE then lays the already-ordered lines out exactly like the original\r\n"
        "-- engine lays out English lines.\r\n"
        "local function _rtlLineLimit()\r\n"
        "    if _wrapText then\r\n"
        "        local limit = _wrapAmount - 1\r\n"
        "        if limit < 1 then\r\n"
        "            limit = 1\r\n"
        "        end\r\n"
        "        return limit\r\n"
        "    end\r\n"
        "    return 1e9\r\n"
        "end\r\n"
        "\r\n"
        "local function _buildRtlSegments()\r\n"
        "    local cps = {}\r\n"
        "    local cols = {}\r\n"
        "    local count = 0\r\n"
        "    local parsedCount = #_parsedText\r\n"
        "    for i = 1, parsedCount, 2 do\r\n"
        "        local col = _parsedText[i]\r\n"
        "        local chunk = _parsedText[i + 1]\r\n"
        "        if type(chunk) == 'string' and chunk ~= '' then\r\n"
        "            local decoded = _arabicRtl.decode(chunk)\r\n"
        "            local dn = #decoded\r\n"
        "            for k = 1, dn do\r\n"
        "                count = count + 1\r\n"
        "                cps[count] = decoded[k]\r\n"
        "                cols[count] = col\r\n"
        "            end\r\n"
        "        end\r\n"
        "    end\r\n"
        "    local segments = {}\r\n"
        "    if count == 0 then\r\n"
        "        return segments\r\n"
        "    end\r\n"
        "    local ranges = _arabicRtl.wrapRanges(cps, _font, _rtlLineLimit())\r\n"
        "    local maxVisible = -1\r\n"
        "    if _maxVisibleCharacters >= 0 then\r\n"
        "        maxVisible = _maxVisibleCharacters\r\n"
        "    end\r\n"
        "    local hiddenCols = {}\r\n"
        "    local function hiddenColor(baseCol)\r\n"
        "        local col = hiddenCols[baseCol]\r\n"
        "        if col == nil then\r\n"
        "            col = { baseCol[1], baseCol[2], baseCol[3], 0 }\r\n"
        "            hiddenCols[baseCol] = col\r\n"
        "        end\r\n"
        "        return col\r\n"
        "    end\r\n"
        "    local runColor = nil\r\n"
        "    local runChars = {}\r\n"
        "    local function flush()\r\n"
        "        if #runChars > 0 then\r\n"
        "            segments[#segments + 1] = runColor\r\n"
        "            segments[#segments + 1] = table.concat(runChars)\r\n"
        "            for k = #runChars, 1, -1 do\r\n"
        "                runChars[k] = nil\r\n"
        "            end\r\n"
        "        end\r\n"
        "    end\r\n"
        "    local rn = #ranges\r\n"
        "    for li = 1, rn do\r\n"
        "        local range = ranges[li]\r\n"
        "        local visCps, order = _arabicRtl.visualRange(cps, range.s, range.e)\r\n"
        "        if li > 1 then\r\n"
        "            flush()\r\n"
        "            segments[#segments + 1] = runColor\r\n"
        "            segments[#segments + 1] = '\\n'\r\n"
        "        end\r\n"
        "        for vi = 1, #visCps do\r\n"
        "            local logicalIdx = order[vi]\r\n"
        "            local col = cols[logicalIdx]\r\n"
        "            if maxVisible >= 0 and logicalIdx > maxVisible and col ~= nil then\r\n"
        "                col = hiddenColor(col)\r\n"
        "            end\r\n"
        "            if col ~= runColor then\r\n"
        "                flush()\r\n"
        "                runColor = col\r\n"
        "            end\r\n"
        "            runChars[#runChars + 1] = _arabicRtl.encode1(visCps[vi])\r\n"
        "        end\r\n"
        "    end\r\n"
        "    flush()\r\n"
        "    return segments\r\n"
        "end\r\n"
        "\r\n"
        "local function _refreshVisibleTextRtl()\r\n"
        "    local segments = _buildRtlSegments()\r\n"
        "    if #segments == 0 then\r\n"
        "        _renderedText:setf('', 1, _horizontalAlignment)\r\n"
        "        return\r\n"
        "    end\r\n"
        "    _renderedText:setf(segments, _wrapAmount, _horizontalAlignment)\r\n"
        "end\r\n"
        "\r\n"
        "local function _isArabicText()\r\n"
        "    return _arabicRtl.containsArabic(_text)\r\n"
        "end\r\n"
        "\r\n"
        "\r\n")
    old = "local function _refreshVisibleText()\r\n"
    t = replace_once(t, old, helper + old, 'text insert helper')

    old = ("    if _wrapText then\r\n"
           "        local sx, _ = text.object.getSize()\r\n"
           "        _wrapAmount = sx\r\n"
           "        if _wrapAmount <= 1 then\r\n"
           "            _wrapAmount = 6\r\n"
           "        end\r\n"
           "    else\r\n"
           "        _wrapAmount = 9999\r\n"
           "    end\r\n"
           "    _renderedText:setf(_visibleText, _wrapAmount, _horizontalAlignment)\r\n"
           "\r\n"
           "    _tryRefreshObjectSize()\r\n"
           "end\r\n")
    new = ("    if _wrapText then\r\n"
           "        local sx, _ = text.object.getSize()\r\n"
           "        _wrapAmount = sx\r\n"
           "        if _wrapAmount <= 1 then\r\n"
           "            _wrapAmount = 6\r\n"
           "        end\r\n"
           "    else\r\n"
           "        _wrapAmount = 9999\r\n"
           "    end\r\n"
           "    if _isArabicText() then\r\n"
           "        _refreshVisibleTextRtl()\r\n"
           "        _tryRefreshObjectSize()\r\n"
           "        return\r\n"
           "    end\r\n"
           "    _renderedText:setf(_visibleText, _wrapAmount, _horizontalAlignment)\r\n"
           "\r\n"
           "    _tryRefreshObjectSize()\r\n"
           "end\r\n")
    t = replace_once(t, old, new, 'text refresh visible')
    return t


# ---------------------------------------------------------------------------
# data/scripts/dialogue/dialogue_text.lua : Arabic sentence end punctuation
# ---------------------------------------------------------------------------
def patch_dialogue_text(t):
    old = ("local function _isEndOfSentence(previous)\r\n"
           "    return previous == '.' or previous == '?' or previous == '!' or previous == ';'\r\n"
           "end\r\n")
    new = ("local function _isEndOfSentence(previous)\r\n"
           "    -- ARABIC PATCH: Arabic question mark U+061F (\\216\\159) and Arabic\r\n"
           "    -- semicolon U+061B (\\216\\155).\r\n"
           "    return previous == '.' or previous == '?' or previous == '!' or previous == ';'\r\n"
           "        or previous == '\\216\\159' or previous == '\\216\\155'\r\n"
           "end\r\n")
    return replace_once(t, old, new, 'dialogue_text sentence end')


# ---------------------------------------------------------------------------
# data/scripts/init.lua : Arabic font for default sizes + ar_sa translation
# ---------------------------------------------------------------------------
def patch_init(t):
    old = ("    engine.graphics.addDefaultFont(12, 'data/fonts/12.ttf')\r\n"
           "    engine.graphics.addDefaultFont(20, 'data/fonts/20.ttf')\r\n")
    new = ("    -- ARABIC PATCH: the bundled pixel fonts (12.ttf / 20.ttf) contain no\r\n"
           "    -- Arabic codepoints; use the bundled DejaVuSans (data/fonts/ar.ttf) for\r\n"
           "    -- every default text size.\r\n"
           "    engine.graphics.addDefaultFont(12, '" + AR_FONT + "')\r\n"
           "    engine.graphics.addDefaultFont(20, '" + AR_FONT + "')\r\n")
    t = replace_once(t, old, new, 'init default fonts')

    old = "    engine.translator.addTranslation('en_us', 'data/en_us.csv')\r\n"
    new = ("    engine.translator.addTranslation('en_us', 'data/en_us.csv')\r\n"
           "    -- ARABIC PATCH: register the Arabic translation and select it.\r\n"
           "    -- _clear() resets the translator (clearTranslations -> en_us), so this\r\n"
           "    -- must run on every sandbox (re)creation.\r\n"
           "    engine.translator.addTranslation('ar_sa', '" + AR_CSV + "')\r\n"
           "    engine.translator.setLanguage('ar_sa')\r\n")
    return replace_once(t, old, new, 'init translations')


# ---------------------------------------------------------------------------
# conf.lua : defaultFont -> Arabic font, Arabic window title
# ---------------------------------------------------------------------------
def patch_conf(t):
    old = "    defaultFont = 'data/fonts/12.ttf',\r\n"
    new = "    defaultFont = '" + AR_FONT + "', -- ARABIC PATCH (was data/fonts/12.ttf)\r\n"
    t = replace_once(t, old, new, 'conf defaultFont')
    old = "    t.window.title = 'Monster Girl Encounters'\r\n"
    ar = 'لورد الغامض: Monster Girl Encounters'
    esc = ''.join('\\%d' % b if b > 127 else chr(b) for b in ar.encode('utf-8'))
    new = "    t.window.title = '" + esc + "' -- ARABIC PATCH\r\n"
    return replace_once(t, old, new, 'conf title')


# ---------------------------------------------------------------------------
# Scene JSON alignment mirroring
#
# In an Arabic (RTL) UI the reading start is the right edge, so the widgets
# that the original author laid out left-to-right are mirrored by editing the
# overlay copy of the scene JSONs directly.  Pairs that share a row are always
# flipped together (title<->limit, types main<->sub, end-screen title<->amount)
# so the columns swap sides instead of colliding; centred nodes (ha=center)
# and ASCII arrow glyphs are left alone.  The edit is a surgical replacement
# of the exact `"horizontalAlignment": "<old>"` line inside the targeted
# component, so the rest of the file (spacing, floats, trailing whitespace)
# stays byte-identical to the original.
_NUM = re.compile(r'-?\d+(?:\.\d+)?(?:[eE][-+]?\d+)?')
_STR = re.compile(r'"(?:[^"\\]|\\.)*"')


class _JNode(object):
    __slots__ = ('kind', 'start', 'end', 'value', 'members', 'items')

    def __init__(self, kind, start):
        self.kind = kind          # 'object' | 'array' | 'string' | 'number' | 'literal'
        self.start = start
        self.end = start
        self.value = None         # scalar value (str / float / bool / None)
        self.members = None       # for objects: list of (key, node)
        self.items = None         # for arrays: list of nodes

    def get(self, key):
        if self.kind != 'object':
            return None
        for k, v in self.members:
            if k == key:
                return v
        return None


def _parse_json_spans(text, i=0):
    """Minimal JSON parser that records `(start, end)` character offsets for
    every node, so edits can be made in place without re-serialising the file
    (and losing its exact spacing, CRLF line endings and key order)."""
    n = len(text)

    def ws(j):
        while j < n and text[j] in ' \t\r\n':
            j += 1
        return j

    def value(j):
        j = ws(j)
        c = text[j]
        if c == '{':
            node = _JNode('object', j)
            node.members = []
            j = ws(j + 1)
            if text[j] == '}':
                node.end = j + 1
                return node
            while True:
                j = ws(j)
                m = _STR.match(text, j)
                if not m:
                    raise SystemExit('bad JSON object key at %d' % j)
                key = json.loads(m.group(0))
                j = ws(m.end())
                if text[j] != ':':
                    raise SystemExit('expected ":" at %d' % j)
                child = value(j + 1)
                node.members.append((key, child))
                j = ws(child.end)
                if text[j] == ',':
                    j += 1
                    continue
                if text[j] == '}':
                    node.end = j + 1
                    return node
                raise SystemExit('expected "," or "}" at %d' % j)
        if c == '[':
            node = _JNode('array', j)
            node.items = []
            j = ws(j + 1)
            if text[j] == ']':
                node.end = j + 1
                return node
            while True:
                child = value(j)
                node.items.append(child)
                j = ws(child.end)
                if text[j] == ',':
                    j += 1
                    continue
                if text[j] == ']':
                    node.end = j + 1
                    return node
                raise SystemExit('expected "," or "]" at %d' % j)
        if c == '"':
            m = _STR.match(text, j)
            node = _JNode('string', j)
            node.value = json.loads(m.group(0))
            node.end = m.end()
            return node
        if text.startswith('true', j):
            node = _JNode('literal', j); node.value = True; node.end = j + 4; return node
        if text.startswith('false', j):
            node = _JNode('literal', j); node.value = False; node.end = j + 5; return node
        if text.startswith('null', j):
            node = _JNode('literal', j); node.value = None; node.end = j + 4; return node
        m = _NUM.match(text, j)
        if m:
            node = _JNode('number', j)
            node.value = float(m.group(0)) if any(ch in m.group(0) for ch in '.eE') else int(m.group(0))
            node.end = m.end()
            return node
        raise SystemExit('unexpected character %r at %d' % (c, j))

    root = value(i)
    if ws(root.end) != n:
        raise SystemExit('trailing content after JSON value at %d' % ws(root.end))
    return root


def flip_alignment(text, scene_name, node_path, old, new):
    """Flip `horizontalAlignment` inside the text component of the node named
    `node_path[-1]` (e.g. ('dialogueBox', 'text') means the child `text` of the
    child `dialogueBox` of the scene root); `node_path[:-1]` is asserted as an
    ancestor chain so the edit can never hit a different node with the same
    leaf name.

    `text` is the raw scene JSON (CRLF preserved); only the quoted alignment
    value is replaced, every other byte is kept."""
    root = _parse_json_spans(text)
    hits = []

    def walk(node, path):
        if node.kind != 'object':
            return
        nm = node.get('name')
        if nm is not None and nm.kind == 'string':
            path = path + (nm.value,)
            if path == node_path:
                comps = node.get('components')
                if comps is not None and comps.kind == 'array':
                    for comp in comps.items:
                        ha = comp.get('horizontalAlignment')
                        if ha is not None:
                            hits.append(ha)
                            break
                else:
                    raise SystemExit('scene %s: node %s has no components array'
                                     % (scene_name, '/'.join(node_path)))
                return
        kids = node.get('children')
        if kids is not None and kids.kind == 'array':
            for child in kids.items:
                walk(child, path)

    # Paths are relative to the scene root node (the first name in the chain
    # is the root's direct child).
    top = root.get('children')
    if top is not None and top.kind == 'array':
        for child in top.items:
            walk(child, ())
    if len(hits) != 1:
        raise SystemExit('scene %s: node %s matched %d times (expected 1)'
                         % (scene_name, '/'.join(node_path), len(hits)))
    hit = hits[0]
    if hit.value != old:
        raise SystemExit('scene %s: %s has alignment %r, expected %r'
                         % (scene_name, '/'.join(node_path), hit.value, old))
    # Replace the whole quoted literal; the value is a plain ASCII word.
    return text[:hit.start] + json.dumps(new) + text[hit.end:]


# Mirror map: scene file -> [(node name path, old alignment, new alignment)]
ALIGNMENT_FLIPS = {
    # main.json: only the dialogue box is mirrored.  The HUD counters
    # (coin "0 G", level "LV n", "EPP: 0") are pure ASCII so text.lua keeps
    # them LTR, and coin + level share one right-hand slot - flipping either
    # one collides them (verified with mock_render.py).
    'data/scenes/main.json': [
        (('dialogueBox', 'text'), 'left', 'right'),
        (('dialogueBox', 'shadow'), 'left', 'right'),
    ],
    'data/scenes/tooltip.json': [
        (('header', 'view', 'title', 'name'), 'left', 'right'),
        (('header', 'view', 'title', 'limit'), 'right', 'left'),
        (('header', 'view', 'types', 'main'), 'left', 'right'),
        (('header', 'view', 'types', 'sub'), 'right', 'left'),
        (('description', 'view', 'text'), 'left', 'right'),
    ],
    'data/scenes/simple_tooltip.json': [
        (('description', 'view', 'text'), 'left', 'right'),
    ],
    'data/scenes/end_screen_item.json': [
        (('title',), 'left', 'right'),
        (('amount',), 'right', 'left'),
    ],
}


def patch_scene_json(rel, text, flips):
    for node_path, old, new in flips:
        text = flip_alignment(text, rel, node_path, old, new)
    return text


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--pristine', required=True)
    ap.add_argument('--out', required=True)
    ap.add_argument('--csv', default=os.path.join(os.path.dirname(os.path.abspath(__file__)),
                                                  '..', 'translations', 'ar_sa.csv'),
                    help='shaped Arabic CSV to copy to data/ar_sa.csv in the overlay')
    args = ap.parse_args()

    pri, out = args.pristine, args.out
    patches = {
        'engine/components/text.lua': patch_text,
        'data/scripts/dialogue/dialogue_text.lua': patch_dialogue_text,
        'data/scripts/init.lua': patch_init,
        'conf.lua': patch_conf,
    }
    for rel, fn in patches.items():
        src = read(os.path.join(pri, rel))
        dst = fn(src)
        write(os.path.join(out, rel), dst)
        print('patched %-45s %6d -> %6d bytes' % (rel, len(src.encode('utf-8')), len(dst.encode('utf-8'))))

    # Scene alignment mirroring: static edits to the overlay copies of the
    # scene JSON files (the game reads data/scenes/*.json relative to the game
    # directory, so the overlay copy wins).
    for rel, flips in ALIGNMENT_FLIPS.items():
        src = read(os.path.join(pri, rel))
        dst = patch_scene_json(rel, src, flips)
        write(os.path.join(out, rel), dst)
        print('scene   %-45s %6d -> %6d bytes (%d flips)'
              % (rel, len(src.encode('utf-8')), len(dst.encode('utf-8')), len(flips)))

    # Non-Lua payloads of the overlay: the shaped Arabic CSV and the Arabic font
    # (both live in mge-ar/patch/game already; the CSV is copied from
    # mge-ar/translations/ar_sa.csv so there is a single source of truth).
    csv_src = os.path.abspath(args.csv)
    csv_dst = os.path.join(out, AR_CSV)
    os.makedirs(os.path.dirname(csv_dst), exist_ok=True)
    with open(csv_src, 'rb') as f:
        data = f.read()
    with open(csv_dst, 'wb') as f:
        f.write(data)
    print('copied  %-45s %6d bytes' % (AR_CSV, len(data)))
    font_path = os.path.join(out, AR_FONT)
    if not os.path.exists(font_path):
        raise SystemExit('missing %s in overlay (Arabic font)' % AR_FONT)
    print('ok      %-45s %6d bytes' % (AR_FONT, os.path.getsize(font_path)))
    print('done')


if __name__ == '__main__':
    main()
