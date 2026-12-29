"""Check the TV version form and the one-time bridge release, with a fake gh."""
import importlib.util
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

SCRIPTS = Path(__file__).resolve().parent
WORKFLOW = (SCRIPTS.parent / 'workflows/android-release.yml').read_text(encoding='utf-8')
BASH = os.environ.get('TV_TEST_BASH', 'C:/Program Files/Git/bin/bash.exe' if os.name == 'nt' else '/bin/bash')
spec = importlib.util.spec_from_file_location('tv_verify', SCRIPTS / 'verify-nuviodv-tv.py')
verifier = importlib.util.module_from_spec(spec)
spec.loader.exec_module(verifier)


class TvReleaseVersionTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)

    def app_version(self, name):
        (self.root / 'app').mkdir(exist_ok=True)
        (self.root / 'app/build.gradle.kts').write_text(f'versionCode = 11104\nversionName = "{name}"\n', encoding='utf-8')
        return verifier.app_version(self.root)

    def test_version_forms(self):
        for name in ('1.1.1.4', '1.1.1.1000', '1.1.1-nuviodv.3'):
            self.assertEqual((name, 11104), self.app_version(name))
        for name in ('1.1.1', '1.1.1.0', '1.1.1-beta.4', '1.1.1.4.5'):
            with self.subTest(name), self.assertRaises(AssertionError):
                self.app_version(name)

    def bridge(self, version, tags):
        """Run the script and return (result, the gh release calls)."""
        (self.root / 'gh').write_text(
            '#!/bin/bash\nif [[ $1 == api ]]; then printf "%s\\n" $FAKE_TAGS; else printf "%s\\n" "$@" >> calls; fi\n',
            encoding='utf-8', newline='\n')
        (self.root / 'gh').chmod(0o755)
        (self.root / 'calls').write_text('')
        env = os.environ | {'VERSION': version, 'FAKE_TAGS': ' '.join(tags),
                            'GITHUB_REPOSITORY': 'owner/repo', 'GITHUB_SHA': 'abc'}
        script = (SCRIPTS / 'publish-nuviodv-tv-bridge.sh').as_posix()
        result = subprocess.run([BASH, '-c', f'PATH="$PWD:$PATH"; source "{script}"'],
                                cwd=self.root, env=env, text=True, capture_output=True)
        return result, (self.root / 'calls').read_text().splitlines()

    def test_first_release_with_four_numbers_gets_a_bridge(self):
        result, calls = self.bridge('1.1.1.4', ['v1.1.0.54', 'v1.1.0-nuviodv.53', 'tv-v1.1.1-nuviodv.3'])
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual(['release', 'create', 'tv-v1.1.1-nuviodv.4'], calls[:3])
        self.assertIn('--latest=false', calls)
        self.assertIn('NuvioDV-TV-1.1.1.4-armeabi-v7a.apk', calls)
        title = calls[calls.index('--title') + 1]
        self.assertTrue(title.startswith('NuvioDV TV '), 'The phone app would read a bare version as its own release')

    def test_no_bridge_afterwards_or_twice(self):
        for tags in (['tv-v1.1.1.4', 'tv-v1.1.1-nuviodv.4'], ['tv-v1.1.1-nuviodv.5']):
            with self.subTest(tags):
                result, calls = self.bridge('1.1.1.5', tags)
                self.assertEqual((0, []), (result.returncode, calls), result.stderr)

    def test_refuses_the_old_form(self):
        result, calls = self.bridge('1.1.1-nuviodv.4', [])
        self.assertEqual((1, []), (result.returncode, calls))

    def test_the_workflow_publishes_the_bridge_first_and_never_as_latest(self):
        bridge = WORKFLOW.index('publish-nuviodv-tv-bridge.sh')
        self.assertLess(bridge, WORKFLOW.index('gh release create'))
        self.assertIn('--title "NuvioDV TV $VERSION" --latest=false', WORKFLOW)

    def test_gradle_asks_the_maven_central_mirror_first(self):
        # Maven Central sometimes refuses GitHub's runners.
        self.assertEqual(WORKFLOW.count('./gradlew '), WORKFLOW.count('--init-script .github/maven-mirror.init.gradle'))
        self.assertEqual(WORKFLOW.count(':app:testFullReleaseUnitTest'), WORKFLOW.count('-Drobolectric.dependency.repo.url='))


if __name__ == '__main__':
    unittest.main()
