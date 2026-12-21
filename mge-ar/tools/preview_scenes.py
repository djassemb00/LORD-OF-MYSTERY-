#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Render sample preview screenshots of the key scenes in EN and AR.

The scene JSONs leave runtime-populated text nodes empty (the game fills them
from scripts), so this driver injects representative strings from the shipped
CSVs via ``text_overrides`` and writes PNGs to ``mge-ar/work/preview_*.png``.

Usage:  /tmp/venv/bin/python mge-ar/tools/preview_scenes.py [--lang ar|en|both]
        [--scale N] [--pristine /tmp/mge/game]
"""
import argparse, os, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import mock_render as mr

ROOT = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..'))
OUT = os.path.join(ROOT, 'mge-ar', 'work')

# Representative runtime-filled text for each preview (node path -> CSV key or
# literal string).  A value is a translation key when it exists in the CSV,
# otherwise the literal string is drawn.
PREVIEWS = {
    'main': ('main.json', {}),
    'tooltip': ('tooltip.json', {
        'tooltip/header/view/title/name': 'goblin_name',
        'tooltip/header/view/title/limit': '0 / 4',
        'tooltip/header/view/types/main': 'rarity_rare',
        'tooltip/header/view/types/sub': 'type_tile',
        'tooltip/description/view/text': 'goblin_description',
        'tooltip/description/view/saleValue': '10 G',
        'tooltip/description/view/saleValue/combination': 'combines_with',
    }),
    'simple_tooltip': ('simple_tooltip.json', {
        's_tooltip/description/view/text': 'epp_description',
    }),
    'cutscene': ('cutscene.json', {
        'cutscene/dialogueBox/text': 'onikuma_loss_8',
    }),
    'title': ('title.json', {}),
    'settings': ('settings.json', {}),
    'shop': ('encounters/shop.json', {}),
}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--lang', choices=['ar', 'en', 'both'], default='both')
    ap.add_argument('--scale', type=int, default=2)
    ap.add_argument('--pristine', default=os.environ.get('MGE_PRISTINE', '/tmp/mge/game'))
    ap.add_argument('--only', action='append', default=[], help='render only these preview names')
    args = ap.parse_args()
    os.makedirs(OUT, exist_ok=True)
    patch = os.path.join(ROOT, 'mge-ar', 'patch', 'game')
    langs = ['ar', 'en'] if args.lang == 'both' else [args.lang]
    names = args.only or sorted(PREVIEWS)
    for name in names:
        scene, overrides = PREVIEWS[name]
        for lang in langs:
            r = mr.SceneRenderer(lang, args.pristine, patch, scale=args.scale,
                                 text_overrides=overrides)
            out = os.path.join(OUT, 'preview_%s_%s.png' % (name, lang))
            r.render('data/scenes/' + scene, out)
            print('wrote %-44s (%s, %d text nodes)' % (os.path.relpath(out, ROOT), lang, len(r.log)))


if __name__ == '__main__':
    main()
