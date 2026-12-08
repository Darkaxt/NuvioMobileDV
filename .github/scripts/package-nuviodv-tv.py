"""Package and verify a signed TV build for device acceptance before publication."""
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import re
import shutil

root = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location('tv_verify', Path(__file__).with_name('verify-nuviodv-tv.py'))
verifier = importlib.util.module_from_spec(spec)
spec.loader.exec_module(verifier)

metadata_files = list((root / 'app/build/outputs/apk/full/release').glob('output-metadata.json'))
assert len(metadata_files) == 1, 'Expected one release metadata file'
metadata_file = metadata_files[0]
metadata = json.loads(metadata_file.read_text(encoding='utf-8'))
assert len(metadata['elements']) == 1, 'Expected one ARMv7 release APK'
apk = metadata_file.parent / metadata['elements'][0]['outputFile']
output = root / 'release-assets'
output.mkdir(exist_ok=True)
version, _ = verifier.app_version(root)
target = output / f'NuvioDV-TV-{version}-armeabi-v7a.apk'
shutil.copyfile(apk, target)
tools_root = Path(os.environ['ANDROID_HOME']) / 'build-tools'
tools = max((p for p in tools_root.iterdir() if p.is_dir() and re.fullmatch(r'\d+(\.\d+)+', p.name)),
            key=lambda p: tuple(map(int, p.name.split('.'))))
verifier.verify(target, tools, root / 'app/libs/mpv-armv7-native-manifest.json', output / 'verification.json')
shutil.copyfile(root / 'app/libs/mpv-armv7-native-manifest.json', output / 'native-manifest.json')
(output / 'SHA256SUMS').write_text(f'{hashlib.sha256(target.read_bytes()).hexdigest()}  {target.name}\n', encoding='utf-8')

# Check the actual generated release configuration without revealing its values.
config_files = list((root / 'app/build/generated/source/buildConfig').rglob('BuildConfig.java'))
assert len(config_files) == 1, 'Missing generated release BuildConfig'
config = config_files[0].read_text(encoding='utf-8')
for name in ('SUPABASE_URL', 'SUPABASE_ANON_KEY', 'SUPABASE_FALLBACK_URL', 'TRAKT_CLIENT_ID',
             'TRAKT_CLIENT_SECRET', 'SIMKL_CLIENT_ID', 'MDBLIST_CLIENT_ID', 'TMDB_API_KEY'):
    assert re.search(r'\b' + name + r'\s*=\s*"[^"\s][^"]*";', config), f'Missing packaged auth configuration: {name}'
print('Authenticated release configuration is present; values withheld.')
