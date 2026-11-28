"""Exercise the maintained fork release configuration helper with fake values."""
import base64
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

SCRIPT = Path(__file__).with_name('configure-nuviodv-release.sh').resolve()
BASH = os.environ.get('TV_TEST_BASH', 'C:/Program Files/Git/bin/bash.exe' if os.name == 'nt' else '/bin/bash')


class RuntimeConfigurationTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.output = self.root / 'runtime.properties'

    def configure(self, text, missing=None):
        env = os.environ.copy()
        env.update(RUNTIME_PROPERTIES_BASE64=base64.b64encode(text.encode()).decode(),
                   MDBLIST_CLIENT_ID='fixture-mdblist', TMDB_API_KEY='fixture-tmdb',
                   KEYSTORE_BASE64=base64.b64encode(b'fixture-keystore').decode(),
                   STORE_PASSWORD='fixture-store', KEY_ALIAS='fixture-alias', KEY_PASSWORD='fixture-key',
                   RUNNER_TEMP=self.root.as_posix(), OUTPUT_PROPERTIES=self.output.as_posix(),
                   TMPDIR=self.root.as_posix())
        if missing:
            env.pop(missing, None)
        return subprocess.run([BASH, str(SCRIPT)], env=env, text=True, capture_output=True)

    def test_auth_configuration_is_required_and_unsafe_bindings_are_replaced(self):
        required = {'NUVIO_SUPABASE_URL': 'https://fixture-primary.invalid',
                    'NUVIO_SUPABASE_ANON_KEY': 'fixture-anon',
                    'NUVIO_SUPABASE_FALLBACK_URL': 'https://fixture-fallback.invalid',
                    'TRAKT_CLIENT_ID': 'fixture-trakt', 'TRAKT_CLIENT_SECRET': 'fixture-secret',
                    'SIMKL_CLIENT_ID': 'fixture-simkl', 'TMDB_API_KEY': 'fixture-tmdb'}
        complete = '\n'.join(f'{key}={value}' for key, value in required.items())
        self.assertNotEqual(0, self.configure('NUVIO_SUPABASE_URL=https://incomplete.invalid').returncode)
        self.assertNotEqual(0, self.configure(complete, missing='MDBLIST_CLIENT_ID').returncode)
        self.assertNotEqual(0, self.configure(complete, missing='TMDB_API_KEY').returncode)
        result = self.configure(complete + '\nsdk.dir=/stale-sdk\nNUVIO_RELEASE_STORE_FILE=/stale.jks\nMDBLIST_CLIENT_ID=stale\nTMDB_API_KEY=stale\n')
        self.assertEqual(0, result.returncode, result.stderr)
        properties = dict(line.split('=', 1) for line in self.output.read_text().splitlines() if '=' in line)
        for key, value in required.items():
            self.assertEqual(value, properties[key])
        self.assertNotIn('sdk.dir', properties)
        self.assertEqual('fixture-mdblist', properties['MDBLIST_CLIENT_ID'])
        self.assertEqual('fixture-keystore', (self.root / 'nuviodv-release.jks').read_text())
        self.assertEqual(1, self.output.read_text().count('MDBLIST_CLIENT_ID='))
        self.assertEqual(1, self.output.read_text().count('TMDB_API_KEY='))
        self.assertNotIn('fixture-anon', result.stdout + result.stderr)
        self.assertNotIn('fixture-secret', result.stdout + result.stderr)
        self.assertNotIn('fixture-tmdb', result.stdout + result.stderr)


if __name__ == '__main__':
    unittest.main()
