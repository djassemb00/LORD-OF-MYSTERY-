"""Stage local Android assets from Drive ZIPs and audio files without modifying the originals."""
import argparse
from pathlib import Path, PurePosixPath
import shutil
import stat
from tempfile import TemporaryDirectory
from zipfile import BadZipFile, ZipFile

IMAGE_TYPES = {'.png', '.jpg', '.jpeg', '.webp', '.gif'}
AUDIO_TYPES = {'.mp3', '.ogg', '.wav'}
MAX_FILE = 32 * 1024 * 1024
MAX_TOTAL = 512 * 1024 * 1024


def prepare(output, archives, tracks):
    if output.exists() or output.is_symlink():
        raise ValueError(f'Output already exists: {output}')
    output.parent.mkdir(parents=True, exist_ok=True)
    seen = set()
    total = 0
    with TemporaryDirectory(dir=output.parent) as directory:
        root = Path(directory) / 'Assets'
        root.mkdir()

        def copy(source, path, size):
            nonlocal total
            if size < 1 or size > MAX_FILE or total + size > MAX_TOTAL:
                raise ValueError(f'Asset exceeds size budget or is empty: {path}')
            key = path.as_posix().casefold()
            if key in seen:
                raise ValueError(f'Duplicate asset: {path}')
            seen.add(key)
            total += size
            destination = root.joinpath(*path.parts)
            destination.parent.mkdir(parents=True, exist_ok=True)
            with destination.open('xb') as target:
                shutil.copyfileobj(source, target, length=128 * 1024)
            if destination.stat().st_size != size:
                raise ValueError(f'Asset size mismatch: {path}')

        for archive in archives:
            with ZipFile(archive) as zipped:
                for entry in zipped.infolist():
                    path = PurePosixPath(entry.filename)
                    if path.is_absolute() or '..' in path.parts or '\\' in entry.filename or ':' in entry.filename:
                        raise ValueError(f'Unsafe archive path: {entry.filename}')
                    if stat.S_ISLNK(entry.external_attr >> 16):
                        raise ValueError(f'Archive links are not accepted: {entry.filename}')
                    if entry.is_dir() or path.suffix.lower() not in IMAGE_TYPES:
                        continue
                    if len(path.parts) < 2 or path.parts[0] != archive.stem:
                        raise ValueError(f'Unexpected archive layout: {entry.filename}')
                    with zipped.open(entry) as source:
                        copy(source, PurePosixPath('img') / path, entry.file_size)

        for track in tracks:
            if track.is_symlink() or not track.is_file() or track.suffix.lower() not in AUDIO_TYPES:
                raise ValueError(f'Expected a local audio file: {track}')
            with track.open('rb') as source:
                copy(source, PurePosixPath('audio') / track.name, track.stat().st_size)
        root.rename(output)
    return len(seen)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('output', type=Path, help='New Assets directory')
    cli.add_argument('--archive', type=Path, action='append', default=[])
    cli.add_argument('--audio', type=Path, action='append', default=[])
    args = cli.parse_args()
    if not args.archive and not args.audio:
        cli.error('Provide at least one archive or audio file')
    try:
        count = prepare(args.output, args.archive, args.audio)
    except (OSError, ValueError, BadZipFile, RuntimeError) as error:
        cli.exit(1, f'{error}\n')
    print(f'Staged {count} local files in {args.output}')


if __name__ == '__main__':
    main()
