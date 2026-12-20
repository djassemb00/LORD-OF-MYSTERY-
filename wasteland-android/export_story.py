"""Produce an intermediate data pack. Does not execute SugarCube or make a playable APK."""
import argparse
import json
from pathlib import Path

from inspect_story import StoryParser


def export_story(html):
    parser = StoryParser(retain_bodies=True)
    parser.feed(html)
    parser.close()
    report = parser.report()
    return {
        'schema_version': 1,
        'format': report['format'],
        'format_version': report['format_version'],
        'start_id': report['start_passage_id'],
        'passages': [
            {
                'id': p['pid'], 'name': p.get('name', ''), 'tags': p.get('tags', '').split(),
                'source': parser.bodies[p['pid']],
                'static_link_candidates': parser.links[p['pid']],
                'macro_counts': dict(parser.passage_macros[p['pid']]),
            }
            for p in parser.passages
        ],
    }


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('html', type=Path)
    cli.add_argument('output', type=Path, help='Store under local-story/ to keep original content out of Git')
    args = cli.parse_args()
    try:
        if args.html.resolve() == args.output.resolve():
            raise ValueError('Source HTML and output must be different files')
        pack = export_story(args.html.read_text(encoding='utf-8-sig'))
        args.output.parent.mkdir(parents=True, exist_ok=True)
        with args.output.open('x', encoding='utf-8') as output:
            json.dump(pack, output, ensure_ascii=False, separators=(',', ':'))
            output.write('\n')
    except (OSError, ValueError) as error:
        cli.exit(1, f'{error}\n')
    print(f"Exported {len(pack['passages'])} passages (entry {pack['start_id']})")


if __name__ == '__main__':
    main()
