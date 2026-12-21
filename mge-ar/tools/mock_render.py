#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Approximate software renderer for verification only (no LÖVE needed).

Re-implements LÖVE 11.5 text layout (Font::getWrap / generateVerticesFormatted)
and the patched engine text component (Arabic wrapping + UBA reordering) so
scene screenshots can be compared between English (original) and Arabic
(patched) builds.

Usage: mock_render.py <scene.json> <out.png> [--lang en|ar] [--root DIR]
                       [--text path=KEY] [--size WxH] [--scale N]
"""
import argparse, json, math, os, re, sys
from PIL import Image, ImageDraw, ImageFont

# ---------------------------------------------------------------------------
# FreeType-backed advance metrics with LOVE's integer rounding
# ---------------------------------------------------------------------------
import freetype

class FontMetrics:
    def __init__(self, path, px):
        self.face = freetype.Face(path)
        self.face.set_pixel_sizes(0, px)
        self.px = px
        self.adv = {}
        self.kern = {}
        self._ascii_space = None

    def get_char_index(self, cp):
        return self.face.get_char_index(cp)

    def advance(self, cp):
        v = self.adv.get(cp)
        if v is None:
            gi = self.face.get_char_index(cp)
            self.face.load_glyph(gi, freetype.FT_LOAD_DEFAULT)
            v = math.floor(self.face.glyph.advance.x / 64.0 + 0.5)
            self.adv[cp] = v
        return v

    def kerning(self, a, b):
        if a == 0 or b == 0:
            return 0
        key = (a, b)
        v = self.kern.get(key)
        if v is None:
            ga = self.face.get_char_index(a)
            gb = self.face.get_char_index(b)
            k = self.face.get_kerning(ga, gb, freetype.FT_KERNING_DEFAULT).x
            v = math.floor(k / 64.0 + 0.5)
            self.kern[key] = v
        return v

    def text_width(self, s):
        prev = 0
        w = 0
        for ch in s:
            cp = ord(ch)
            w += self.advance(cp) + self.kerning(prev, cp)
            prev = cp
        return w

    def wrap_lines(self, text, limit):
        """LOVE Font::getWrap port: returns list of (line_str, width)."""
        lines = []
        cur = []          # codepoints on current line
        width = 0
        width_before_last_space = 0
        width_of_trailing_space = 0
        prev = 0
        last_space_idx = -1
        i = 0
        n = len(text)
        cps = [ord(c) for c in text]
        while i < n:
            c = cps[i]
            if c == 10:  # \n
                lw = width - width_of_trailing_space
                lines.append((''.join(chr(x) for x in cur), lw))
                width = width_before_last_space = width_of_trailing_space = 0
                prev = 0
                last_space_idx = -1
                cur = []
                i += 1
                continue
            if c == 13:
                i += 1
                continue
            cw = self.advance(c) + self.kerning(prev, c)
            neww = width + cw
            if c != 32 and neww > limit:
                if not cur:
                    i += 1
                    continue
                elif last_space_idx != -1:
                    while cur and cur[-1] != 32:
                        cur.pop()
                    # note: LOVE keeps the space on the wrapped line, then starts after it
                    width = width_before_last_space
                    i = last_space_idx + 1
                lines.append((''.join(chr(x) for x in cur), width))
                prev = 0
                width = width_before_last_space = width_of_trailing_space = 0
                cur = []
                last_space_idx = -1
                continue
            if prev != 32 and c == 32:
                width_before_last_space = width
            width = neww
            prev = c
            cur.append(c)
            if c == 32:
                last_space_idx = i
                width_of_trailing_space += cw
            else:
                width_of_trailing_space = 0
            i += 1
        lines.append((''.join(chr(x) for x in cur), width - width_of_trailing_space))
        return lines

# ---------------------------------------------------------------------------
# Arabic shaping/validation helpers
# ---------------------------------------------------------------------------
AR_BLOCKS = [(0x0600, 0x06FF), (0x0750, 0x077F), (0x08A0, 0x08FF), (0xFB50, 0xFDFF), (0xFE70, 0xFEFF)]
def contains_arabic(s):
    for ch in s:
        cp = ord(ch)
        if any(a <= cp <= b for a, b in AR_BLOCKS):
            return True
    return False

def classify(cp):
    if cp in (10, 13): return 'B'
    if cp in (32, 9, 160): return 'WS'
    for a, b in AR_BLOCKS:
        if a <= cp <= b:
            if 0x0660 <= cp <= 0x0669 or 0x06F0 <= cp <= 0x06F9 or cp in (0x066B, 0x066C): return 'AN'
            return 'AL'
    if 0x30 <= cp <= 0x39: return 'EN'
    if 0x41 <= cp <= 0x5A or 0x61 <= cp <= 0x7A or 0xC0 <= cp <= 0x24F: return 'L'
    if cp in (0x25, 0x66A, 0x20AC): return 'ET'
    if cp in (0x2B, 0x2D): return 'ES'
    if cp in (0x2E, 0x2C, 0x3A, 0x2F): return 'CS'
    return 'ON'

MIRROR = {0x28:0x29, 0x29:0x28, 0x5B:0x5D, 0x5D:0x5B, 0x7B:0x7D, 0x7D:0x7B,
          0xAB:0xBB, 0xBB:0xAB, 0x2039:0x203A, 0x203A:0x2039, 0x3C:0x3E, 0x3E:0x3C,
          0x300A:0x300B, 0x300B:0x300A}

def lua_reorder(cps, base_level=1):
    """Exact port including L4 mirroring semantics (mirror cps[i] using final lvl[i])."""
    # replicate lua: cps & lvl & order are swapped together during L2; mirror checks cps[i] AFTER swaps
    n = len(cps)
    cps = list(cps)
    if n == 0: return [], []
    t = [classify(c) for c in cps]
    lvl = [base_level] * n
    order = list(range(n))
    def edir(l): return 'L' if l % 2 == 0 else 'R'
    prev_strong = edir(base_level)
    for i in range(n):
        if t[i] == 'EN' and prev_strong == 'AL': t[i] = 'AN'
        if t[i] in ('R', 'L', 'AL'): prev_strong = t[i]
    t = ['R' if x == 'AL' else x for x in t]
    for i in range(1, n - 1):
        if t[i] == 'ES' and t[i-1] == 'EN' and t[i+1] == 'EN': t[i] = 'EN'
        elif t[i] == 'CS' and t[i-1] == t[i+1] and t[i-1] in ('EN', 'AN'): t[i] = t[i-1]
    for i in range(n):
        if t[i] == 'EN':
            k = i - 1
            while k >= 0 and t[k] == 'ET': t[k] = 'EN'; k -= 1
            k = i + 1
            while k < n and t[k] == 'ET': t[k] = 'EN'; k += 1
    for i in range(n):
        if t[i] in ('ET', 'ES', 'CS'): t[i] = 'ON'
    prev_strong = edir(base_level)
    for i in range(n):
        if t[i] == 'EN' and prev_strong == 'L': t[i] = 'L'
        if t[i] in ('L', 'R'): prev_strong = t[i]
    def strong(x):
        if x in ('R', 'EN', 'AN'): return 'R'
        if x == 'L': return 'L'
        return None
    sor = edir(base_level)
    i = 0
    while i < n:
        if t[i] in ('WS', 'ON'):
            j = i
            while j < n and t[j] in ('WS', 'ON'): j += 1
            before = sor if i == 0 else (strong(t[i-1]) or sor)
            after = sor if j >= n else (strong(t[j]) or sor)
            resolved = before if before == after else sor
            for k in range(i, j): t[k] = resolved
            i = j
        else:
            i += 1
    for i in range(n):
        if edir(lvl[i]) == 'L':
            if t[i] == 'R': lvl[i] += 1
            elif t[i] in ('EN', 'AN'): lvl[i] += 2
        else:
            if t[i] in ('L', 'EN', 'AN'): lvl[i] += 1
    max_level = max(lvl); min_odd = min([l for l in lvl if l % 2 == 1], default=None)
    if min_odd is not None:
        for level in range(max_level, min_odd - 1, -1):
            s = 0
            while s < n:
                if lvl[s] >= level:
                    e = s
                    while e + 1 < n and lvl[e+1] >= level: e += 1
                    a, b = s, e
                    while a < b:
                        cps[a], cps[b] = cps[b], cps[a]
                        lvl[a], lvl[b] = lvl[b], lvl[a]
                        order[a], order[b] = order[b], order[a]
                        a += 1; b -= 1
                    s = e + 1
                else:
                    s += 1
    for i in range(n):
        if edir(lvl[i]) == 'R':
            m = MIRROR.get(cps[i])
            if m: cps[i] = m
    return cps, order

def ar_wrap_ranges(cps, fm, limit):
    """Port of data/scripts/arabic_rtl.lua wrapRanges."""
    n = len(cps)
    ranges = []
    if n == 0: return ranges
    line_start = 0
    width = 0
    last_space = None
    prev = 0
    i = 0
    guard = 0
    while i < n:
        guard += 1
        if guard > 100000: break
        cp = cps[i]
        if cp == 13:
            i += 1
        elif cp == 10:
            if i > line_start: ranges.append((line_start, i - 1))
            else: ranges.append((i, i - 1))
            line_start = i + 1
            width = 0; last_space = None; prev = 0
            i += 1
        else:
            cw = fm.advance(cp) + fm.kerning(prev, cp)
            neww = width + cw
            if cp != 32 and neww > limit:
                if last_space is not None and last_space >= line_start:
                    ranges.append((line_start, last_space - 1))
                    line_start = last_space + 1
                    width = 0; last_space = None; prev = 0
                    i = line_start
                elif i > line_start:
                    ranges.append((line_start, i - 1))
                    line_start = i
                    width = 0; last_space = None; prev = 0
                else:
                    width = neww; prev = cp; i += 1
            else:
                width = neww
                if cp == 32: last_space = i
                prev = cp
                i += 1
    ranges.append((line_start, n - 1))
    return ranges


# ---------------------------------------------------------------------------
# Scene loading, minimal layout pass and drawing
# ---------------------------------------------------------------------------
def _load_json(path):
    with open(path, 'rb') as f:
        return json.loads(f.read().decode('utf-8'))


def _load_csv(path):
    import csv, io
    raw = open(path, 'rb').read().decode('utf-8-sig')
    rows = list(csv.reader(io.StringIO(raw, newline='')))
    out = {}
    for r in rows[1:]:
        if len(r) >= 2:
            out[r[0]] = r[1].replace('\r\n', '\n').replace('\r', '\n')
    return out


def _strip_markup(text):
    """Drop engine rich-text tags (<color=..>, </color>, <pause=..>) for
    display; the original parser removes them before reaching LOVE."""
    out = []
    i, n = 0, len(text)
    while i < n:
        if text[i] == '<':
            j = text.find('>', i)
            if j != -1:
                i = j + 1
                continue
        out.append(text[i])
        i += 1
    return ''.join(out)


def _hex_rgb(color):
    if not color:
        return None
    s = color.lstrip('#')
    if len(s) == 6:
        return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16))
    return None


class Node(object):
    def __init__(self, raw, parent=None):
        self.raw = raw
        self.parent = parent
        self.name = raw.get('name', '?')
        pos = raw.get('position') or {}
        size = raw.get('size') or {}
        self.x = float(pos.get('x', 0.0))
        self.y = float(pos.get('y', 0.0))
        self.w = float(size.get('x', 0.0))
        self.h = float(size.get('y', 0.0))
        pivot = raw.get('pivot') or {}
        self.px = float(pivot.get('x', 0.0))
        self.py = float(pivot.get('y', 0.0))
        self.components = raw.get('components') or []
        self.children = [Node(c, self) for c in (raw.get('children') or [])]
        self.ax = 0.0
        self.ay = 0.0
        parts = []
        n = self
        while n is not None:
            parts.append(n.name)
            n = n.parent
        self.path = '/'.join(reversed(parts))

    def comp(self, ctype):
        for c in self.components:
            if c.get('type') == ctype:
                return c
        return None


def _wrapped_lines(text, fm, limit, lang):
    """Return the display lines for `text` (no drawing) under the same wrap
    rules SceneRenderer._draw_text uses."""
    if lang == 'ar':
        inner = max(1.0, limit - 1.0) if limit < 1e8 else 1e9
        cps = [ord(ch) for ch in text]
        ranges = ar_wrap_ranges(cps, fm, inner)
        return [''.join(chr(c) for c in lua_reorder(cps[s:e + 1], 1)[0]) if e >= s else ''
                for (s, e) in ranges]
    return [ln for ln, _w in fm.wrap_lines(text, limit)]


def _text_height(node, comp, lang, renderer):
    """Height of a wrapped text component, used for controlObjectSize nodes."""
    text = _strip_markup(renderer._resolve(comp, node))
    px = int(comp.get('size', 12) or 12)
    fm = renderer.metrics(px)
    wrap = bool(comp.get('wrap', False))
    wrap_amount = (node.w if node.w > 1 else 6.0) if wrap else 9999.0
    lines = _wrapped_lines(text, fm, wrap_amount, lang) if text else ['']
    return max(1, len(lines)) * fm.line_h


def _layout(node, renderer=None):
    """Port of the layout pass the scene screens rely on (vertical/horizontal
    layout groups + controlObjectSize shrink-wrap)."""
    for ch in node.children:
        _layout(ch, renderer)
    # controlObjectSize text nodes: the engine's _tryRefreshObjectSize sets the
    # object's height to the rendered text height (runs on setText, before the
    # layout pass).
    if renderer is not None:
        for c in node.components:
            if c.get('type') == 'text' and c.get('controlObjectSize', c.get('controlobjectSize')):
                node.h = _text_height(node, c, renderer.lang, renderer)
    for c in node.components:
        t = c.get('type')
        kids = node.children
        if not kids:
            continue
        if t == 'verticalLayoutGroup':
            spacing = float(c.get('spacing', 0) or 0)
            if c.get('controlObjectSize'):
                node.h = sum(k.h for k in kids) + spacing * (len(kids) - 1)
            elif c.get('expand') and len(kids) > 1:
                content = sum(k.h for k in kids)
                if content < node.h:
                    spacing = max(spacing, (node.h - content) / (len(kids) - 1))
            y = 0.0
            order = list(reversed(kids)) if c.get('reverse') else kids
            for k in order:
                k.y = y
                if c.get('controlChildWidth'):
                    k.w = node.w
                if c.get('controlChildHeight'):
                    k.h = (node.h - spacing * (len(kids) - 1)) / len(kids)
                y += k.h + spacing
        elif t == 'horizontalLayoutGroup':
            spacing = float(c.get('spacing', 0) or 0)
            if c.get('controlObjectSize'):
                node.w = sum(k.w for k in kids) + spacing * (len(kids) - 1)
            x = 0.0
            order = list(reversed(kids)) if c.get('reverse') else kids
            for k in order:
                k.x = x
                if c.get('controlChildHeight'):
                    k.h = node.h
                x += k.w + spacing


def _absolute(node, parent_ax, parent_ay):
    # object._updatePosition(): parent actual - size*pivot + position, rounded
    node.ax = math.floor(parent_ax - node.w * node.px + node.x + 0.5)
    node.ay = math.floor(parent_ay - node.h * node.py + node.y + 0.5)
    for ch in node.children:
        _absolute(ch, node.ax, node.ay)


class SceneRenderer(object):
    """Draws a scene the way the patched engine does, with FreeType metrics
    standing in for LÖVE's Font/Text objects."""

    def __init__(self, lang, pristine_root, patch_root, scale=2, canvas=(675, 540),
                 text_overrides=None):
        self.lang = lang
        self.pristine = pristine_root
        self.patch = patch_root
        self.scale = scale
        self.W, self.H = canvas
        self.img = Image.new('RGB', (self.W * scale, self.H * scale), (18, 19, 28))
        self.draw = ImageDraw.Draw(self.img)
        if lang == 'ar':
            self.csv = _load_csv(os.path.join(patch_root, 'data/ar_sa.csv'))
            self.fonts = {None: os.path.join(patch_root, 'data/fonts/ar.ttf')}
        else:
            self.csv = _load_csv(os.path.join(pristine_root, 'data/en_us.csv'))
            self.fonts = {'12': os.path.join(pristine_root, 'data/fonts/12.ttf'),
                          '20': os.path.join(pristine_root, 'data/fonts/20.ttf')}
        self._metrics = {}
        self._pil = {}
        self._sprites = {}
        self.text_overrides = text_overrides or {}
        self.log = []

    # --- resources -------------------------------------------------------
    def font_path(self, px):
        if self.lang == 'ar':
            return self.fonts[None]
        return self.fonts['20'] if px >= 20 else self.fonts['12']

    def metrics(self, px):
        m = self._metrics.get(px)
        if m is None:
            m = FontMetrics(self.font_path(px), px)
            # LOVE TrueTypeRasterizer: metrics.height = face->size->metrics.height >> 6
            # (Font::getHeight() == that value; line advance == getHeight()*1.0).
            m.line_h = int(m.face.size.height >> 6)
            self._metrics[px] = m
        return m

    def pil_font(self, px):
        f = self._pil.get(px)
        if f is None:
            f = ImageFont.truetype(self.font_path(px), px)
            self._pil[px] = f
        return f

    def sprite(self, rel):
        if rel not in self._sprites:
            p = rel
            if self.lang == 'ar':
                cand = os.path.join(self.patch, rel)
                p = cand if os.path.exists(cand) else os.path.join(self.pristine, rel)
            else:
                p = os.path.join(self.pristine, rel)
            try:
                self._sprites[rel] = Image.open(p).convert('RGBA') if os.path.exists(p) else None
            except Exception:
                self._sprites[rel] = None
        return self._sprites[rel]

    def scene_path(self, rel):
        if self.lang == 'ar':
            p = os.path.join(self.patch, rel)
            if os.path.exists(p):
                return p
        return os.path.join(self.pristine, rel)

    # --- drawing ---------------------------------------------------------
    def render(self, rel, out_path):
        raw = _load_json(self.scene_path(rel))
        root = Node(raw)
        _layout(root, self)
        _absolute(root, 0.0, 0.0)
        self._draw(root)
        self.img.save(out_path)
        return out_path

    def _draw(self, node):
        for c in node.components:
            t = c.get('type')
            if t == 'image':
                spr = self.sprite(c['sprite']) if c.get('sprite') else None
                if spr is not None and node.w > 0 and node.h > 0:
                    sw, sh = max(1, int(round(node.w * self.scale))), max(1, int(round(node.h * self.scale)))
                    try:
                        im = spr.resize((sw, sh), Image.NEAREST)
                        self.img.paste(im, (int(node.ax * self.scale), int(node.ay * self.scale)), im)
                    except Exception:
                        pass
                rgb = _hex_rgb(c.get('color'))
                if rgb is not None and node.w > 0 and node.h > 0 and spr is None:
                    self.draw.rectangle([node.ax * self.scale, node.ay * self.scale,
                                         (node.ax + node.w) * self.scale - 1,
                                         (node.ay + node.h) * self.scale - 1], fill=rgb)
            elif t == 'text':
                self._draw_text(node, c)
        for ch in node.children:
            self._draw(ch)

    def _resolve(self, comp, node=None):
        """Text resolution.  `text_overrides` maps either a translation key
        (``'goblin_name'``) or a node path selector (``'tooltip/header:name'``)
        to the string to draw, so runtime-populated nodes can be previewed."""
        raw = comp.get('text') or ''
        if node is not None:
            for key in (node.path, node.name):
                ov = self.text_overrides.get(key)
                if ov is not None:
                    return self.csv.get(ov, ov)
        if raw in self.text_overrides:
            return self.csv.get(self.text_overrides[raw], self.text_overrides[raw])
        if comp.get('ignoreTranslation'):
            return raw
        val = self.csv.get(raw)
        return val if val is not None else raw

    def _draw_text(self, node, comp):
        text = _strip_markup(self._resolve(comp, node))
        if text == '':
            return
        px = int(comp.get('size', 12) or 12)
        align = comp.get('horizontalAlignment', 'center')
        valign = comp.get('verticalAlignment', 'middle')
        wrap = bool(comp.get('wrap', False))
        fm = self.metrics(px)
        rgb = _hex_rgb(comp.get('color')) or (255, 255, 255)
        # engine/components/text.lua: wrapped -> _wrapAmount = box width (min 6);
        # unwrapped -> 9999.  The Arabic path wraps one pixel inside the box
        # (_rtlLineLimit = _wrapAmount - 1).
        wrap_amount = (node.w if node.w > 1 else 6.0) if wrap else 9999.0
        # text.lua only takes the RTL path when the string contains Arabic;
        # pure ASCII (dynamic '0 G', 'LV 1', 'EPP: 0') stays on the original
        # LTR path even in Arabic mode.
        use_rtl = (self.lang == 'ar') and contains_arabic(text)
        if use_rtl:
            inner = max(1.0, wrap_amount - 1.0) if wrap else 1e9
            cps = [ord(ch) for ch in text]
            ranges = ar_wrap_ranges(cps, fm, inner)
            lines = []
            for (s, e) in ranges:
                if e < s:
                    lines.append('')
                    continue
                vis, _ = lua_reorder(cps[s:e + 1], 1)
                lines.append(''.join(chr(c) for c in vis))
            widths = [fm.text_width(ln) for ln in lines]
        else:
            pairs = fm.wrap_lines(text, wrap_amount)
            lines = [p[0] for p in pairs]
            widths = [p[1] for p in pairs]
        n = max(1, len(lines))
        line_h = fm.line_h
        total_h = int(n * line_h)
        # text.lua _getTextPosition
        if valign == 'top':
            ty = node.ay
        elif valign == 'bottom':
            ty = node.ay + node.h - total_h
        else:
            ty = node.ay + (node.h - total_h) * 0.5
        if align == 'center':
            x_origin = node.ax - (wrap_amount - node.w) * 0.5
        elif align == 'right':
            x_origin = node.ax - (wrap_amount - node.w)
        else:
            x_origin = node.ax
        y_origin = math.floor(ty)
        f = self.pil_font(px)
        for i, ln in enumerate(lines):
            lw = widths[i]
            if align == 'right':
                off = math.floor(wrap_amount - lw)
            elif align == 'center':
                off = math.floor((wrap_amount - lw) / 2.0)
            else:
                off = 0
            lx = math.floor(x_origin) + off
            ly = y_origin + i * line_h
            self.draw.text((lx * self.scale, ly * self.scale), ln, font=f, fill=rgb)
            self.log.append((node.name, align, wrap_amount, lw, lx, ly))


def main():
    ap = argparse.ArgumentParser(description=__doc__,
                                 formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('scene', help='scene path, e.g. main.json or data/scenes/main.json')
    ap.add_argument('out', help='output PNG path')
    ap.add_argument('--lang', choices=['en', 'ar'], default='ar')
    ap.add_argument('--root', default='.',
                    help='workspace root (contains mge-ar/)')
    ap.add_argument('--pristine', default='/tmp/mge/game',
                    help='extracted original game root')
    ap.add_argument('--scale', type=int, default=2)
    ap.add_argument('--text', action='append', default=[], metavar='KEY=TEXT',
                    help='override the text for a key (repeatable)')
    args = ap.parse_args()
    rel = args.scene
    if rel.startswith('data/'):
        pass
    else:
        rel = 'data/scenes/' + rel
    if not rel.endswith('.json'):
        rel += '.json'
    overrides = {}
    for kv in args.text:
        if '=' in kv:
            k, v = kv.split('=', 1)
            overrides[k] = v
    patch_root = os.path.join(args.root, 'mge-ar', 'patch', 'game')
    r = SceneRenderer(args.lang, args.pristine, patch_root, scale=args.scale,
                      text_overrides=overrides)
    r.render(rel, args.out)
    print('wrote %s (%s, %d text nodes)' % (args.out, args.lang, len(r.log)))


if __name__ == '__main__':
    main()
