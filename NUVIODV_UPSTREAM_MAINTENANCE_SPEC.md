# NuvioDV Upstream Maintenance Specification

Authorization: `already_authorized` by the user on 2026-09-12.

## Requirements

### 2026-12-20 upstream subtitle-sync-panel/MDBList-v2 sync, 1.1.0-nuviodv.39 (COMPLETE)

Wrapper Gradle 9.9.4 (d4a0e54d0, checksums verified). Merge 1b7320bc2 of upstream 172b5c212
(subtitle sync panel on both engines, MDBList scrobble v2); the fork's PlayerEnhancementPanel
stays above upstream's SubtitleSyncPanel. 5adba5802 sets Version.xcconfig 1.1.0-nuviodv.39 /
12308. Host tests 3379 passed, 0 failed; 33 contract tests OK.
Audited by gpt-6.3-astra at 5adba5802: AUTHORIZE (0 findings fixed, 0 declined; nit A5, libmpv
autosync copy stays in the track list after turning sync off, left as is).
Release run 50683045706 published normal Latest v1.1.0-nuviodv.39 at 5adba5802: arm64
c799c78bf672878e72e235c96ab9d396172c1dbf1bb62819981fa1fbc7a5a445, armv7
15387fdd0576163430a791c071c14eb6174f5b1d8bf220d5fbdf7785368692aa; signer 1fb94424...57d571.
No device test.

Older completed entries live in NUVIODV_UPSTREAM_MAINTENANCE_HISTORY.md (#38).

### 2026-12-19 upstream provider-logo/calendar/MDBList-runtime sync, 1.1.0-nuviodv.38 (COMPLETE)

Dispatched sync run 50422779571 merged upstream 451f164b3 (plugin providers keep their manifest
logo #3053, calendar leaves out dropped/paused Nuvio library series #3061, MDBList stops using
the show runtime as episode duration #3051) as 4ce074413, Version.xcconfig 1.1.0-nuviodv.38 /
12307; workflow sync contracts, fork invariants, debug build and APK checks passed.
Audit fixes: 4a1a7f1ef (#33 percentage-only resume fraction on every launch path, #34 dropped
series excluded through every alias, #35 dropped movies no longer hide series, #36 detail
progress bar for percentage-only entries), 2b0cef976 (#33 explicit Details shuffle restart),
300bd50e4 (#37 comment trim for the size ratchet). Gated host tests 473 + 124, debug APK.
Audited by gpt-6.3-astra at 300bd50e4: AUTHORIZE (5 findings fixed, 0 declined).
Release run 50426882161 published normal Latest v1.1.0-nuviodv.38 at 300bd50e4: arm64
0cee1deca5763ad7a22e5f38b3d275d130851c22906bf68e737caa31f60ab925, armv7
66c3425fba1f15e424f7aa9158b50b32729f69b90544c5940b76e46f6e27cf21; signer 1fb94424...57d571
(workflow apksigner). No device test.

### 2026-12-08 NuvioDV TV fork under maintenance (ACTIVE)

- Correction to the 2026-11-29 armeabi-v7a entry below. That entry calls the Codex TV branch unused, but NuvioDV TV is a separate app built from NuvioMedia/NuvioTV (not this mobile code base): com.darkaxt.nuviodv.tv. It is installed on the user's Nokia 8010 Android TV box and is maintained from now on, alongside this mobile fork.
- Maintained line: branch `tv` in Darkaxt/NuvioMobileDV, which starts at `nuviodv-tv-armv7-20261128`; that branch is kept unchanged. Upstream is NuvioTV `main` (stable); `dev` betas are not merged. The fork's own rules live in `NUVIODV_TV.md` on `tv`.
- Releases: `tv-v<version>` tags, normal, not marked Latest. Mobile `v...` releases stay Latest. The TV in-app updater accepts only `tv-v` tags. First CI release: tv-v1.1.1-nuviodv.2 / 11102 (run 48167759066), armeabi-v7a, signer 1fb94424...57d571.
- Reframe task `nuviodv-tv-upstream` watches NuvioTV `main` hourly and drives each sync.

### Current authorized native-player update (2026-11-08)

The user requested updating Android mpv and consuming the result in NuvioDV.
Use the independently qualified AAR from library source
`84c7e40cb83ba66918edf4ce811b4a177b742c79`, workflow `42532012258`, SHA-256
`e8f5e4063a2db82a78c84350d8170ec7951a301488248b82b1bae9a4779bf02a`.
It advances mpv to `8bc468896ec7` and libplacebo to `9fabf6d5057c` / API 387,
retaining the existing FFmpeg/libdovi pins, RPU/P010 patches and wrapper API.

The cross-repository authoritative ledger is
`D:\Projects\mpv\DOCS\NUVIODV_WINDOWS_RUNTIME_SPEC.md`. Native qualification is
COMPLETE; this application's integration/verification stage is COMPLETE. Consume
the exact artifact, keep base version `0.6.10`, advance the fork counter to `2`
and Android code to `12259`, pass existing contracts and the required integrated
Android build, then publish and independently verify the signed normal release
at the exact completed source. Preserve all other fork features and runtime
credentials. Both automated sync and release builds must check one shared native
checksum. Device playback remains owner validation; do not claim it from a build.

Rollback restores the prior AAR from Git history (SHA-256
`b266c9f5ed940b761da572f1496fcf2152fe624cdfd42354b33ba5c9e3fc8721`) and
publishes it with a new higher version code; do not reset app data or attempt an
automatic Android version-code downgrade. No application-stage deferrals.

Verification: version/sync/RPDB contracts and authenticated release-configuration
checks pass. Gate ticket `009a8bd351384cb6917a797357760a92` acquired
`Local\Darka.AndroidGradleBuildGate` and completed the focused player engine-switch,
technical-details and settings tests plus `:androidApp:assembleFullDebug`.
Observed profile: two workers, no parallel projects, Gradle 3 GiB heap with
in-process Kotlin sharing it, one 512 MiB test fork, preserved required JVM flags.
No memory failure; single-use Gradle daemon exit verified. Its D: compiler scratch
was removed through the reviewed cleanup helper after lifecycle completion.

The built APK has package `com.darkaxt.nuviodv`, label `NuvioDV`, version
`0.6.10-nuviodv.2` / `12259`. Its libmpv, JNI and FFmpeg payloads match the qualified
AAR byte-for-byte. Its stripped C++ runtime retains the AAR's build ID
`ba615e4ff75bc2d8ba1eee93f983e02bc427c433`.

Final delivery is COMPLETE: run `42535938912` published normal, non-draft release
[`v0.6.10-nuviodv.2`](https://github.com/Darkaxt/NuvioMobileDV/releases/tag/v0.6.10-nuviodv.2)
from exact source `82c8dada01798eabf6111a9f473e794cc3ee0163`.
Independently retrieved APK SHA-256
`3daaf2c07f29eb7e6e0c535a7b2625f9083707a81592f19c2447a48209362e29`
matches public release metadata. Package/version/code/label and ARM64-only code
pass actual APK inspection. Signature Scheme v2 verifies with the existing
certificate SHA-256 `1FB94424753A90F993C678B6FA4322579253BB303F22C335DB395A9E2557D571`.
All ten qualified AAR native libraries, including its C++ runtime, match the
published APK byte-for-byte. Its updater references `Darkaxt/NuvioMobileDV`.
Generated Supabase/Trakt/SIMKL/MDBList configuration checks passed in the signed
release workflow. No blocker or tracked deferral remains for this native update.
No device playback claim is made.

- M1: A GitHub Actions workflow must check `NuvioMedia/NuvioMobile` branch `cmp-rewrite` daily.
- M2: When no upstream commit is missing from `Darkaxt/NuvioMobileDV:cmp-rewrite`, the workflow must not create a commit, push, or release.
- M3: When upstream commits are missing, merge their history into the fork without discarding NuvioDV changes. The workflow may automatically preserve the fork's `iosApp/Configuration/Version.xcconfig` during a conflict limited to that file; any other merge conflict must fail closed for manual repair.
- M4: Each synchronized release must retain the exact current upstream semantic version as its base and advance the Android version code. If upstream remains on the same version, increment only the `-nuviodv.#` fork counter; if upstream advances its version, adopt it and reset the fork counter to `1`; fail closed if upstream appears older than the fork base.
- M5: Before pushing, verify the NuvioDV package identity, app label, local patched libmpv dependency, authenticated-release test, and a full Android debug APK build. A failed invariant or build must prevent the push and release.
- M6: After pushing the verified sync commit, dispatch the authenticated NuvioDV release workflow with that exact commit as an explicit checkout input. Every published NuvioDV build must be a normal GitHub release; branch-ref propagation must not be allowed to publish an older commit.
- M7: A recurring Codex check must run every three days. It must inspect upstream divergence and daily-workflow/release results; if GitHub automation failed or left commits unsynchronized, it is authorized to diagnose, make the minimal fork-preserving repair, verify, commit, push, and trigger the release itself.
- M8: The three-day check must also inspect new or newly updated open upstream issues for playback problems relevant to NuvioDV, libmpv, Dolby Vision, libplacebo/pink output, hardware decoding, renderer/color-format behavior, subtitles/audio interaction, or long-playback pipeline failure.
- M9: Issue monitoring must not comment on upstream issues or automatically broaden the fork. It reports only evidence-backed candidates worth considering and stays quiet when neither maintenance nor issue triage produces an actionable change.
- M10: Public release history must contain only tags whose left-side version matches the upstream release represented by their source commit. Superseded misnumbered releases and tags must be removed after their audit metadata is recorded.
- M11: The four releases retained by the 2026-09-14 lineage repair remain valid historical releases. Later verified sync releases may extend that set; every current release must be normal and the latest release must be the newest verified NuvioDV version.
- M12: The NuvioDV in-app updater must query `Darkaxt/NuvioMobileDV` normal releases, not the upstream `NuvioMedia/NuvioMobile` feed.
- M13: Upstream synchronization must preserve the fork's `.github/workflows` tree so the default GitHub Actions token never attempts a forbidden workflow-file push; upstream application history and all non-workflow files remain mergeable.
- M14: Authenticated NuvioDV releases must include every runtime client identifier required by an integrated account provider. In particular, `MDBLIST_CLIENT_ID` must be injected into the release build and the workflow must fail closed before publication when it is absent or when generated `MdbListConfig.CLIENT_ID` is blank.
- M15: The personal mobile fork must be named `Darkaxt/NuvioMobileDV`; the local `origin`, README clone/release links, updater endpoint, updater contract, recurring maintenance automation, and final normal release must all use the renamed repository without changing the upstream remote, package identity, signing identity, patched player, or maintenance behavior.
- M16: Install the verified renamed-repository release on the user's actual phone and tablet, preserving existing NuvioDV application data when present and leaving the standard Nuvio package untouched, and repoint or create each device's ObtainX NuvioDV source entry for `Darkaxt/NuvioMobileDV`. Identify every endpoint by ADB serial and model before mutation; AYN Thor is not the phone or tablet and must not be used as a substitute.

## Acceptance criteria

- MC1: Version-advance tests prove same-base fork-counter increments, newer-upstream resets, older-upstream rejection, and a higher Android version code.
- MC2: The daily workflow parses, has write permissions needed for source sync and release dispatch, and contains fail-closed merge/build behavior.
- MC3: A manual workflow dispatch consumes the currently pending upstream commits, preserves fork invariants, pushes the verified merge, and dispatches a successful authenticated normal release.
- MC4: A three-day Codex heartbeat is active with the authorized remediation and playback-issue scope.
- MC5: Repository changes and maintenance evidence are committed and pushed to `cmp-rewrite`.
- MC6: Release-policy tests reject prerelease inputs/flags and prove the daily sync dispatches the normal release workflow.
- MC7: A fresh GitHub API audit proves every retained release is normal and the latest endpoint resolves to the newest verified NuvioDV release.
- MC8: A regression contract fails against the upstream updater owner and passes only when the in-app release feed owner is `Darkaxt`.
- MC9: A regression contract proves upstream workflow-file changes are restored to the pre-merge fork tree before commit/push, while a real pending-upstream sync reaches zero commits behind and publishes the exact verified normal release.
- MC10: Release-configuration tests reject a missing MDBList client identifier, preserve a supplied identifier in `local.properties`, and the release workflow verifies that generated `MdbListConfig.CLIENT_ID` is non-empty before publishing.
- MC11: GitHub reports the public fork as `Darkaxt/NuvioMobileDV`; the local `origin` and current routing references resolve to that repository, the old URL redirects, the updater contract passes, and a higher-version normal release from the renamed repository is independently verified.
- MC12: ADB reports the intended phone and tablet by explicit serial/model, each has the exact public APK installed at version code `12248`, each retains pre-existing NuvioDV data when present without modifying standard Nuvio, and each ObtainX entry resolves the new repository's normal release feed rather than the old repository name.

## Stage and reconciliation ledger

| Stage | Status | Requirements | Verification |
| --- | --- | --- | --- |
| Daily verified upstream sync and release | COMPLETE | M1-M6 | Runs 34665705660 and 34666617695 consumed the initial pending commits; source-SHA input fixes branch-ref propagation race; run 34667333366 verified the unchanged-upstream no-op path; version contract corrected in `61e4eb15`; on 2026-09-13 run 34723027169 failed closed on four overlapping player-settings files plus the expected version conflict, after which merge `b62001d` retained both upstream settings and NuvioDV playback details and release run 34723777285 published verified prerelease `v0.4.18-nuviodv.1`; on 2026-09-14 sync run 34786755533 consumed seven upstream commits without conflicts and release run 34787071223 published verified prerelease `v0.4.19-nuviodv.1` from exact source `4ea1125` |
| Three-day Codex maintenance and issue triage | COMPLETE | M7-M9 | Active heartbeat `maintain-nuviodv-upstream-fork` runs every three days with authorized remediation, quiet no-change behavior, and issue-delta triage; baseline reviewed all 343 open issues and records #1730 as high relevance while #1675/#1723 remain low confidence |
| Public release-lineage repair | COMPLETE | M6, M10-M11 | Commit `3f063f84` removed the prerelease input/flag paths and made normal releases the enforced workflow contract; invalid historical releases/tags were deleted after audit, and subsequent releases through `v0.4.23-nuviodv.1` are normal and preserve upstream-aligned left-side versions |
| Fork updater and workflow-permission repair | COMPLETE | M12-M13 | Commit `79a4adf1` points the regression contract and updater at the fork and preserves the fork workflow tree; upstream refactored the updater during the pending batch, so merge `79a32bc0` retained that refactor while routing `AppUpdaterRepository` to `Darkaxt/NuvioMobile`; local full-debug build passed, release run 35336010585 published the exact normal release, and no-update sync run 35336838855 passed |
| MDBList release credential repair | COMPLETE | M14 | Root cause confirmed against public 0.6.2 APKs: upstream embeds a non-empty MDBList client ID while NuvioDV `0.6.2-nuviodv.1` embeds an empty value. Configuration and workflow regression contracts pass; GitHub secret `NUVIODV_MDBLIST_CLIENT_ID` is installed; focused Gradle generation under gate ticket `ea1a025caff840f296125a187bf06751` produced a non-empty `MdbListConfig.CLIENT_ID` with the required 3 GB/two-worker profile and verified daemon exit. Release run `39348011632` failed closed because the negative test inherited the job-level MDBList secret; commit `94ea9777` isolated that test with `env -u`, and run `39348153891` then published normal release `v0.6.2-nuviodv.2` from exact source `94ea977705107ec93ad6b04e072ac2fb23748c5c`. The independently downloaded ARM64 APK has SHA-256 `990A41B23D392BF2E77597B98A036D78BEA9F974E4B25C57557B81E72290947D`, package `com.darkaxt.nuviodv`, version code `12244`, version name `0.6.2-nuviodv.2`, the expected signer, ARM64-only patched libmpv with libdovi symbols, and exactly one 40-character opaque identifier shared with upstream but absent from the broken prior NuvioDV APK. |
| 2026-10-21 upstream 0.6.3 sync and release | COMPLETE | M1-M6, M13-M14 | Upstream advanced by 35 commits. Scheduled run `39576735468` failed closed on `values-vi/strings.xml` plus the expected version conflict. The Vietnamese upstream resource contains every fork key, so merge `b83cff1e` resolves the conflict to the complete upstream translation and advances the fork to `0.6.3-nuviodv.1` / `12245`. Fork contracts pass, the integrated full-debug APK has the correct NuvioDV package/version/label and patched ARM64 libmpv, and focused player-detail/badge tests pass. Gradle gate tickets `25c30c04f05241378e2c9d509a8f3171` and `d338fbeff2224df89c4990fb5b0554cb` both acquired `Local\\Darka.AndroidGradleBuildGate`, enforced two workers/no parallelism/3 GB Gradle and Kotlin heaps, reported no memory failure, and verified daemon exit. Release run `39620264955` published normal release `v0.6.3-nuviodv.1` from exact source `b83cff1efa8f0c1b1f0b0c7b47c33203db8eb513`. The independently downloaded ARM64 APK has SHA-256 `F74C9D8669EC2EB3353B3EF790753006558CF1BD32AEF77B30022474AD4786BB`, package `com.darkaxt.nuviodv`, version code `12245`, version name `0.6.3-nuviodv.1`, the expected signer, ARM64-only patched libmpv with libdovi symbols, and exactly one 40-character opaque identifier shared with upstream but absent from the broken `0.6.2-nuviodv.1` APK. |
| 2026-10-24 upstream 0.6.4 sync, triage, and release | COMPLETE | M1-M9, M13-M14 | Upstream advanced by 59 commits after automated release `v0.6.3-nuviodv.2`. Scheduled run `40079921639` failed closed on the Vietnamese resources, `PlayerControls.kt`, `PlayerTimeline.kt`, and the expected version conflict. Root-cause comparison shows upstream removed the source/provider timeline row and migrated both sliders to explicit `SliderState`, while NuvioDV independently added the optional stream-derived technical-details row across the same player signatures. Merge `ded4f9ab592d37f2f95933b57171204ca45fdec6` includes exact upstream `c114d6fb`, retains both behaviors, preserves the fork workflow tree and patched libmpv hash, and advances to `0.6.4-nuviodv.1` / `12247`. Fork contracts, focused player/libass verification, and the full debug APK pass; Gradle gate tickets `7855720ed7e942e29ec320dc0f9f9c2f` and `3e7d1a4226f04f51858fe75aad3c4f66` acquired `Local\\Darka.AndroidGradleBuildGate`, enforced two workers/no parallelism/3 GB Gradle and Kotlin heaps, reported no memory failure, and verified daemon exit. The debug APK has the expected package/version/label and one ARM64 libmpv with libdovi symbols. Issue-delta review found no new direct DV, pink/purple, libplacebo, or long-playback failure evidence; issue `#2358` is a low-confidence device-decoder request without logs, and updated `#2242` adds only OS-overlay context. A malformed manual source input made release run `40104507243` fail closed at checkout without creating an asset or tag; corrected run `40104576998` published normal release `v0.6.4-nuviodv.1` from the exact merge source. The independently downloaded public APK has SHA-256 `9278BC8721AFF697B938AF5583725519228987CD5D6C8E540C67859E2040524A`, package `com.darkaxt.nuviodv`, version code `12247`, version name `0.6.4-nuviodv.1`, label `NuvioDV`, the expected signer and v2 signature, ARM64-only patched libmpv with libdovi symbols, and exactly one current opaque credential identifier shared with the last verified good NuvioDV APK but absent from the broken `0.6.2-nuviodv.1` APK. |
| Rename fork to NuvioMobileDV and replacement delivery | COMPLETE | M2, M4-M6, M12-M16 | Repository rename, current routes, maintenance automation, version advance, gated local build, exact-source normal release, independent public APK verification, and both device halves of MC12 are satisfied. Samsung phone `RFCY80551LT` / `SM-F966B` has the exact public APK at `0.6.4-nuviodv.2` / version code `12248`; this was a first NuvioDV install, so no NuvioDV data existed to migrate, while `com.nuvio.app` remained installed and untouched. ObtainX `2.21.0` cold-started, consumed the new `com.darkaxt.nuviodv` record, refreshed it from `Darkaxt/NuvioMobileDV`, and resolved the live GitHub API asset. Samsung tablet `R52W60CFTRL` / `SM-X910` upgraded from `0.6.2-nuviodv.2` / `12244` to the same exact public release while retaining `firstInstallTime=2026-09-12 04:22:48` and `dataDir=/data/user/0/com.darkaxt.nuviodv`. Its ObtainX `2.9.9` record changed from `Darkaxt/NuvioMobile` to `Darkaxt/NuvioMobileDV`, now carries installed/latest versions `0.6.4-nuviodv.2` / `v0.6.4-nuviodv.2` and the canonical nested live asset URL, and cold-started without fatal or JSON parse failures. NuvioDV cold-started without fatal failures on both endpoints. AYN Thor was never modified. |
| 2026-10-27 upstream 0.6.5 sync, triage, and release | COMPLETE | M1-M9, M13-M14 | Scheduled run `40484021975` failed closed because upstream's complete Vietnamese localization changed line endings and added four keys, creating a non-version conflict alongside the expected version conflict. Merge `c4e2a6388850263ce925b8d0a1f07cf702623450` resolves the localization to upstream's strict superset, contains exact upstream `61658f366f985fc7758f0942a14c1754c69aca68`, preserves the fork workflow tree and patched libmpv SHA-256 `B266C9F5ED940B761DA572F1496FCF2152FE624CDFD42354B33BA5C9E3FC8721`, and advances to `0.6.5-nuviodv.1` / `12250`. Fork contracts and the authenticated-release configuration test pass. The affected ratings test passes after replacing its one-second placeholder fixture with a realistic duration; a separate upstream Android download lifecycle test fails on the Windows Robolectric filesystem because `android.util.AtomicFile.finishWrite` leaves the committed payload in `.json.new` while the stale base remains. Required full-debug build gate ticket `289ed9896d1c41d1ab13d5a85508619c` acquired `Local\\Darka.AndroidGradleBuildGate`, enforced two workers/no parallelism/3 GB Gradle and Kotlin heaps, reported no memory failure, verified daemon exit, and produced the correct NuvioDV package/version/label with one ARM64 libmpv. Issue-delta review found no new DV, pink/purple, libplacebo, or long-playback evidence; new `#2395` identifies audio-focus loss as a concrete both-engine pause trigger during calls, while `#2391` reports repeatable rewind on buffer underrun without logs or an engine-specific trace. Neither is implemented automatically. Release run `40528738977` published normal release `v0.6.5-nuviodv.1` from the exact merge source, and no-update sync run `40531081815` completed successfully without another commit or release. The independently downloaded public APK has SHA-256 `779E800C36B5D0A9738C445F1A5802FA0C84D1501B9D1B9E6BD459752ED238FD`, package `com.darkaxt.nuviodv`, version code `12250`, version name `0.6.5-nuviodv.1`, label `NuvioDV`, the expected signer and v2 signature, and exactly one ARM64 libmpv exporting `dovi_parse_rpu` and `dovi_parse_rpu_bin_file`. |
| 2026-10-30 upstream sync, triage, and release | COMPLETE | M1-M9, M13-M14 | Scheduled runs `40861454985` and `41044166931` failed closed on five non-version conflicts after upstream advanced by 64 commits. Merge `fcc83a418f9998d86737a4451a2640de4e979a58` contains exact upstream `10feb659ae3368008a584316bd5e1d2665e3aa6c`, retains upstream's split playback-settings navigation and ratings fixture while preserving the NuvioDV playback-details toggle and RPDB service page, preserves the fork workflow tree and patched libmpv SHA-256 `B266C9F5ED940B761DA572F1496FCF2152FE624CDFD42354B33BA5C9E3FC8721`, and advances to `0.6.5-nuviodv.3` / `12252`. Fork contracts and the focused ratings, settings-navigation, playback-engine, track-preference, and playback-details tests pass. Required full-debug build gate ticket `a3e4457e55d847cbbc38608f00e59d21` acquired `Local\\Darka.AndroidGradleBuildGate`, used two workers, no parallel projects, 3 GB Gradle and Kotlin heaps, and one test fork, reported no memory failure, verified daemon exit, and produced the correct NuvioDV package/version/label with one ARM64 libmpv. Release run `41076862677` published normal release `v0.6.5-nuviodv.3` from the exact merge source, and no-update sync run `41078651659` confirmed that the fork already contains upstream `10feb659ae3368008a584316bd5e1d2665e3aa6c` without another commit or release. The independently downloaded public APK has SHA-256 `A4451315F2F018747BD56FADA449E1ED48353FBEE747953E3CF7930AEC81AFEB`, package `com.darkaxt.nuviodv`, version code `12252`, version name `0.6.5-nuviodv.3`, label `NuvioDV`, the expected signer and v2 signature, and exactly one ARM64 libmpv exporting `dovi_parse_rpu` and `dovi_parse_rpu_bin_file`. Issue-delta review found new high-confidence issue `#2444`: libmpv playback on Android 16 accumulates about 32,470 `anon_inode:sync_file` descriptors before SIGABRT/MediaCodec failure and can block the main thread in `libmpv.so` during `surfaceDestroyed`, matching the long-playback descriptor-exhaustion class represented by baseline `#1730`; no issue-driven change was implemented automatically. Issue `#2391` gained a second-device confirmation but still lacks logs or an engine-specific trace. Blockers and tracked deferrals: none. |
| 2026-11-02 upstream sync, triage, and release | COMPLETE | M1-M9, M13-M14 | Upstream advanced by 63 commits to `46febb568348aa5e135bff0d4d5c914933aff5a0`; scheduled runs `41192757715`, `41301430966`, and `41445770814` failed closed on the Vietnamese resource plus the expected version conflict. Merge `c866c2d895d732f8908fcc611def5ca7defb8187` resolves Vietnamese to upstream's strict superset, contains that exact upstream commit, preserves the fork workflow tree and patched libmpv SHA-256 `B266C9F5ED940B761DA572F1496FCF2152FE624CDFD42354B33BA5C9E3FC8721`, and advances to `0.6.6-nuviodv.1` / `12253`. Verification exposed and repaired two deterministic player defects: post-/mid-credits scenes were incorrectly emitted as skip targets while long feature credits were rejected, and Android subtitle-font metadata rewrites used a rename operation that cannot replace an existing file on Windows; chapter/skip and subtitle-import/appearance tests then passed. Required full-debug build gate ticket `bf38226646b5455aaeba9f64164dae75` acquired `Local\\Darka.AndroidGradleBuildGate`, enforced two workers, no parallel projects, 3 GB Gradle and Kotlin heaps, and one test fork, reported no memory failure, verified daemon exit, and produced the correct package/version/label with one ARM64 libmpv exporting both required libdovi symbols. Release run `41542847542` published normal release `v0.6.6-nuviodv.1` from the exact merge source; the independently downloaded APK has SHA-256 `AB3F5563525147CC0EB4445F6F47BE4B685C3505BFE370F1A5EC319CE0C93C79`, the expected package/version/code/label and signer, a valid v2 signature, and the expected patched ARM64 libmpv. No-update sync run `41543842696` then confirmed the fork already contains upstream `46febb568348aa5e135bff0d4d5c914933aff5a0`. Issue `#2391` gained actionable evidence that enabling ExoPlayer Native Memory makes buffer underruns crash during auto-failover with `ForegroundServiceDidNotStartInTimeException`; this implicates ExoPlayer recovery/service lifecycle rather than a direct DV/libmpv rendering defect, so no issue-driven change was made automatically. Blockers and tracked deferrals: none. |
| Final reconciliation | COMPLETE | M1-M16 | MC1-MC12 remain satisfied; the fork contains upstream `46febb568348aa5e135bff0d4d5c914933aff5a0`, preserves the NuvioDV identity, patched player and workflows, and latest normal release `v0.6.6-nuviodv.1` plus its independently inspected public APK match exact release source `c866c2d895d732f8908fcc611def5ca7defb8187`. All 47 retained releases are normal, the latest-release endpoint resolves to `v0.6.6-nuviodv.1`, follow-up sync run `41543842696` is a verified no-op, and blockers and tracked deferrals equal zero. |

Stage-closure refactoring assessment: no material design debt was introduced; the upstream merge preserves the existing fork boundaries and established release workflow without adding fork-only architecture.

Blockers: none.

Tracked deferrals: none.
