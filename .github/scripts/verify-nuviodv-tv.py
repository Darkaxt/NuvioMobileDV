"""Verify actual TV delivery contents without logging runtime credentials."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import struct
import subprocess
import zipfile

SIGNER = '1fb94424753a90f993c678b6fa4322579253bb303f22c335db395a9e2557d571'
PACKAGE = 'com.darkaxt.nuviodv.tv'
AUTH_LOG_MARKERS = (
    b'startDeviceLoginSession begin nonce=',
    b'rpc start_tv_login_session request nonce=',
    b'exchangeTvLoginSession request url=',
)

ROOT = Path(__file__).resolve().parents[2]


def app_version(root=ROOT):
    """Return (versionName, versionCode) declared in app/build.gradle.kts."""
    gradle = (root / 'app/build.gradle.kts').read_text(encoding='utf-8')
    names = re.findall(r'^\s*versionName\s*=\s*"([^"]+)"', gradle, re.M)
    codes = re.findall(r'^\s*versionCode\s*=\s*(\d+)', gradle, re.M)
    assert len(names) == 1 and len(codes) == 1, 'Expected one versionName and versionCode'
    # X.Y.Z-nuviodv.N was the form up to 1.1.1-nuviodv.3; it still builds, but the workflow no longer publishes it.
    assert re.fullmatch(r'\d+\.\d+\.\d+(-nuviodv)?\.[1-9]\d*', names[0]), 'Fork version must be X.Y.Z.N'
    return names[0], int(codes[0])


def verify(apk, tools, native_manifest, output):
    version, code = app_version()
    aapt = tools / ('aapt2.exe' if os.name == 'nt' else 'aapt2')
    apksigner = tools / ('apksigner.bat' if os.name == 'nt' else 'apksigner')
    badging = subprocess.check_output([str(aapt), 'dump', 'badging', str(apk)], text=True)
    assert f"package: name='{PACKAGE}' versionCode='{code}' versionName='{version}'" in badging, 'Package/version mismatch'
    assert "application-label:'NuvioDV'" in badging, 'Fork label missing'
    assert "native-code: 'armeabi-v7a'" in badging, 'Native ABI mismatch'
    assert 'android.intent.category.LEANBACK_LAUNCHER' in badging or 'leanback-launchable-activity:' in badging, 'TV launcher missing'
    signing = subprocess.check_output([str(apksigner), '-JXmx128M', '-JXms16M', 'verify', '--verbose', '--print-certs', str(apk)], text=True)
    fingerprints = re.findall(r'certificate SHA-256 digest: ([0-9a-fA-F]+)', signing)
    assert fingerprints and all(value.lower() == SIGNER for value in fingerprints), 'Dedicated fork signer mismatch'
    manifest = json.loads(native_manifest.read_text(encoding='utf-8'))
    assert manifest['abi'] == 'armeabi-v7a', 'Unqualified native manifest ABI'
    with zipfile.ZipFile(apk) as archive:
        dex_entries = [n for n in archive.namelist() if re.fullmatch(r'classes\d*\.dex', n)]
        assert dex_entries, 'Application DEX missing'
        for name in dex_entries:
            dex = archive.read(name)
            assert not any(marker in dex for marker in AUTH_LOG_MARKERS), 'Credential-bearing auth log diagnostics remain in release DEX'
        native_entries = [n for n in archive.namelist() if n.startswith('lib/') and n.endswith('.so')]
        assert native_entries and all(n.startswith('lib/armeabi-v7a/') for n in native_entries), 'Foreign native ABI packaged'
        for name in native_entries:
            with archive.open(name) as stream:
                header = stream.read(20)
            assert header[:5] == b'\x7fELF\x01' and header[5] == 1 and struct.unpack('<H', header[18:20])[0] == 40, f'Invalid ARM32 ELF: {name}'
        for name, record in manifest['libraries'].items():
            digest = hashlib.sha256(archive.read('lib/armeabi-v7a/' + name)).hexdigest()
            assert digest == record['sha256'], f'Qualified native library changed: {name}'
    report = {'package': PACKAGE, 'version': version, 'versionCode': code,
              'abi': 'armeabi-v7a', 'signerSha256': SIGNER,
              'apkSha256': hashlib.sha256(apk.read_bytes()).hexdigest(),
              'nativeSource': manifest.get('source_commit'), 'nativeAarSha256': manifest['aar_sha256'],
              'verifiedNativeLibraries': len(manifest['libraries']),
              'credentialAuthLogMarkersAbsent': True, 'checks': 'passed'}
    output.write_text(json.dumps(report, indent=2) + '\n', encoding='utf-8')
    print(json.dumps(report, indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('apk', type=Path)
    parser.add_argument('--build-tools', type=Path, required=True)
    parser.add_argument('--native-manifest', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    verify(args.apk, args.build_tools, args.native_manifest, args.output)
