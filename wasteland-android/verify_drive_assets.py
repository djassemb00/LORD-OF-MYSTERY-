"""Compare a static asset audit with Drive audio names and ZIP directory listings."""
import argparse
import json
from pathlib import Path, PurePosixPath
from zipfile import BadZipFile, ZipFile


def inventory(report, audio_names, archives):
    expected = set(report['asset_references'])
    available = {f'Assets/audio/{name}' for name in audio_names if name and '/' not in name}
    scanned = {'Assets/audio/'} if audio_names else set()
    for archive in archives:
        prefix = f'Assets/img/{archive.stem}/'
        scanned.add(prefix)
        with ZipFile(archive) as zipped:
            for info in zipped.infolist():
                path = PurePosixPath(info.filename)
                if (not info.is_dir() and not path.is_absolute() and '..' not in path.parts
                        and path.parts and path.parts[0] == archive.stem and '\\' not in info.filename):
                    available.add(f'Assets/img/{path.as_posix()}')
    checked = {path for path in expected if any(path.startswith(prefix) for prefix in scanned)}
    return {'matched': sorted(expected & available), 'not_listed': sorted(checked - available),
            'not_checked': sorted(expected - checked)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('audit', type=Path)
    parser.add_argument('--audio-names', type=Path, help='One Drive filename per line')
    parser.add_argument('--archive', action='append', type=Path, default=[])
    args = parser.parse_args()
    try:
        report = json.loads(args.audit.read_text(encoding='utf-8'))
        names = args.audio_names.read_text(encoding='utf-8').splitlines() if args.audio_names else []
        print(json.dumps(inventory(report, names, args.archive), ensure_ascii=False, indent=2))
    except (OSError, ValueError, BadZipFile) as error:
        parser.exit(1, f'{error}\n')


if __name__ == '__main__':
    main()
