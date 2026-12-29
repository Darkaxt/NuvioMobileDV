import hashlib
import os
import shutil
import subprocess
import tempfile
import textwrap
import unittest
from pathlib import Path


REPOSITORY_ROOT = Path(__file__).resolve().parents[2]
WORKFLOW = REPOSITORY_ROOT / ".github" / "workflows" / "nuviodv-upstream-sync.yml"
RELEASE_WORKFLOW = REPOSITORY_ROOT / ".github" / "workflows" / "nuviodv-android-release.yml"
APP_UPDATER_REPOSITORY = (
    REPOSITORY_ROOT
    / "composeApp"
    / "src"
    / "commonMain"
    / "kotlin"
    / "com"
    / "nuvio"
    / "app"
    / "features"
    / "updater"
    / "AppUpdaterRepository.kt"
)
PLAYER_CONTROLS = (
    REPOSITORY_ROOT
    / "composeApp"
    / "src"
    / "commonMain"
    / "kotlin"
    / "com"
    / "nuvio"
    / "app"
    / "features"
    / "player"
    / "PlayerControls.kt"
)
PLAYER_TIMELINE = PLAYER_CONTROLS.with_name("PlayerTimeline.kt")


class NuvioDvUpstreamSyncWorkflowTest(unittest.TestCase):
    def test_every_tracked_submodule_has_a_url_mapping(self) -> None:
        entries = subprocess.check_output(['git', 'ls-files', '--stage'], cwd=REPOSITORY_ROOT, text=True).splitlines()
        gitlinks = {entry.split('\t', 1)[1] for entry in entries if entry.startswith('160000 ')}
        paths = subprocess.check_output(['git', 'config', '--file', '.gitmodules', '--get-regexp',
            r'^submodule\..*\.path$'], cwd=REPOSITORY_ROOT, text=True).splitlines()
        configured = {}
        for line in paths:
            key, path = line.split(' ', 1)
            configured[path] = subprocess.check_output(['git', 'config', '--file', '.gitmodules',
                '--get', key.removesuffix('.path') + '.url'], cwd=REPOSITORY_ROOT, text=True).strip()
        self.assertEqual(set(), gitlinks - {path for path, url in configured.items() if url})

    def test_release_requires_complete_android_host_suite_on_linux(self) -> None:
        command = './gradlew :composeApp:testAndroidHostTest'
        self.assertIn(command, self.release_workflow)
        self.assertLess(self.release_workflow.index(command),
                        self.release_workflow.index('- name: Build signed release APKs'))

    def test_gradle_asks_the_maven_central_mirror_first(self) -> None:
        # Maven Central sometimes refuses GitHub's runners.
        for path in (WORKFLOW, RELEASE_WORKFLOW, WORKFLOW.with_name("nuviodv-android-tests.yml")):
            text = path.read_text(encoding="utf-8")
            self.assertEqual(text.count("./gradlew "), text.count("--init-script .github/maven-mirror.init.gradle"), path.name)
            self.assertEqual(":composeApp:testAndroidHostTest" in text, "-Drobolectric.dependency.repo.url=" in text, path.name)

    @classmethod
    def setUpClass(cls) -> None:
        cls.workflow = WORKFLOW.read_text(encoding="utf-8")
        cls.release_workflow = RELEASE_WORKFLOW.read_text(encoding="utf-8")
        cls.app_updater_repository = APP_UPDATER_REPOSITORY.read_text(encoding="utf-8")
        cls.player_controls = PLAYER_CONTROLS.read_text(encoding="utf-8")
        cls.player_timeline = PLAYER_TIMELINE.read_text(encoding="utf-8")

    def test_runs_daily_and_can_be_dispatched_manually(self) -> None:
        self.assertIn("schedule:", self.workflow)
        self.assertIn("cron: '17 4 * * *'", self.workflow)
        self.assertIn("workflow_dispatch:", self.workflow)

    def test_pushes_but_never_releases_unaudited(self) -> None:
        # Releases are dispatched by the maintainer after the pre-deployment audit.
        self.assertIn("contents: write", self.workflow)
        self.assertNotIn("actions: write", self.workflow)
        self.assertNotIn("nuviodv-android-release.yml", self.workflow)

    def test_syncs_only_the_authoritative_upstream_branch(self) -> None:
        self.assertIn("https://github.com/NuvioMedia/NuvioMobile.git", self.workflow)
        self.assertIn("git fetch --no-tags upstream cmp-rewrite", self.workflow)
        self.assertIn("git merge --no-commit --no-ff upstream/cmp-rewrite", self.workflow)

    def test_conflict_exception_is_limited_to_the_version_file(self) -> None:
        self.assertIn("allowed_conflict='iosApp/Configuration/Version.xcconfig'", self.workflow)
        self.assertIn('[[ "${conflicts[0]}" == "${allowed_conflict}" ]]', self.workflow)
        self.assertIn("git merge --abort", self.workflow)

    def test_preserves_fork_workflows_during_upstream_merges(self) -> None:
        self.assertIn('pre_merge_head="$(git rev-parse HEAD)"', self.workflow)
        self.assertIn('git diff --name-only "${pre_merge_head}" -- .github/workflows', self.workflow)
        self.assertIn('git checkout "${pre_merge_head}" -- "${workflow_path}"', self.workflow)
        self.assertIn('git rm -- "${workflow_path}"', self.workflow)

    def test_real_workflow_conflict_is_preserved_before_application_conflicts_are_checked(self) -> None:
        step = self.workflow.split('      - name: Merge upstream history', 1)[1]
        step = step.split('      - name: Advance the NuvioDV release version', 1)[0]
        script = textwrap.dedent(step.split('        run: |\n', 1)[1])
        bash = (str(Path(os.environ.get('ProgramFiles', r'C:\Program Files')) / 'Git/bin/bash.exe')
                if os.name == 'nt' else shutil.which('bash'))
        self.assertTrue(bash)
        cases = ((False, False, False), (False, True, False), (True, True, False), (False, False, True))
        for application_conflict, version_conflict, missing_tip in cases:
            with self.subTest(application_conflict=application_conflict, version_conflict=version_conflict, missing_tip=missing_tip), tempfile.TemporaryDirectory() as folder:
                root = Path(folder)
                repo = root / 'repo'
                repo.mkdir()
                def git(*args: str) -> str:
                    return subprocess.check_output(['git', '-C', str(repo), *args], text=True).strip()
                git('init', '-b', 'main')
                git('config', 'user.name', 'NuvioDV contract')
                git('config', 'user.email', 'contract@example.invalid')
                workflow = repo / '.github/workflows/android-release.yml'
                version = repo / 'iosApp/Configuration/Version.xcconfig'
                workflow.parent.mkdir(parents=True)
                version.parent.mkdir(parents=True)
                workflow.write_text('base workflow\n')
                version.write_text('base version\n')
                (repo / 'app.txt').write_text('base application\n')
                git('add', '.')
                git('commit', '-m', 'base')
                base = git('rev-parse', 'HEAD')
                workflow.write_text('fork workflow\n')
                version.write_text('fork version\n')
                if application_conflict:
                    (repo / 'app.txt').write_text('fork application\n')
                git('add', '.')
                git('commit', '-m', 'fork')
                fork = git('rev-parse', 'HEAD')
                git('checkout', '--detach', base)
                workflow.write_text('upstream workflow\n')
                if version_conflict:
                    version.write_text('upstream version\n')
                (repo / 'app.txt').write_text('upstream application\n')
                git('add', '.')
                git('commit', '-m', 'upstream')
                if not missing_tip:
                    git('update-ref', 'refs/remotes/upstream/cmp-rewrite', 'HEAD')
                git('checkout', 'main')
                (root / 'merge.sh').write_text(script, newline='\n')
                result = subprocess.run([bash, '../merge.sh'], cwd=repo, capture_output=True, text=True)
                self.assertEqual(1 if application_conflict or missing_tip else 0, result.returncode, result.stdout + result.stderr)
                self.assertEqual('fork workflow\n', workflow.read_text())
                self.assertEqual('fork version\n', version.read_text())
                self.assertEqual(fork, git('rev-parse', 'HEAD'))
                if application_conflict or missing_tip:
                    self.assertEqual('fork application\n' if application_conflict else 'base application\n', (repo / 'app.txt').read_text())
                    self.assertFalse((repo / '.git/MERGE_HEAD').exists())
                else:
                    self.assertEqual('upstream application\n', (repo / 'app.txt').read_text())
                    self.assertFalse(git('diff', '--name-only', '--diff-filter=U'))

    def test_verifies_the_fork_before_push(self) -> None:
        self.assertIn("test_advance_nuviodv_version.py", self.workflow)
        self.assertIn("test-configure-nuviodv-release.sh", self.workflow)
        self.assertIn(": > local.properties", self.workflow)
        self.assertIn(":androidApp:assembleFullDebug", self.workflow)
        for abi in ("arm64-v8a", "armeabi-v7a"):
            self.assertIn(abi, self.workflow)
        self.assertIn("verify-nuviodv-mpv-abi.sh", self.workflow)
        self.assertIn("id: sync_commit", self.workflow)
        self.assertIn('echo "sha=$(git rev-parse HEAD)" >> "${GITHUB_OUTPUT}"', self.workflow)
        self.assertIn("git push origin HEAD:cmp-rewrite", self.workflow)

    def test_release_checks_out_the_exact_synced_commit(self) -> None:
        self.assertIn("source_sha:", self.release_workflow)
        self.assertIn("ref: ${{ inputs.source_sha || github.sha }}", self.release_workflow)
        self.assertIn("REQUESTED_SOURCE_SHA: ${{ inputs.source_sha }}", self.release_workflow)
        self.assertIn('[[ "${source_sha}" == "${REQUESTED_SOURCE_SHA}" ]]', self.release_workflow)
        self.assertIn("SOURCE_SHA: ${{ steps.release.outputs.source_sha }}", self.release_workflow)
        self.assertIn('--target "${SOURCE_SHA}"', self.release_workflow)

    def test_native_player_pin_matches_binary_and_both_workflows(self) -> None:
        readme = (REPOSITORY_ROOT / "README.md").read_text(encoding="utf-8")
        for native_path in (
            "composeApp/libs/lib-mpv-android-libdovi-arm64.aar",
            "composeApp/libs/jni-mpv-android-libdovi-armeabi-v7a.aar",
        ):
            digest = hashlib.sha256((REPOSITORY_ROOT / native_path).read_bytes()).hexdigest()
            checksum_path = native_path + ".sha256"
            self.assertEqual(
                f"{digest}  {native_path}",
                (REPOSITORY_ROOT / checksum_path).read_text(encoding="utf-8").strip(),
            )
            for workflow in (self.workflow, self.release_workflow):
                self.assertTrue(f"sha256sum --check {checksum_path}" in workflow,
                                "Both sync and release workflows must verify every native checksum")
            self.assertIn(digest.upper(), readme)

    def test_armv7_payload_is_jni_only_and_matches_its_manifest(self) -> None:
        import json
        import zipfile

        armv7 = REPOSITORY_ROOT / "composeApp/libs/jni-mpv-android-libdovi-armeabi-v7a.aar"
        # Must stay outside the lib-*.aar dependency fileTree so wrapper classes are not duplicated.
        self.assertFalse(armv7.name.startswith("lib-"))
        manifest = json.loads(
            armv7.with_name(armv7.stem + ".native-manifest.json").read_text(encoding="utf-8")
        )
        self.assertEqual("armeabi-v7a", manifest["abi"])
        self.assertEqual(hashlib.sha256(armv7.read_bytes()).hexdigest(), manifest["aar_sha256"])
        with zipfile.ZipFile(armv7) as archive:
            libraries = {
                Path(name).name: hashlib.sha256(archive.read(name)).hexdigest()
                for name in archive.namelist()
                if name.startswith("jni/armeabi-v7a/") and name.endswith(".so")
            }
        self.assertEqual(
            {name: entry["sha256"] for name, entry in manifest["libraries"].items()}, libraries
        )
        gradle = (REPOSITORY_ROOT / "androidApp/build.gradle.kts").read_text(encoding="utf-8")
        self.assertIn('"composeApp/libs/jni-mpv-android-libdovi-armeabi-v7a.aar"', gradle)
        self.assertIn("addGeneratedSourceDirectory", gradle)

    def test_every_launcher_alias_is_also_an_android_tv_launcher(self) -> None:
        import re

        main = (REPOSITORY_ROOT / "androidApp/src/main/AndroidManifest.xml").read_text(encoding="utf-8")
        full = (REPOSITORY_ROOT / "androidApp/src/full/AndroidManifest.xml").read_text(encoding="utf-8")
        activity = re.compile(r'<activity\s(?:(?!</activity>).)*?android:name="([^"]+)"(?:(?!</activity>).)*?</activity>', re.S)
        launchers = {m.group(1) for m in activity.finditer(main) if "android.intent.category.LAUNCHER" in m.group(0)}
        tv = {m.group(1) for m in activity.finditer(full) if "android.intent.category.LEANBACK_LAUNCHER" in m.group(0)}
        self.assertTrue(launchers)
        self.assertEqual(launchers, tv)
        self.assertIn('android:banner="@drawable/nuviodv_tv_banner"', full)
        self.assertTrue((REPOSITORY_ROOT / "androidApp/src/full/res/drawable-xhdpi/nuviodv_tv_banner.png").is_file())
        for feature in ("android.software.leanback", "android.hardware.touchscreen"):
            self.assertRegex(full, rf'android:name="{re.escape(feature)}"\s+android:required="false"')

    def test_release_publishes_and_verifies_both_arm_abis(self) -> None:
        for abi in ("arm64-v8a", "armeabi-v7a"):
            self.assertIn(abi, self.release_workflow)
        self.assertIn("verify-nuviodv-mpv-abi.sh", self.release_workflow)
        self.assertIn('[[ "${#apk_paths[@]}" -eq 2 ]]', self.release_workflow)
        self.assertIn('gh release create "${RELEASE_TAG}" "${apk_paths[@]}"', self.release_workflow)
        script = (REPOSITORY_ROOT / ".github/scripts/verify-nuviodv-mpv-abi.sh").read_text(encoding="utf-8")
        for expected in ("ELF64", "AArch64", "ELF32", "ARM", "dovi_parse_rpu"):
            self.assertIn(expected, script)

    def test_release_requires_and_verifies_mdblist_client_identifier(self) -> None:
        self.assertIn(
            "MDBLIST_CLIENT_ID: ${{ secrets.NUVIODV_MDBLIST_CLIENT_ID }}",
            self.release_workflow,
        )
        self.assertIn(
            "RUNTIME_PROPERTIES_BASE64 MDBLIST_CLIENT_ID KEYSTORE_BASE64",
            self.release_workflow,
        )
        self.assertIn(
            "composeApp/build/generated/runtime-config/kotlin/com/nuvio/app/features/mdblist/MdbListConfig.kt",
            self.release_workflow,
        )
        self.assertIn(
            "grep -Eq 'const val CLIENT_ID = \"[^\"]+\"' \"${mdblist_config}\"",
            self.release_workflow,
        )

    def test_all_published_builds_are_normal_releases(self) -> None:
        self.assertNotIn("authenticated prerelease", self.workflow)
        self.assertNotIn("prerelease:", self.release_workflow)
        self.assertNotIn("--prerelease", self.release_workflow)

    def test_in_app_updater_uses_the_fork_release_feed(self) -> None:
        self.assertIn(
            'url = "https://api.github.com/repos/Darkaxt/NuvioMobileDV/${releasePath(channel)}"',
            self.app_updater_repository,
        )
        self.assertNotIn(
            "https://api.github.com/repos/NuvioMedia/NuvioMobile/",
            self.app_updater_repository,
        )

    def test_playback_details_survive_both_player_control_layouts(self) -> None:
        technical_details_binding = (
            "technicalDetails = if (showTechnicalDetails) "
            "playbackSnapshot.technicalDetailsLine() else null"
        )
        self.assertIn("showTechnicalDetails: Boolean", self.player_controls)
        self.assertEqual(2, self.player_controls.count(technical_details_binding))
        self.assertIn("technicalDetails: String?", self.player_timeline)
        self.assertIn("if (!technicalDetails.isNullOrBlank())", self.player_timeline)
        self.assertIn("text = technicalDetails", self.player_timeline)


if __name__ == "__main__":
    unittest.main()
