import unittest

from export_story import export_story


class ExportStoryTest(unittest.TestCase):
    def test_keeps_markup_and_macros_as_data(self):
        pack = export_story('''<tw-storydata format="SugarCube" startnode="1">
        <script>not included</script>
        <tw-passagedata pid="1" name="Start" tags="intro help">&lt;b&gt;Hi&lt;/b&gt; &lt;&lt;set $x to 1&gt;&gt; [[Next]]</tw-passagedata>
        <tw-passagedata pid="2" name="Next">Done</tw-passagedata></tw-storydata>''')
        self.assertEqual(pack['start_id'], '1')
        self.assertEqual(pack['passages'][0], {
            'id': '1', 'name': 'Start', 'tags': ['intro', 'help'],
            'source': '<b>Hi</b> <<set $x to 1>> [[Next]]',
            'static_link_candidates': ['Next'], 'macro_counts': {'set': 1},
        })
        self.assertEqual(len(pack['passages']), 2)
