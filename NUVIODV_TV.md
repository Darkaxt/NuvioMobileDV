# NuvioDV TV ARMv7

This TV branch is based on official NuvioTV stable 1.1.1, commit
4cb3e3492a1e17a911702e74926bedecd593edea. It preserves the Leanback/D-pad
interface, current Nuvio account backend and profile collection source contracts.

The package is `com.darkaxt.nuviodv.tv`, distinct from both stock Nuvio and
the mobile fork. The initial supported ABI is `armeabi-v7a`; this does not
change the mobile release's ARM64 contract. Native MPV is built by the existing
Darkaxt/mpv-android-libdovi producer with its pinned DV/libplacebo patches,
qualified ELF32 ARM payload, complete dependencies and libdovi exports.
The obsolete, unmapped `libmpv-android` gitlink is removed; native input is the
qualified AAR and manifest, so Git submodule inventory/checkout cleanup stays valid.
The player uses gpu-next, retaining the TV player's hardware decode preferences.

TV releases use `tv-v<version>` tags and `NuvioDV-TV-<version>-armeabi-v7a.apk`
assets in the existing repository. They are normal published releases with
`make_latest=false`, keeping mobile latest intact. The TV updater inventories
releases, accepts only TV tags and compatible TV assets, and never selects the
repository's mobile latest endpoint. Fork revision suffixes are stable revisions.

Release signing and authenticated runtime properties reuse the existing fork's
dedicated secret configuration; do not use upstream's development signing key.
The TV workflow additionally requires `NUVIODV_TMDB_API_KEY` for native TMDB
collections. It overrides any stale bundled property and is checked in the actual
generated release configuration without logging its value.
No secret values belong in source, build logs or release evidence.
The minified published TV build removes Android Log calls because upstream account
diagnostics interpolate login codes/nonces. APK verification rejects the known
credential-bearing diagnostic markers if they remain in the delivered DEX.

Migration: keep stock Nuvio installed and its private data untouched until the
new app is linked through the normal account/device flow and cloud profiles,
collections and addon configuration are verified. Shell/nonroot access cannot
copy another nondebuggable app's private data. Retaining stock app data supplies
the recovery path; uninstalling or clearing it is not part of migration.

Required delivery checks: native provenance/hash and real ELF ABI/dependencies,
APK package/version/signer, Leanback launch, ARMv7 cold-start, profile/configuration
continuity, D-pad navigation, artwork without VPN, and real player decoding/rendering.

Metadata lookups publish a lazy shared producer atomically before execution and
retire only that producer on completion. Fast failures cannot strand completed
requests or remove a newer lookup, so focus retries remain usable after transport
failures. Deterministic lifecycle and real repository/focus tests cover this path.

Personal Trakt sources use the website/mobile `traktSourceType` and `calendarDays`
fields without inventing a list ID. Recommendations and watchlists support movie
and show media; Up Next uses aired next episodes; Recently Aired/unwatched uses
account progress and the last 31 calendar days; calendar uses the configured 1-7
days. Hidden/dropped shows are excluded. Public-list behavior stays compatible.
Import, persistence, native configuration-server export and source keys preserve
all seven personalized entries. Their public-list editor is not offered for
non-list account sources. Existing addon sources and artwork references are kept.

## Maintenance (from 2026-12-08)

Claude maintains this fork alongside the mobile and desktop forks. Branch `tv` in
Darkaxt/NuvioMobileDV is the maintained line (it starts at the earlier
`nuviodv-tv-armv7-20261128` work branch, which is kept unchanged as history).
Upstream is NuvioMedia/NuvioTV `main` (stable releases); `dev` betas are not
merged. A Reframe watch on `main` drives each sync: make a minimal fork-preserving
merge, bump `versionName` to `<upstream version>-nuviodv.<n>` and `versionCode`,
with the bump as the last application commit, then dispatch "Build authenticated
NuvioDV TV release" on `tv` with `publish=true`. The workflow derives the version
from `app/build.gradle.kts`, verifies the APK, and publishes a normal (non-draft,
non-prerelease) `tv-v<version>` release with `make_latest=false`; it refuses an
existing tag, so every release needs a new bump.
