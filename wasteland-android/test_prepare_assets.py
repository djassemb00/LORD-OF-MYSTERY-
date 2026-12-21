import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

from prepare_assets import prepare


class PrepareAssetsTest(unittest.TestCase):
    def test_stages_expected_android_layout(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            archive = root / 'events.zip'
            with ZipFile(archive, 'w') as zipped:
                zipped.writestr('events/cover.png', b'image')
            track = root / 'theme.mp3'
            track.write_bytes(b'audio')
            self.assertEqual(prepare(root / 'Assets', [archive], [track]), 2)
            self.assertEqual((root / 'Assets/img/events/cover.png').read_bytes(), b'image')
            self.assertEqual((root / 'Assets/audio/theme.mp3').read_bytes(), b'audio')

    def test_traversal_aborts_without_publishing_partial_output(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            archive = root / 'events.zip'
            with ZipFile(archive, 'w') as zipped:
                zipped.writestr('events/cover.png', b'image')
                zipped.writestr('events/../../outside.png', b'untrusted')
            with self.assertRaisesRegex(ValueError, 'Unsafe archive path'):
                prepare(root / 'Assets', [archive], [])
            self.assertFalse((root / 'Assets').exists())
            self.assertFalse((root / 'outside.png').exists())
