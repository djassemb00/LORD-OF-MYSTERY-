import tempfile
import unittest
from pathlib import Path

from audit_story import audit


class AuditStoryTest(unittest.TestCase):
    def test_static_links_setters_dynamic_queries_and_audio(self):
        pack = {'start_id': '1', 'passages': [
            {'id': '1', 'name': 'Start', 'source': (
                '[[Next|Target][$x to 1]] [[Missing]] [[previous()]] '
                '<<cacheaudio "theme" "./Assets/audio/theme.mp3">> <<audio "theme" loop play>> '
                '<<audio ":all" stop>> <<audio "unknown" play>>'
            )},
            {'id': '2', 'name': 'Target', 'source': ''},
        ]}
        result = audit(pack)
        self.assertEqual(result['link_counts'], {
            'resolved': 1, 'unresolved_candidates': 1, 'dynamic_candidates': 1, 'with_setter': 1,
        })
        self.assertEqual(result['link_issues'], {'Missing': ['1']})
        self.assertEqual(result['unresolved_audio_track_candidates'], ['unknown'])

    def test_checks_asset_files_only_inside_selected_root(self):
        pack = {'start_id': '1', 'passages': [
            {'id': '1', 'name': 'Start', 'source': '<img src="./Assets/ok.png"><img src="Assets/../no.png">'},
        ]}
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / 'ok.png').touch()
            self.assertEqual(audit(pack, root)['missing_local_assets'], ['Assets/../no.png'])
