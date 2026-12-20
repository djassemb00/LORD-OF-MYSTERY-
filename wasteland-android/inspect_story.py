"""Inventory a local Twine export without executing or copying story content."""
import argparse
from collections import Counter
from html.parser import HTMLParser
import json
from pathlib import Path
import re


class StoryParser(HTMLParser):
    def __init__(self, *, retain_bodies=False):
        super().__init__(convert_charrefs=True)
        self.story = None
        self.bodies = {} if retain_bodies else None
        self.passage = None
        self.passages = []
        self.macros = Counter()
        self.links = {}
        self.passage_macros = {}
        self.chunks = []
        self.in_story = False

    def handle_starttag(self, tag, attrs):
        attrs = dict(attrs)
        if tag == 'tw-storydata':
            if self.story is not None:
                raise ValueError('Multiple story containers')
            self.story = attrs
            self.in_story = True
        elif tag == 'tw-passagedata' and self.in_story:
            if self.passage is not None:
                raise ValueError('Nested passages')
            self.passage = attrs
            self.chunks = []

    def handle_data(self, data):
        if self.passage is not None:
            self.chunks.append(data)

    def handle_endtag(self, tag):
        if tag == 'tw-passagedata' and self.passage is not None:
            self.passages.append(self.passage)
            body = ''.join(self.chunks)
            if self.bodies is not None:
                self.bodies[self.passage.get('pid')] = body
            commands = Counter(re.findall(r'<<\s*(?!/)([\w-]+)', body))
            self.macros.update(commands)
            self.passage_macros[self.passage.get('pid')] = commands
            self.links[self.passage.get('pid')] = [
                link.split('->', 1)[1].strip() if '->' in link else
                link.split('<-', 1)[0].strip() if '<-' in link else
                link.rsplit('|', 1)[-1].strip()
                for link in re.findall(r'\[\[([^\[\]\n]+)\]\]', body)
            ]
            self.passage = None
            self.chunks = []
        elif tag == 'tw-storydata':
            self.in_story = False

    def report(self, *, entry_links=False, passage_ids=()):
        if self.story is None or self.in_story or self.passage is not None:
            raise ValueError('Missing or incomplete Twine story')
        ids = [p.get('pid') for p in self.passages]
        if None in ids or len(set(ids)) != len(ids):
            raise ValueError('Missing or duplicate passage IDs')
        start = self.story.get('startnode')
        if start not in ids:
            raise ValueError('Start passage is missing')
        report = {
            'format': self.story.get('format'),
            'format_version': self.story.get('format-version'),
            'passage_count': len(ids),
            'start_passage_id': start,
            'macro_counts': dict(sorted(self.macros.items())),
        }

        if entry_links:
            names = {}
            for passage in self.passages:
                name = passage.get('name')
                if name:
                    names.setdefault(name, []).append(passage['pid'])
            targets = [names.get(name, []) for name in self.links[start]]
            report['entry_links'] = {
                'resolved_target_ids': sorted({matches[0] for matches in targets if len(matches) == 1}),
                'unresolved_count': sum(len(matches) != 1 for matches in targets),
            }
        if passage_ids:
            unknown = set(passage_ids) - set(ids)
            if unknown:
                raise ValueError(f'Unknown passage IDs: {", ".join(sorted(unknown))}')
            report['passage_macro_counts'] = {
                pid: dict(sorted(self.passage_macros[pid].items())) for pid in passage_ids
            }
        return report


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('html', type=Path)
    cli.add_argument('--entry-links', action='store_true', help='Report direct static entry links by passage ID')
    cli.add_argument('--passage', action='append', default=[], help='Report macro counts for this passage ID (repeatable)')
    args = cli.parse_args()
    try:
        parser = StoryParser()
        parser.feed(args.html.read_text(encoding='utf-8-sig'))
        parser.close()
        print(json.dumps(parser.report(entry_links=args.entry_links, passage_ids=args.passage), indent=2))
    except (OSError, ValueError) as error:
        cli.exit(1, f'{error}\n')


if __name__ == '__main__':
    main()
