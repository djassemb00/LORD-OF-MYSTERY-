import unittest

from inspect_story import StoryParser


class StoryParserTest(unittest.TestCase):
    def test_counts_passages_and_opening_macros(self):
        parser = StoryParser()
        parser.feed('''<tw-storydata format="SugarCube" format-version="2.37.3" startnode="1">
        <script>not executed</script>
        <tw-passagedata pid="1">&lt;&lt;if true&gt;&gt;&lt;&lt;set $x to 1&gt;&gt;&lt;&lt;/if&gt;&gt;</tw-passagedata>
        <tw-passagedata pid="2">Other passage</tw-passagedata></tw-storydata>''')
        self.assertEqual(parser.report(), {
            'format': 'SugarCube', 'format_version': '2.37.3', 'passage_count': 2,
            'start_passage_id': '1', 'macro_counts': {'if': 1, 'set': 1},
        })

    def test_rejects_missing_start(self):
        parser = StoryParser()
        parser.feed('<tw-storydata startnode="2"><tw-passagedata pid="1">x</tw-passagedata></tw-storydata>')
        with self.assertRaisesRegex(ValueError, 'Start passage'):
            parser.report()

    def test_entry_links_report_uses_ids_only(self):
        parser = StoryParser()
        parser.feed('''<tw-storydata startnode="1">
        <tw-passagedata pid="1" name="Start">[[Next]] [[Label-&gt;Next]] [[Next&lt;-Back]] [[Label|Next]] [[Missing]]</tw-passagedata>
        <tw-passagedata pid="2" name="Next">[[Missing]]</tw-passagedata></tw-storydata>''')
        self.assertEqual(parser.report(entry_links=True)['entry_links'], {
            'resolved_target_ids': ['2'], 'unresolved_count': 1,
        })

    def test_macro_counts_can_be_scoped_to_a_passage(self):
        parser = StoryParser()
        parser.feed('''<tw-storydata startnode="1">
        <tw-passagedata pid="1">&lt;&lt;set $x to 1&gt;&gt;</tw-passagedata>
        <tw-passagedata pid="2">&lt;&lt;print $x&gt;&gt;</tw-passagedata></tw-storydata>''')
        self.assertEqual(parser.report(passage_ids=['2'])['passage_macro_counts'], {
            '2': {'print': 1},
        })
        with self.assertRaisesRegex(ValueError, 'Unknown passage IDs'):
            parser.report(passage_ids=['3'])
