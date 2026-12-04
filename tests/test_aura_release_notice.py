"""Offline source integration checks; no Android toolchain required."""
import re
import unittest
import xml.etree.ElementTree as ET

from test_release_identity import ID, JAVA, MAIN


class AuraReleaseNoticeContracts(unittest.TestCase):
    def test_foreground_check_waits_until_after_normal_navigation(self):
        activity = (JAVA / 'MainActivity.kt').read_text()
        self.assertRegex(activity, r'(?s)AppNavigation\(.*?AuraMinisReleaseNotice\.isAuraMinis'
                                   r'.*?repeatOnLifecycle\(Lifecycle\.State\.RESUMED\)'
                                   r'\s*\{\s*delay\(3_000\)\s*AuraMinisReleaseNotice\.check')
        about = (JAVA / 'ui/settings/AboutScreen.kt').read_text()
        self.assertIn('AuraMinisReleaseNoticeSection()', about)
        self.assertNotIn('CheckUpdateSection()', about)

    def test_release_checker_only_requests_fork_metadata(self):
        source = (JAVA / 'release/AuraMinisReleaseNotice.kt').read_text()
        policy = (JAVA / 'release/AuraMinisReleasePolicy.kt').read_text()
        self.assertIn(f'APPLICATION_ID = "{ID}"', policy)
        self.assertIn('REPOSITORY = "Steven-king123/AuraMinis"', policy)
        self.assertIn('"https://api.github.com/repos/$REPOSITORY/releases/latest"', policy)
        self.assertIn('context.packageName == AuraMinisReleasePolicy.APPLICATION_ID', source)
        self.assertEqual(['AuraMinisReleasePolicy.LATEST_API_URL'], re.findall(r'\.url\(([^)]*)\)', source))
        for entry in ('.followRedirects(false)', 'Dispatchers.IO', 'invokeOnCancellation { call.cancel() }',
                      'source.request(MAX_JSON_BYTES + 1)', 'requestMutex.tryLock()'):
            self.assertIn(entry, source)
        for legacy in ('UpdateChecker', 'UpdateStateStore', 'DownloadManager', 'PackageInstaller'):
            self.assertNotIn(legacy, source)

    def test_about_links_are_user_actions_and_strings_match_in_all_locales(self):
        ui = (JAVA / 'ui/settings/AuraMinisReleaseNoticeSection.kt').read_text()
        self.assertEqual(['githubUrl', 'mirrorUrl'], re.findall(r'onClick = \{ openExternalUrl\(context, (\w+)\) \}', ui))
        self.assertIn('release?.githubUrl ?: AuraMinisReleasePolicy.RELEASES_URL', ui)
        self.assertIn('if (mirrorUrl != null)', ui)
        expected = set(re.findall(r'R\.string\.(aura_release_\w+)', ui))
        resources = sorted((MAIN / 'res').glob('values*/strings_aura_release.xml'))
        self.assertEqual({'values', 'values-zh', 'values-zh-rTW'}, {p.parent.name for p in resources})
        for path in resources:
            strings = ET.parse(path).findall('string')
            self.assertEqual(expected, {s.get('name') for s in strings}, path)
            self.assertEqual(len(expected), len(strings), path)
            available = next(s for s in strings if s.get('name') == 'aura_release_available')
            self.assertIn('%1$s', available.text, path)


if __name__ == '__main__':
    unittest.main()
