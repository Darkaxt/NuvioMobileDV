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

**Theirs wherever it is as good.** When an update touches a file we changed, compare both versions of our change first.
Where upstream now solves the same problem at least as well, take theirs and drop our version, with its extra tests and
files. Keep ours only where the user would lose something: a fixed fault comes back, or a feature or choice goes. Name
in the merge commit what was dropped, and close or correct its documentation. This lowers the maintenance; it is not a
reason to give up our improvements (owner, 31 December 2026).

Claude maintains this fork alongside the mobile and desktop forks. Branch `tv` in
Darkaxt/NuvioMobileDV is the maintained line (it starts at the earlier
`nuviodv-tv-armv7-20261128` work branch, which is kept unchanged as history).
Upstream is NuvioMedia/NuvioTV `main` (stable releases); `dev` betas are not
merged. A Reframe watch on `main` drives each sync: make a minimal fork-preserving
merge, bump `versionName` to `<upstream version>.<n>` (like `1.1.1.4`; `<n>` restarts at 1 with every new upstream version) and `versionCode`,
with the bump as the last application commit, then dispatch "Build authenticated
NuvioDV TV release" on `tv` with `publish=true`. The workflow derives the version
from `app/build.gradle.kts`, verifies the APK, and publishes a normal (non-draft,
non-prerelease) `tv-v<version>` release with `make_latest=false`; it refuses an
existing tag, so every release needs a new bump.

Up to 1.1.1-nuviodv.3 the version was `<upstream version>-nuviodv.<n>`. Boxes with those builds
compare the tag and cannot read `tv-v1.1.1.4`. The workflow therefore publishes the first release
with four numbers twice: also as the bridge `tv-v1.1.1-nuviodv.4`, with the same files
(`.github/scripts/publish-nuviodv-tv-bridge.sh`). After that release, check that both exist, that
neither is Latest (that is the phone app's), and that their files have the same digest. The app reads both tags as one
version. Do not delete the bridge before the owner's box runs a four-number version; then delete
the bridge release, the script, its test, its workflow step and `ReleasedUpdater.kt` with its test.
Boxes up to .3 read only the newest 100 releases of the repository, so update the box before the phone app
has published that many more. A TV title is never a bare version: the phone app's Beta channel would offer it.

### Test and release traps

- Tests: `:app:testFullDebugUnitTest`. They need `TRAKT_CLIENT_ID` and `TRAKT_CLIENT_SECRET` in the
  gitignored `local.properties` and `local.dev.properties`; any placeholder value works.
- Robolectric tests need `@ConscryptMode(ConscryptMode.Mode.OFF)` on Windows.
- Do not pass the version between jobs as a job output: GitHub drops an output that looks like a
  masked secret. The publish job reads it from `app/build.gradle.kts`.
- "Fixes #n" in a commit on `tv` does not close the issue, because `tv` is not the default branch.
  Close it by hand with the commit.
- Cloud settings and keys reach the app only on restart or when a profile is selected.

## Full list page with filters (from 1.1.1-nuviodv.3)

`ui/screens/catalog` shows one list as a grid with a filter and sort bar: genre, minimum score by
rating site, year range, age rating, watched, sort. It is stage S3 of docs/CATALOG_FILTERS_SPEC.md in
Darkaxt/NuvioDesktopDV; the rules in `domain/model/CatalogFilters.kt` are kept in step with the
desktop and mobile apps. It opens from "Open full list" in the poster menu (home rows and collection
folders, every layout) and from the See all cards on the home screen. Search results and the old
page for lists that are not loaded yet keep `CatalogSeeAllScreen`.

- `CatalogFilterLoader` pages its own copy of the list, so filtering never grows the home rows. It
  pauses after 500 titles without user action.
- Scores and age ratings come from `MdbListScoresStore`, which the posters, the hero and the title page use too: a title
  that was answered in the last day costs no request, the user's scores server is asked first, and a failure ends in Retry.
  `CatalogListScores` hands each poster the number its list was sorted or filtered with; see NUVIODV_TV_POSTER_SCORES_SPEC.md.
- Focus rules are in the KDoc of `CatalogBrowseContent` and are tested with real key presses in
  `CatalogBrowseFocusTest` (Robolectric, 960x540 dp).
- Choices are remembered per list and profile, keyed by add-on id, never by its address.

### Run record: tv-v1.1.1.6 (2026-12-31)

A repair: the MDBList API key editor shows the stored and the typed key as dots (#196). Full run 52863763340 at 66c0a87a7 passed. Audited
by Astra at 66c0a87a7: AUTHORIZE, deferred #198-#201. Not tried on an emulator or a TV. Run 52869692268 published tv-v1.1.1.6 from
733cf4be0: NuvioDV-TV-1.1.1.6-armeabi-v7a.apk (55385124 bytes, sha256
9765b92742b853d1c61cb41935128bb4befe075cf574ceb13728d10bf3ce0289, matches SHA256SUMS), 11106, signer 1fb94424...d571. Not marked Latest.

### Run record: tv-v1.1.1.5 (2026-12-31)

Our own score labels on posters and the scores server (#108), original pictures in the library, spoken text in Continue Watching. Full
run 52854249483 at 830e6c693 passed. Audited by Astra at 830e6c693: AUTHORIZE after three rounds, 13 findings fixed, deferred #174,
#183-#186, #190-#197. The built app ran twice on an Android 11 emulator (phone image, landscape, 1920x1080 at density 320, D-pad keys;
builds of 8bad0ec9b and e10f1af1c): no crash, memory as in 1.1.1.4 after the same steps. Never seen in the running app: the labels with
real scores and a successful server check (both need a key), and the library change of 830e6c693. Run 52860182026 published tv-v1.1.1.5
from 9a200b64d: NuvioDV-TV-1.1.1.5-armeabi-v7a.apk (55385076 bytes, sha256
c9aed1d04f1bd990df4232c84eb0f7bd9c799b6ce0fbbb4a5a8941f76603cb26, matches SHA256SUMS), 11105, signer 1fb94424...d571. Not marked Latest.
There is no second release for older installs any more: they go through tv-v1.1.1-nuviodv.4. Not installed on the box; the in-app updater
offers it.

### Run record: tv-v1.1.1.4 (2026-12-30)

Reviews for anime from AniList and MyAnimeList (#106), fresh rating posters (#109), larger player labels, a wider sign-out, the four-number
version (#110), the clean-up part of the phone's review repair (#163). Full run 52720172650 at 88cb663b0 passed. Audited by Astra at 88cb663b0:
AUTHORIZE after four rounds, deferred #128, #129, #149-#152, #155, #161, #162. Before the release the built app ran on an Android 11 emulator
(phone image, landscape, 1920x1080 at density 320, D-pad keys): at most 339 MB, no crash in three sessions of three anime titles. Episode
comments need a Trakt login and were not seen. Run 52731411445 published tv-v1.1.1.4 from 8bf92f043 and the same file as
tv-v1.1.1-nuviodv.4 for older installs: NuvioDV-TV-1.1.1.4-armeabi-v7a.apk (55259652 bytes, sha256
409c47826671b7a1d79ebed24b6b078f8ec690e4e083f58484cd066044f6354d, matches SHA256SUMS), 11104, signer 1fb94424...d571. Neither is marked
Latest. Not installed on the box; the in-app updater offers it.

### Run record: tv-v1.1.1-nuviodv.3 (2026-12-22)

Full list page with filters (b1210dfc1, 126bb0365), on NuvioTV stable 1.1.1 (upstream `main`
4cb3e3492, nothing new to merge). Local testFullDebugUnitTest 2585 / 0 at b1210dfc1; focus, loader and
model tests 123 / 0 at 126bb0365. Audited by fable at 126bb0365: AUTHORIZE (10 findings fixed,
#43-#47 closed). Run 51066087075 repeated the release host suite, built and published
NuvioDV-TV-1.1.1-nuviodv.3-armeabi-v7a.apk (55174724 bytes, sha256
bd144a24738584e0f2429b7524dcef1fce82c4044da4fae3a4ee3a6b40a67dcb, matches SHA256SUMS). apksigner: v2
signer 1fb94424...d571. aapt2: com.darkaxt.nuviodv.tv 11103 1.1.1-nuviodv.3, armeabi-v7a only. Not
marked Latest. No device test; the in-app updater offers it on the box.

After the release: 9e78e0c29 keeps the focused footer button on screen (audit nit B1); it needs the
next version and a follow-up audit round.

### Run record: tv-v1.1.1-nuviodv.2 (2026-12-08)

First CI-published TV release, on NuvioTV stable 1.1.1 (upstream `main` 4cb3e3492,
nothing new to merge). The version was bumped to 1.1.1-nuviodv.2 / 11102 so that the
in-app updater on boxes running the hand-installed 1.1.1-nuviodv.1 sees a newer
release.

- Run 48163678963 (c8a0b45a4): the build passed, but publish failed with "Artifact not
  found for name: NuvioDV-TV--armeabi-v7a". GitHub drops a job output whose value looks
  like a masked secret ("Skip output 'version' since it may contain secret"), so the
  publish job got an empty version. Fix (76c409e16): the publish job now reads the
  version itself from a sparse checkout of `app/build.gradle.kts`, and no longer takes
  it from the build job's output.
- Run 48167759066 (76c409e16): build and publish both passed. The release is normal
  (not a draft or prerelease) and not marked Latest; the mobile release
  v1.1.0-nuviodv.16 is still Latest. It has two assets:
  NuvioDV-TV-1.1.1-nuviodv.2-armeabi-v7a.apk (55126408 bytes, sha256 a1740b7a...c5f5,
  which matches SHA256SUMS) and SHA256SUMS. aapt2: com.darkaxt.nuviodv.tv 11102
  1.1.1-nuviodv.2, label NuvioDV, armeabi-v7a only. apksigner: v2 signer 1fb94424...d571.
- No device install was done. The Nokia 8010 box has .1, and the in-app updater offers .2.
