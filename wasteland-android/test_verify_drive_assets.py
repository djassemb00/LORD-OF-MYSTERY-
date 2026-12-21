import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

from verify_drive_assets import inventory


class DriveAssetTest(unittest.TestCase):
    def test_reports_missing_separately_from_unchecked(self):
        with tempfile.TemporaryDirectory() as folder:
            archive = Path(folder) / 'events.zip'
            with ZipFile(archive, 'w') as file:
                file.writestr('events/cover.png', b'')
                file.writestr('events/../unsafe.png', b'')
            report = {'asset_references': ['Assets/img/events/cover.png', 'Assets/img/events/absent.png',
                                          'Assets/img/npc/frank.png', 'Assets/audio/theme.mp3']}
            self.assertEqual(inventory(report, ['theme.mp3'], [archive]), {
                'matched': ['Assets/audio/theme.mp3', 'Assets/img/events/cover.png'],
                'not_listed': ['Assets/img/events/absent.png'],
                'not_checked': ['Assets/img/npc/frank.png'],
            })
