"""Rank command-name blockers without assuming that matching names implies playability."""
import argparse
from collections import Counter
import json
from pathlib import Path


SUPPORTED_NAMES = {'set', 'if', 'elseif', 'else', 'print', 'button', 'IncTime', 'showmeter', 'updatemeter', 'audio', 'textbox', 'linkreplace', 'SetDay', 'IncGameDay'}


def summarize(pack):
    blocked = Counter()
    eligible = 0
    for passage in pack['passages']:
        missing = set(passage['macro_counts']) - SUPPORTED_NAMES
        blocked.update(missing)
        eligible += not missing
    return {
        'passages': len(pack['passages']),
        'without_unknown_command_names': eligible,
        'top_unknown_names_by_passage_count': dict(blocked.most_common(12)),
    }


if __name__ == '__main__':
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('pack', type=Path)
    args = cli.parse_args()
    print(json.dumps(summarize(json.loads(args.pack.read_text(encoding='utf-8'))), indent=2))
