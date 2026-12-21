"""Audit static migration inputs without evaluating the game or accessing the network."""
import argparse
from collections import Counter, defaultdict
import json
from pathlib import Path
import re

LINK = re.compile(r'\[\[([^\[\]\n]+?)(?:\]\[([^\[\]\n]*))?\]\]')
ASSET = re.compile(r'''["'](?:\./)?(Assets/[^"'<>\r\n]+)["']''')
TRACK = re.compile(r'''<<cacheaudio\s+["']([^"']+)["']([^<>]*)>>''')
PLAY = re.compile(r'''<<audio\s+["']([^"']+)["']''')


def target_of(label):
    if '->' in label:
        return label.split('->', 1)[1].strip()
    if '<-' in label:
        return label.split('<-', 1)[0].strip()
    return label.split('|', 1)[-1].strip()


def audit(pack, assets_root=None):
    passages = pack['passages']
    names = Counter(p['name'] for p in passages)
    duplicate_names = sorted(name for name, count in names.items() if count > 1)
    issues = defaultdict(set)
    link_counts = Counter()
    assets = set()
    tracks = set()
    used_tracks = set()
    for passage in passages:
        source = passage['source']
        assets.update(ASSET.findall(source))
        tracks.update(match[1] for match in TRACK.finditer(source) if ASSET.search(match[2]))
        used_tracks.update(track for track in PLAY.findall(source) if not track.startswith(':'))
        for match in LINK.finditer(source):
            target = target_of(match[1])
            if match[2] is not None:
                link_counts['with_setter'] += 1
            if names[target] == 1:
                link_counts['resolved'] += 1
            elif names[target] > 1:
                link_counts['ambiguous'] += 1
                issues[target].add(passage['id'])
            elif target.startswith(('http://', 'https://', 'mailto:')):
                link_counts['external'] += 1
            elif re.search(r'[$_][A-Za-z]|\w+\s*\(', target):
                link_counts['dynamic_candidates'] += 1
            else:
                link_counts['unresolved_candidates'] += 1
                issues[target].add(passage['id'])
    missing = None
    if assets_root is not None:
        root = assets_root.resolve(strict=True)
        if not root.is_dir():
            raise ValueError('Assets root must be a directory')
        missing = []
        for asset in sorted(assets):
            candidate = (root / asset.removeprefix('Assets/')).resolve()
            if not candidate.is_relative_to(root) or not candidate.is_file():
                missing.append(asset)
    return {
        'passage_count': len(passages), 'start_id': pack['start_id'],
        'link_counts': dict(sorted(link_counts.items())), 'duplicate_names': duplicate_names,
        'link_issues': {target: sorted(ids) for target, ids in sorted(issues.items())},
        'asset_references': sorted(assets), 'missing_local_assets': missing,
        'audio_tracks': sorted(tracks), 'unresolved_audio_track_candidates': sorted(used_tracks - tracks),
    }


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('pack', type=Path)
    cli.add_argument('--assets-root', type=Path, help='Optional path to the local Assets directory')
    args = cli.parse_args()
    try:
        pack = json.loads(args.pack.read_text(encoding='utf-8'))
        if pack.get('schema_version') != 1:
            raise ValueError('Expected a version 1 story pack')
        print(json.dumps(audit(pack, args.assets_root), ensure_ascii=False, indent=2))
    except (OSError, ValueError) as error:
        cli.exit(1, f'{error}\n')


if __name__ == '__main__':
    main()
