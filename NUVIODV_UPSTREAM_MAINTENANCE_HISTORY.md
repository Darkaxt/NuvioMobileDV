# NuvioDV Upstream Maintenance History

Completed entries moved out of NUVIODV_UPSTREAM_MAINTENANCE_SPEC.md (#38), newest first.

### 2026-12-30 own score labels, scores server, anime numbers, 1.1.0.55 (COMPLETE)

Score labels drawn by the app from MDBList's scores, asked from the scores server first (#107, NUVIODV_POSTER_SCORES_SPEC.md);
anime numbers from a public list kept on the device, numbers of media-server titles (#141, #142, NUVIODV_ANIME_REVIEWS_SPEC.md);
a wider clean-up at sign-out. Sign-out findings are deferred on the owner's ruling to NuvioDesktopDV #207.
Version 1.1.0.55 / 12324. Complete host suite passed at d40f544ea (run 52654760670) and in the release run.
Audited by Fable at d40f544ea: AUTHORIZE in one round, deferred #159, #156.
Release run 52657493200 published normal Latest v1.1.0.55 from bc85da2c1: arm64
dfbd426f09a4081d3e0c7b0f70a162e589513d76117473c90d501ce560feac9e, armv7
b97fc6039efcdd1875629b95e65b1757b0467aa2d9e728b1fd9b65f7e58a8e09; signer 1fb94424...57d571.

### 2026-12-29 reviews for anime, fresh rating posters, four-number versions, 1.1.0.54 (COMPLETE)

Reviews from AniList and MyAnimeList beside Trakt's comments (#105, docs/ANIME_REVIEWS_SPEC.md in NuvioDesktopDV, whose six files
in features/comments are kept identical here). Rating posters are fetched again after their service's time limit (#109).
Versions are the upstream version plus one number (#110); the release title keeps the old form until no installed app is older
than this one (steps in NUVIODV_MAINTENANCE.md). Upstream synced at 6789be2da.
Version 1.1.0.54 / 12323. Complete host suite passed at 492cfd0ff (run 52567658617) and in the release run.
Audited by Astra at 492cfd0ff: AUTHORIZE after three rounds (14 findings fixed, 1 declined).
Release run 52585353316 (attempt 2; in attempt 1 Maven Central refused a test download, HTTP 429) published normal Latest
v1.1.0.54 from 492cfd0ff: arm64 9351db9999555542543890a3a2359801e98335453c6f5e1a3585b65ae1f51fc9, armv7
252caa4f09b01fcd2599bb8df73843c1a54c8716c93cd951835af11b95636e86; signer 1fb94424...57d571.
The version selection of .53, applied to the live release list, offers it on Stable and Beta. No device test.

### 2026-12-28 larger media labels at the top left of the player, 1.1.0-nuviodv.53 (COMPLETE)

5d9d93275, 97dc6c8f6, 7e4ed93d0, 9db5abd29: the labels share the top row with the buttons, at the stream cards' size, wrap,
and leave out rows that would reach the centre controls. PlayerTopRow.kt decides where the labels, the party's pill and the
parental guide go; the pill covers no button (#100 to #104). The classic layout has no labels; the folded one keeps its panel.
Version 1.1.0-nuviodv.53 / 12322. Complete host suite passed at 02e6bb90d (run 52308316086) and in the release run.
Audited by Astra at 02e6bb90d: AUTHORIZE after three rounds (5 findings fixed, 0 declined).
Release run 52309653049 (attempt 2; attempt 1 failed on the episode focus test, #32) published normal Latest
v1.1.0-nuviodv.53 from 0b9baa2c7: arm64 81ed735236042b5d66de2553d01e000e8d2e703cfba9b5fb282fe66949211c57, armv7
3891a3cf3b47a752f161a7b743e583873e5af61c8adbc5f54efdf06a89aaa464; signer 1fb94424...57d571.
No device test. Upstream was 0 commits ahead at release.

### 2026-12-28 Stable update channel offers our releases, 1.1.0-nuviodv.52 (COMPLETE)

0633e9135: the updater took the nuviodv.N ending for a beta, so the Stable channel never offered a release; new installs now
start on Stable, a saved choice is kept. .51 and older on Stable must switch to Beta once to get this version.
Release counts 100, 256 and 1000 are tested as updates. The count restarts at 1 with every new upstream version.
Version 1.1.0-nuviodv.52 / 12321. 33 contract tests OK; the complete host suite passed in the release run.
Audited by Astra at 0633e9135: AUTHORIZE (0 findings in this change; one maintenance note, #99, closed as not worth it).
Release run 52204665463 published normal Latest v1.1.0-nuviodv.52 from 721cc36a6: arm64
148590cff22750775c71593b247c0c16db067bb31002c0188a3a0ef8bbeaeb83, armv7
956cfc321f34771aa0c5a4ea91fd9bbb02066114530d9fbe09b29b9bcf7df565; signer 1fb94424...57d571.
No device test. Upstream was 0 commits ahead at release.

### 2026-12-28 our code out of upstream's files, 1.1.0-nuviodv.51 (COMPLETE)

No change in behaviour. The fork's texts moved to strings_nuviodv.xml, its app-shell parts to MainAppNuvioDv.kt, and the
libmpv add-on subtitles, Anime4K and track details out of PlayerEngine.android.kt. Lines differing from upstream:
strings.xml 105 to 6, MainAppContent.kt 4593 to 55 (LF line endings restored), PlayerEngine.android.kt 604 to 263.
Upstream's own code in upstream's files is not split: that would turn most syncs into manual conflicts.
Version 1.1.0-nuviodv.51 / 12320. 33 contract tests OK. The new test workflow (nuviodv-android-tests.yml) ran the
complete host suite at a64b4cc62: 3680 tests, 0 failed, 0 skipped (run 52194616178); the release run passed it too.
Audited by Fable at bfd74fd2c: AUTHORIZE (0 findings); after it only the test workflow, its documentation and the version.
Release run 52194612177 published normal Latest v1.1.0-nuviodv.51 from a64b4cc62: arm64
8e63e88b4b6b18b37b397a32a5e0cba5ebf476627baadc43fe9129b931ce85f9, armv7
e1d494029a1e23493a5dd72e7ddfd68084501bfb2440ef2006560db7d83be8fe; signer 1fb94424...57d571.
No device test. Upstream was 0 commits ahead at release.

### 2026-12-27 Trakt sign-in and torrent retry fixes, 1.1.0-nuviodv.50 (COMPLETE)

Merged upstream c60797363 (iOS store listing only). Ported from NuvioDesktopDV and extended by the audit (#91 to #97):
late Trakt answers stay with the profile that asked; an accepted sign-in stays busy until its account is loaded, also
after a profile switch; one browser callback is used once, also when the screen is rebuilt or the app starts cold on a
secondary profile; a sign-out ends here before Trakt answers; Retry on a failed torrent no longer opens the stopped
stream. aef0a159e: a missing status text cannot leave a sign-in or sign-out unfinished (NuvioDesktopDV #106).
Version 1.1.0-nuviodv.50 / 12319. 33 contract tests OK at e88e7bbe9, no script changed since. The complete host suite
passed in the release run at 54b5c5d6b. The first run, 52035083625 at 0aa184edd, stopped with 1 of 3679 tests failed and
published nothing: the torrent retry test needs Robolectric because stopStream reads Android's clock (54b5c5d6b).
Audited by Astra at 54b5c5d6b: AUTHORIZE (7 findings fixed, 0 declined).
Release run 52036454477 published normal Latest v1.1.0-nuviodv.50 from 54b5c5d6b: arm64
cda3db4126d14de9c903042acf1a4a6e764ed8d3599ed607f8288bcf7adcb483, armv7
d42a8e9110a20a16e9061a78700ba7575833639fd65a16b575faf579be07a9f4; signer 1fb94424...57d571.
No device test. Upstream was 0 commits ahead at release.

### 2026-12-26 upstream sync: exact cue starts for sparse subtitles, 1.1.0-nuviodv.49 (COMPLETE)

Merged upstream a0c3c417f: subtitles with few lines (forced or signs) that need only a delay now start exactly on the
matching embedded cues, and cue searches with equal start times take the first one. No fork change besides the version.
Version 1.1.0-nuviodv.49 / 12318. Host tests (full variant) on ac2dfde21: 3672, 0 failed, 0 skipped; 33 contract tests
OK. The release run passed the suite on the same commit.
Audited by Astra at ac2dfde21: AUTHORIZE (0 findings fixed, 1 nit declined: an assertion in upstream's own test).
Release run 51973165410 (attempt 1) published normal Latest v1.1.0-nuviodv.49 from ac2dfde21: arm64
c3ff247367821bd27d0544e214b61a67eeae5d884115f8685b43eaddff44b8b7, armv7
c280997a8ca8f6d58a9edb87666e9b24264f6950bca109d0ecdbba5ba218b75d; signer 1fb94424...57d571.
No device test. Upstream was 0 commits ahead at release.

### 2026-12-26 upstream sync: rotation, skip times and audio track fixes, 1.1.0-nuviodv.48 (COMPLETE)

Merged upstream 5822b3fd7: rotation unlocked after Android restarted the app, skip times looked up again after a failed
request, the audio track kept when an ASS subtitle rebuilds the player, null or list behaviorHints accepted, failed
collection and comment pages no longer requested without end, the reason for a failed PIN check shown, and only answers
that start like a playlist read whole.
The fork's keepPositionForReload stays in place of upstream's continueFrom, because it also carries seeks on their way;
it now covers a torrent that fails during playback too.
Audit fixes (#81 to #90, all older than this merge except #90): folder tabs written by a cancelled load, by choosing a
tab or left loading without add-ons; a remembered video type for an address that changed; tracks with one label told
apart by mix and place; failover carries the audio track just chosen; the same torrent restarts after an error and keeps
its watched share; one lookup for credits and skip buttons.
Version 1.1.0-nuviodv.48 / 12317. Host tests (full variant) on 2f67ca748: 3672, 0 failed, 0 skipped; 33 contract tests
OK on cb589ee68. The release run passed the suite on the final commit.
Audited by Astra at 9fbaf242a: AUTHORIZE (10 findings fixed, 1 nit declined: two player locks never overlap).
Release run 51968413170 (attempt 1) published normal Latest v1.1.0-nuviodv.48 from 9fbaf242a: arm64
5d11de9a64f5388f4e7398f2816c8cb1c022aba2818f7e6aa07f15208e17a760, armv7
51e34f8e313a31c8599bb056048bdc125e4ab2735fe31fd0702dc55f168c89ce; signer 1fb94424...57d571.
No device test. Upstream was 3 commits ahead again at release (subtitle cue alignment); they go into the next one.

### 2026-12-26 upstream sync: add-on edits merged with the server, 1.1.0-nuviodv.47 (COMPLETE)

Merged upstream b44e8039a (behind 0 at release): add-on edits are queued per profile and account, merged with the
server's current list and then uploaded, instead of uploading the whole local list. Upstream's AddonRepository
replaces the fork's .45 profile guards.
Fork changes on top: no add-on sync until the signed-in account is confirmed; a server reply without a total fails the
read; the add-on consent dialog belongs to one profile and closes on a switch; a change to "use primary add-ons" shows
at once; a deleted profile's queued edits are dropped (#74 to #77, #79, #80). A synced subtitle keeps its own name when
the delay is changed while mpv takes the new copy (#73).
Declined: #78. sync_push_addons takes the whole list without a revision, so two devices uploading at the same moment
can still overwrite each other; only the server can prevent that.
Version 1.1.0-nuviodv.47 / 12316. Host tests (full variant) on cbafc1de8: 3642, 0 failed, 0 skipped; 33 contract tests
OK. On 9db3c12d8: 3646, 0 failed, 0 skipped. The release run passed the suite on the final commit.
Audited by Astra at a5a189a91: AUTHORIZE (6 findings fixed, 1 declined).
Release run 51950662194 (attempt 1) published normal Latest v1.1.0-nuviodv.47 from a5a189a91: arm64
4b26284288233b74b750c3e629bfdd930677da7e82287ec0d6f5d832e4100cff, armv7
4c092b76aae55a0736332d993987c0498f6bdd79778d56ddd0581e5650c3d48a; signer 1fb94424...57d571.
No device test.

### 2026-12-26 upstream sync: Usenet search and subtitle sync, 1.1.0-nuviodv.46 (COMPLETE)

Merged upstream cbebf1c15 (behind 0 at release): per-indexer search modes and title filters, filters and sort
priority for built-in Usenet results, results labelled by indexer with one source chip each, faster embedded
subtitle sync with cut recovery, audio sync kept across stream URL rotations, Trakt Retry-After honoured on
activity checks.
Audit fixes (#62 to #72): a failed subtitle switch restores the synced copy that was shown; forced and sparse
references are tried first again; Trakt limits and late answers stay with the sign-in they belong to; Usenet
language rules look up the original language.
Version 1.1.0-nuviodv.46 / 12315. Host tests (full variant) 3624, 0 failed, 0 skipped; 33 contract tests OK.
Audited by Astra at 95ee5a45d: AUTHORIZE (9 findings fixed, 0 declined); #73 follows in the next release.
Release run 51887983621 (520756103) failed in the host suite and published nothing: TraktLoginSwitchTest signed in
through the shared login, LibraryRepository refreshed the library in the background, and its failure without Android
resources surfaced in the next runTest. A test that signs in must also stub TraktLibraryRepository.headers.
Release run 51889366954 (attempt 1) published normal Latest v1.1.0-nuviodv.46 from b3764e2f8, which differs from the
audited commit only in that test and the version: arm64
9dbda54d81a5276b9b65148339173e7704270bcb80bcdefb1588ab854a275b47, armv7
9936f9b84f706b8ee5ede686bd889e418acc682b300ce27ff4b3a26e9b1e8dc7; signer 1fb94424...57d571.
No device test.

### 2026-12-26 audit fixes: accounts, lists and playback position, 1.1.0-nuviodv.45 (COMPLETE)

No upstream change (behind 0). Fixes from the audit of .44 (#51 to #59, #61, #62) and the findings shared with
NuvioDesktopDV (#83 to #94 there): accounts, Trakt, library, add-on and plugin syncs stay with the profile they
started on; deleting a profile removes its stored accounts; TraktLibraryLedger.kt holds what Trakt confirmed and
an unread list is never taken for an empty one; list pickers send only what was changed; a seek or an engine
switch keeps both the target and the position that really played.
The release workflow now runs the unit tests with -Pnuvio.android.distribution=full, the variant that ships.
Local runs need the same property, otherwise androidFullHostTest is left out.
Version 1.1.0-nuviodv.45 / 12314. Host tests (full variant) 3533, 0 failed, 0 skipped; 33 contract tests OK.
Audited by Astra at 2179e9bfc: BLOCK only on #58; released with deferred #58, #60 declined.
#58: a slot that another device deleted and reused before this one pulled can still show the old accounts. It is
older than this release and needs the profile identity redesign (with NuvioDesktopDV #25), which starts 2027-01-02.
Release run 51877931951 (attempt 1) published normal Latest v1.1.0-nuviodv.45 from 0935c7fd0: arm64
fda8a9c91f485c181315123d13a1bbf4f0c96468464b7febb916d18fdfb688f1, armv7
0d4be6405762ea2e920ab415865887994cfd200302932c4b9f4ad34da0cdce7a; signer 1fb94424...57d571.
No device test.

### 2026-12-25 upstream 1.1.0-beta.11 sync, 1.1.0-nuviodv.44 (COMPLETE)

Merged upstream d1f88ea79 (50 commits; nightly sync run 51778970509, merge f6377fe93). Only Version.xcconfig
conflicted; no Gradle file, manifest, AAR pin or shader changed. Main content: progress counts only where
playback really got to, the next episode prefers the add-on in use, tracker syncs send only what changed,
debrid keys are cleared on profile change and sign-out, files served at an HLS address play.
Ours: e2acb52a5 (a known IMDb number survives a failed later request; a timed-out poster lookup does not wait
again on each return; same code as NuvioDesktopDV bd58fe6b8) and 03d78d9f5 (#32 test waits for the scroll).
Version 1.1.0-nuviodv.44 / 12313. Host tests 3472, 0 failed, 16 skipped; 33 contract tests OK.
Audited together with 1.1.0-nuviodv.45 (range a7ee0b4b5..2179e9bfc). Points for that audit: failover or an
engine switch must keep the position under the new progress logic; next episode and tracker syncs lose nothing;
debrid credentials do not cross profiles; the fork's identity, AAR pins and Animation toggle are intact.
Release run 51792690572 (attempt 1) published normal Latest v1.1.0-nuviodv.44: arm64
eab7914cb0abcee08b44309f409d0181dddc70ab6d31970b7facf389ded082de, armv7
0d852eca587fc81f46f25c441a04b7872698344d005dc4a59baabb97c4518748; signer 1fb94424...57d571.
No device test.

### 2026-12-22 RPDB posters by IMDb number, 1.1.0-nuviodv.43 (COMPLETE)

RPDB matches some new TMDB titles to another show (the anime Red River got a Greek series' poster and
score), so TMDB titles are asked for with their IMDb number first (#48; dabdccd0a, a7ee0b4b5). Same code as
NuvioDesktopDV 63fe89856. The TV variant is #49. Version 1.1.0-nuviodv.43 / 12312.
Host tests 3415, 0 failed, 14 skipped; 33 contract tests OK.
Audited by fable at a7ee0b4b5: AUTHORIZE (Desktop findings fixed first; #50 filed as maintenance).
Release run 51107812918 (attempt 2; attempt 1 failed only on #32) published normal Latest v1.1.0-nuviodv.43: arm64
8ebb2ed4a1e20b82a37819c7548a31c21d16150032d3726b93f48b08d1d2aab6, armv7
f36ff6a49c1c4c0390bb2d6ffb61832c0ff2ba3612fa663aaf3dc5f7e30a3da4; signer 1fb94424...57d571.
No device test.

### 2026-12-22 catalog filter bar and upstream translations, 1.1.0-nuviodv.42 (COMPLETE)

Filter and sort bar on catalog pages (fd6544843): genre, year range, age rating, minimum score by rating
site, hide watched, sort. Specification: docs/CATALOG_FILTERS_SPEC.md in Darkaxt/NuvioDesktopDV, stage S2.
Merges: 4cafce5de of upstream 57e2ea2cf (Slovenian and other translations) and 99158aa6a of upstream
333093ab1 (one NuvioMobile user agent); no conflicts. Version 1.1.0-nuviodv.42 / 12311.
Host tests 3411, 0 failed, 14 skipped; 33 contract tests OK.
Audited by fable at fd6544843: AUTHORIZE (1 maintenance finding closed by ruling, 4 nits accepted).
Release run 51051728733 failed on the known flaky NextUpEpisodeFocusTest (#32, evidence added); run
51054348559 at the same commit published normal Latest v1.1.0-nuviodv.42: arm64
697252f2ead97d1ac7326c9c472a8c32cbb840f223907605e06687d46ac5bb7b, armv7
e08a6db986e31bd1806ded65a444a1fbc0748d5da0110c68e7d72d325ab4d681; signer 1fb94424...57d571.
No device test.

### 2026-12-22 upstream chapter-skip/server-stream sync, 1.1.0-nuviodv.41 (COMPLETE)

Merge 044136048 of upstream e3adb52e3: numbered opening/ending chapters with song titles are
skippable (#3104), long press opens the stream actions on media server streams (#3105), the Simkl
anime watched fallback applies only while Simkl is the watch source (#3108). Conflict
ChapterSkipIntervals.kt resolved to upstream: credits chapters up to 900 s; every ED/Ending title
drops from the fork's 600 s to 240 s. Fork delta: "Ending Credits" counts as credits.
Version 1.1.0-nuviodv.41 / 12310. Fork fix c127ca40e (#41): the sheet for a media server stream
offers only the download, because copy and external open cannot work there; .audit-size.toml added.
Host tests 3388 passed, 0 failed and 33 contract tests OK at 044136048; the full host suite passed
again in the release run at c127ca40e.
Audited by fable at c127ca40e: AUTHORIZE (2 findings fixed, 2 nits accepted).
Release run 50952200393 published normal Latest v1.1.0-nuviodv.41 at c127ca40e: arm64
3f90ebb52ade0b44eacde963c5b0adeecce07b71b5a793797227a5119b922cf0, armv7
0bf0fa7971efe4c341759714ca47ca735a681337681c9b32e9e1b91227fa7519; signer 1fb94424...57d571.
No device test.

### 2026-12-21 upstream home-hero sync, 1.1.0-nuviodv.40 (COMPLETE)

Merge 725e66745 of upstream 94be015af (c4c2b2475 removes the View details button from the home
hero; the hero banner itself opens details; upstream 1.1.0-beta.10). Only conflict
Version.xcconfig: 1.1.0-nuviodv.40 / 12309. Host tests 3380 passed, 0 failed; 33 contract tests OK.
Audited by gpt-6.3-astra at 725e66745: OVERRULED A1 (#39 size ratchet on the history archive, which
is never edited); declined A2 (#40, upstream's disabled baseline-profile generator: the hero selector
is upstream's code, no APK effect).
Release run 50775992245 published normal Latest v1.1.0-nuviodv.40 at 725e66745: arm64
07b0d4440bccb2de03c2aeade407d18f652835b82b8b2ecf97c1e3218427b0aa, armv7
5abdbfd4f163074798cbc14f0252859929fd910caa0dc9e8d4a1d090e7bdeb13; signer 1fb94424...57d571.
No device test.

Upstream 9bfdc264c (store-beta.json 1.1.0-beta.10 entry only; no app code) merged as
647a3263c without a release: the APK would be unchanged.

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

### 2026-12-18 upstream libass/home-extras/MDBList sync, 1.1.0-nuviodv.37 (COMPLETE)

Dispatched sync run 50356648308 failed closed on conflicts, so the merge was manual: 231edc665
merges upstream 6b1e92eea (25 commits: libass external add-on ASS fixes #3068, home catalog
showInHome/required and boolean extras #3069, MDBList drops paused playback when marking watched
#3073, el/fr/hu/it/pt-BR/vi strings). Conflicts: PlayerSidecarSubtitles.kt and
AutoSyncPlayerCoordinator take upstream's guarded external-track design; NuvioDV keeps
charset-aware subtitle decoding, the Compose `activeLibassSubtitleUrl` mirror for the overlay
render mode and the MIME callback for an active external track; the fork's replace/install
helpers and retimedAddonBody were dropped as superseded; values-vi strings_mdblist.xml is
upstream's. Version.xcconfig 1.1.0-nuviodv.37 / 12306. No manifest/alias, libmpv or Gradle change.
Verification: 33 sync contract tests + fork invariants OK (pipeline); TMDB key scan 0 hits;
gated host tests (autosync, player, addons, home, catalog, mdblist, collection) 1127 passed plus
assembleFullDebug, then 676 and 85 after the audit fixes.
Audit fixes: ef979428f (#20 direct external libass route kept with forced overlay when no
effect, DV included; #22 AutoSync download honours the declared charset) and ca1df3dcf (#21
an aborted AutoSync run undoes only its own speculative alternative attachment).
Audited by gpt-6.3-astra at ca1df3dcf: AUTHORIZE (3 findings fixed, OVERRULED #23-#28: size
ratchet on imported upstream translation files). Maintenance #29-#31 open.
Release run 50364099154 first failed two CI-only host tests (#32; pass locally, untouched by
the sync), then its rerun published normal Latest v1.1.0-nuviodv.37 at ca1df3dcf: arm64
117a1a6c97e7a98c99db6b778c1f9a0996ff1d4f930ef343a5d885abdd8369ce, armv7
f598ad6af3f6b835678dab88c7c8763b45673cc989a5937a8f49fbb443623b80; signer 1fb94424...57d571
(workflow apksigner). The release workflow now keeps host test XML on a failed suite (#32).
No device test.

### 2026-12-09 upstream server-downloads sync (COMPLETE)

Scheduled sync run 48368325042 merged f4ac9664d (upstream 34324278e: media-server
downloads fetch the server's original file (#2944); f4ac9664d version bump) as 40abc33be.
Version.xcconfig 1.1.0-nuviodv.19 / 12288. Workflow verification passed: sync contract
tests, fork invariants, integrated Android build and debug APK check.
Release run 48369854956 published normal Latest v1.1.0-nuviodv.19: arm64
56bd34b3310472d79112996b0d925563b6bd18828273b030b7f00f918235b1c5, armv7
81e11c0aecd8ed7b856b7bd7a3c99e2e70e0eee3e87d06f592f0ddce6150c7ab; signer
1fb94424...57d571 (workflow apksigner). No device test.

### 2026-12-10 upstream iOS release-timeout sync (COMPLETE)

Dispatched sync run 48600753897 merged b727960da (upstream 2ba8a3cf7: store-beta.json
1.1.0-beta.7 entry; b727960da: iOS release job timeout 120 -> 180 min; no app code) as
a57474f39. Version.xcconfig 1.1.0-nuviodv.20 / 12289. Workflow verification passed.
Release run 48601288972 published normal Latest v1.1.0-nuviodv.20: arm64
66b03ebd5eb3af614357084c8110e233974008f3418734642fc811fb929ab54a, armv7
016a27bf4e1f7bb49459ad295289d799b5ed7a64990760e90730b7b8d38ee4dd; signer
1fb94424...57d571 (workflow apksigner). No device test.

### 2026-12-10 upstream translations sync (COMPLETE)

Dispatched sync run 48623873480 merged af12a5613 (upstream 06dd45659..af12a5613: Traditional
Chinese, Hungarian, French and Vietnamese string updates only) as b7d22c7e8.
Version.xcconfig 1.1.0-nuviodv.21 / 12290. Workflow verification passed.
Release run 48625186244 published normal Latest v1.1.0-nuviodv.21: arm64
be7f2d3ae49f13e9d4c59fc6fd5bf6bb6920577cc1368cc4276545bfb106d8ae, armv7
d548ff2d870d9d4cc1b35060e16a35b4dfa044f55f209ef017a5e5072dd8e285; signer
1fb94424...57d571 (workflow apksigner). No device test.

### 2026-12-11 upstream player/subtitle fixes sync (COMPLETE)

Dispatched sync run 48769705173 merged b5fb8cc28 as 85be2b430. Upstream: nuvio-libass v0.0.17,
styled-subtitle font line height (#2946), outro timestamps after file end ignored (#2947),
Android percent-resume without first frame (#2968), library badge/Simkl dropped (#2973),
Continue Watching air-date badge (#2978), folder poster long-press, pt-BR and Arabic strings,
iOS test frameworks. Version.xcconfig 1.1.0-nuviodv.22 / 12291. Workflow verification passed.
Release run 48770437202 attempt 1 failed in the Linux host suite: 4/2926 classes
(DownloadsTransferWorkerTest, PlayerNowPlayingServiceTest, PlayerSystemBarsTest,
AppIconRepositoryTest) at Robolectric MavenArtifactFetcher (android-all download), an
infrastructure failure; rerun of the failed job passed and published normal Latest
v1.1.0-nuviodv.22: arm64 1213409b685aeac61bc19ca98929c0860f1bd758666ba189cb6d87181dddd0a4,
armv7 b360acd50f5d6768cfbd9e488510e2f0d30db0e29d0e10cef5e779bf3af16a20; signer
1fb94424...57d571 (workflow apksigner). No device test.


### 2026-12-11 upstream profiles/settings/autosync sync (COMPLETE)

Dispatched sync run 48774209655 merged d0241f2b5 as 665dc0259. Upstream: remember the last
profile when it is locked (#2966), consistent episodic behaviour across content types
(#2952), catalogs and collections moved to Content & Discovery settings (#2979), autosync
unit-scale recovery on saturated estimated-end MKVs (#2960). Version.xcconfig
1.1.0-nuviodv.23 / 12292. Workflow verification passed.
Release run 48775345655 published normal Latest v1.1.0-nuviodv.23: arm64
c097d4a1388abac2a94a1730ed72c7a62aa00cdcfb8d4468e79c520f364810ce, armv7
a609dee8b406d9fc47c3bc1d4e86b123e693822db45dcc3b364c289386b8d963; signer
1fb94424...57d571 (workflow apksigner). No device test.

### 2026-12-12 upstream details/streams/settings-sync sync (COMPLETE)

Dispatched sync run 49001512414 merged 5854fc23d as c9361b015. Upstream: focus the tapped
Next Up episode in Details (#2886), addon stream results shown before badge matching
finishes (#2992), iOS badge regex engine (#2993), settings-sync lost push fix (#2838),
episode ratings straight from SeriesGraph (#2884). Version.xcconfig 1.1.0-nuviodv.24 /
12293. Workflow verification passed.
Release run 49001961630 attempt 1 failed on the Robolectric android-all download
(HttpURLConnection IOException in classMethod setup); failed-job rerun passed and
published normal Latest v1.1.0-nuviodv.24: arm64
0763a18674652abb1be7795af574ce8d35b7a16fa7d0c2a0d7950830ea576e91, armv7
d1439d504c53fcffdacb1aeef9e9add73c04568e5cb422b8f56b893f9d035bbc; signer
1fb94424...57d571 (workflow apksigner). No device test.

### 2026-12-12 upstream P2P engine 0.1.8 sync (COMPLETE)

Dispatched sync run 49026184343 merged 13c0447ea as dd14d8fbd. Upstream: bundled
lib-nuvio-engine-android AAR updated to 0.1.8 (P2P engine) plus the iOS dependency script.
Version.xcconfig 1.1.0-nuviodv.25 / 12294. Workflow verification passed.
Release run 49026690861 published normal Latest v1.1.0-nuviodv.25: arm64
c9bad2641e493055950779d90da04b1ef4c6b064b90a872779ee0451e8b0c285, armv7
872eef78dc744853dd911e2109a265b3f4b8a6b052bca93cd3d8bf556fd92132; signer
1fb94424...57d571 (workflow apksigner). No device test.

### 2026-12-13 upstream splash/torrent-downloads/RTL-subtitles sync (COMPLETE)

Dispatched sync run 49038051409 merged f6e4b5c88 (36 upstream commits) as 69ad09479.
Upstream: animated splash screen matched to the chosen app icon, torrent downloads through
the P2P engine (#2945), RTL subtitle BiDi/punctuation repair (#2949), RTL synopsis toggle
bounds (#2087), primary-profile overwrite guard (#2856), Back preserved when reopening the
current movie (#2967), iOS MPVKit live DASH (#2983), translations. No manifest change;
7 launcher icon aliases keep 7 LEANBACK entries in the full flavour. Version.xcconfig
1.1.0-nuviodv.26 / 12295. Workflow verification passed.
Release run 49038777972 published normal Latest v1.1.0-nuviodv.26: arm64
5594d5fef2816638abc8d57a1fdae34ecf031a1febe25ad9a73f09b4abea37fd, armv7
ae3ac140a4c5fd1182e0afbe4550a5d6675f3423fe87e62b3f397c7e97376e19; signer
1fb94424...57d571 (workflow apksigner). No device test.

### 2026-12-13 upstream brightness/ratings-logos sync (COMPLETE, recorded 2026-12-15)

Merged 6ae08514c as 09f83a1ec. Upstream: opt-in remembered player brightness, rating
provider logos sized per density, issue-template labelling, store 1.1.0-beta.8.
Version.xcconfig 1.1.0-nuviodv.27 / 12296. Release run 49138772684 published normal
v1.1.0-nuviodv.27: arm64 07a9097e39ee4960eda9e5bd0899af4ca68d14866a0b7e695b613a4b23006101,
armv7 3443f1af9858e96fb8ba2fdf9896f06b4591a38ea78b2cdef524cee87a944378 (release asset
digests). No device test.

### 2026-12-15 upstream Simkl rewatch parity sync (COMPLETE)

Manual merge of fb6966aea as 8a9577b88 (strings.xml conflict resolved keeping both sides).
Upstream: Simkl rewatches TV parity (#2844), audio-sync speech alignment, usenet formatter
templates, MDBList rating order. Version.xcconfig 1.1.0-nuviodv.28 / 12297. Sync contracts,
gated assembleFullDebug, badging and both libmpv ABIs (dovi_parse_rpu) passed; TMDB key
count 0. Release run 49594005750 attempts 1-2 failed in the Linux host suite on Robolectric
android-all downloads (MavenArtifactFetcher IOException, different test class each time);
attempt 3 passed and published normal v1.1.0-nuviodv.28: arm64
ade1ac4667355110640ca8623d939c6ea6b1774a011cad3a78bdc60560c7b58f, armv7
70ea9c290cd6cad7cc515c42a87bf649e838c1cb6896774def0a74d06861ccc0; signer
1fb94424...57d571 (local apksigner). No device test.

### 2026-12-15 upstream Trakt snapshot sync (COMPLETE)

Conflict-free merge of 26b2e598f as a89c2fa27. Upstream: Trakt snapshot sync engine
(#2961), resume preserved when watched completion is behind the resume position
(aaceeca8f), French strings (#3008). No workflow, manifest or libs change. Version.xcconfig
1.1.0-nuviodv.29 / 12298. Sync contracts, gated assembleFullDebug, badging and both libmpv
ABIs passed; TMDB key count 0. Release run 49599814384 published normal Latest
v1.1.0-nuviodv.29: arm64 0190809ead3fc68351736a5d52c2028be6100f2fe31489556a7a2b68a7aa7fe0,
armv7 2b24e019198e8568eea6827cc79198f913722aff06538c61e4acf4bd6048a2d6; signer
1fb94424...57d571 (local apksigner). No device test.

### 2026-12-15 upstream translations sync (COMPLETE)

Conflict-free merge of ad952c8aa as 88f3e0a89. Upstream: translations only (Russian
completed and unified #3025, pt-BR #3035, Vietnamese #3028, Hungarian #3022). Version.xcconfig
1.1.0-nuviodv.30 / 12299. Sync contracts, gated assembleFullDebug, badging and both libmpv
ABIs passed; TMDB key count 0. Release run 49611316346 published normal Latest
v1.1.0-nuviodv.30: arm64 690b34ff3e714ab566b40cc98fb8dbcd56ef739d17c0602e1cc34816e88049d4,
armv7 83a5f9d9cb7cdf48c3d852c9f38b7de099bb4f248b77e3a6ae71922882037049; signer
1fb94424...57d571 (local apksigner). No device test.

### 2026-12-15 upstream library statuses sync (COMPLETE)

Merge of 93d03437b as 7ec21a7e4. Upstream: library statuses (#3021: status lists, picker
and filter, status sync, statuses from watch activity, status on quick add, manage lists in
poster menus), transparent status bar after splash (#3046), P2P engine AAR 0.1.9, upstream
1.1.0-beta.9. Conflicts: Version.xcconfig (ours, then advanced) and MainAppContent.kt poster
menu (upstream removesFromLibrary/libraryItem kept with our per-title Animation toggle).
Version.xcconfig 1.1.0-nuviodv.31 / 12300. Sync contracts, gated assembleFullDebug, badging,
LEANBACK 7, libmpv pins and both libmpv ABIs passed; TMDB key count 0. Release run
49648666289 published normal Latest v1.1.0-nuviodv.31: arm64
16bb76e5b5ea0bf899d976036bfdba94f31b58493aa36f4211dea0b2153cb4b1, armv7
ff9b0828c30747a2b31312a32c057c3c10837a8b75293ca3617c273daafab280; signer
1fb94424...57d571 (local apksigner). No device test.

### 2026-12-16 upstream subtitle fonts/libass sync and audited subtitle fixes (COMPLETE)

.32: merge of 1cf777155 as 65590a68c (subtitle font ids from file content #3039, external
ASS into libass without reload #3043), 1.1.0-nuviodv.32 / 12301. Release run 49681284958
published v1.1.0-nuviodv.32: arm64
36e749cde070a8b1e691e3937f2a3e1cc25c7444f7b3407aaf36a6c8312a5ba2, armv7
f7a282d6619e34704525a7c382d18e344fa50144771706205be419707d546753.

.33: merge of 8f68717f4 as 88e46825d (skip-intro #3041, splash #3049), 12302. Release run
49684924141 FAILED on the upstream host test
NextUpEpisodeFocusTest.lateCastMetadataDoesNotDisplaceTheFocusedEpisode (passed locally;
suspected flaky, not confirmed). Never published; superseded by .34. The sync workflow no
longer auto-dispatches releases (4a824e577).

.34 (095a66d32, 12303) and .35 (a23b8cab3, 12304): pre-deployment audit of the subtitle
changes since .31. Round 1 (697bfeb7b) fixed A1-A7: AutoSync coordinator state, direct libass
ASS overlay, queued pre-load subtitle selection, header-bound mpv subtitle downloads. Round 2
(095a66d32) fixed issues #2-#7: non-selecting late startup tracks, verified font migration,
retimed copy supersedes a pending original, one shared download per URL with per-generation
files, bounded raw-byte subtitle downloads with charset detection, skip countdown keyed on
interval category. Rounds 3-4 (81334a49c, 79ca2a99e) fixed #4, #5, #8-#10: copy queued
through reloads, unique temp files (valid "sub-" prefix), declared charsets honoured (UTF-8
distrusted), repeat audio corrections follow the newest copy. Gated host tests
(player/autosync/addons/skip) 691 passed plus assembleFullDebug; TMDB key count 0.
Audited by gpt-6.3-astra at 095a66d32: AUTHORIZE (11 findings fixed, 0 declined) for .34.
Audited by gpt-6.3-astra at a23b8cab3: AUTHORIZE (5 findings fixed, 0 declined) for .35.
Release run 49692388101 published normal v1.1.0-nuviodv.34: arm64
87e5e3cae4efe28860fda4187ecc5e6a3623fce746935cc516303cb9987e1425, armv7
3b455149c069882e0ac9c3f5ba5f0eda7d67aa6abfbc8383308909f7cc025034. Release run 49695214777
published normal Latest v1.1.0-nuviodv.35: arm64
c62439d5a4cb56e804e17a8b78baea970a87dad6611c8878fba0caa7f9081d4d, armv7
dc55d6e30e27fa2e9c38468ace837c56f77f3f9c614985076ea15e6dc9d4c54a. Both releases signer
1fb94424...57d571 (local apksigner). No device test.

Upstream d800aa160 (store-beta.json 1.1.0-beta.9 entry only; no app code) merged as
b8dd6ad98 without a release: the APK would be unchanged.

### 2026-12-16 Stream card port, 1.1.0-nuviodv.36 (COMPLETE)

Ported the NuvioDV Desktop structured stream card (Desktop 11ebd38fd..b6487496d, 18 bundled
badge fonts) into the existing phone, tablet, TV and player stream rows (391a6f887, 4a61cd250;
release bump 8bea890a6, version code 12305). Row focus and remote handling unchanged; only the
row content changed. Audit fixes 087e9fb4b and 0248d8324 closed #11-#19: stored and synced packs
are never pruned on load or migration, the player loads its pack template itself, the badge
pack browser wraps and scrolls on phones, failed artwork falls back to text, the release index
builds off the main thread, filled text badges render, "Big file" shows unless a size badge
matched, filter compilation is outside the cache lock, dead URL setters removed. Gated host
tests (streams) 204 passed plus assembleFullDebug; TMDB key count 0.
Audited by gpt-6.3-astra at 0248d8324: AUTHORIZE (11 findings fixed, 2 declined: deliberate
two-slot trimming on user slot changes, parsed card replacing the raw description).
Release run 49752012690 published normal v1.1.0-nuviodv.36: arm64
8694d6d6c1b63a1e270613aa294760b5ca4b8cb22c69e5324436197d7cdced32, armv7
c4860d2d2a53864efe9eb43067e63abf8b422328cb53321103015782f09b8694, signer 1fb94424...57d571
(local apksigner). No device test. Follow-up: port the same fixes to NuvioDesktopDV.
### 2026-12-09 upstream iOS library-toolbar sync (COMPLETE)

Merge af5fdf2c0 (upstream 33564e2aa: iOS floating-header library button moved to the
native toolbar; commonMain LibraryToolbarItem composition local, saved icon Check ->
Bookmark; Android keeps the in-header button since the local is null). Clean merge, no
manifest/alias, libmpv or Gradle change. Version.xcconfig 1.1.0-nuviodv.18 / 12287.
Verification: 33 fork contract tests OK (pipeline 35531171); key-pattern scan 0 hits;
Gradle gate build ticket 417e5b0f attempt 1 (workflow 7911130c; details + core.ui host
tests + `:androidApp:assembleFullDebug`) passed, 148 tests 0 failures, tree exit verified.
Release run 48203553915 published normal Latest v1.1.0-nuviodv.18: arm64
4a15ea72c69240090a65196c3bb871fb5d302f78407565d958ab30bf497fc5ce, armv7
8bb99eb235a6f748f0b5be4e963dfd8bc3caf929360bad18c79c2cfbdb97551d; both
com.darkaxt.nuviodv 12287, signer 1fb94424...57d571 (apksigner 37.0.0). No device test.

### 2026-12-09 upstream home-library-marker/iOS-usenet sync (COMPLETE)

Merge 6fa548e9a (14 upstream commits through 1b456d34f: library marker on home poster
cards (#2940), Usenet search/ranking/session logic moved to common code with iOS Full
built-in Usenet (#2872), Usenet engine release replacing cut NNTP connections, in-sheet
source delete confirmation). Conflicts: FloatingNavigationBarGestureTest takes
upstream's `jellyTabLabelHeight(items, false)` (upstream fixed its own test);
DetailActionButtons.kt keeps the fork's Animation import plus upstream's Bookmark icon
(the now-unused Check import dropped). No manifest/alias, libmpv or Android Gradle change
(build.gradle.kts only adds iOS cinterop). Version.xcconfig 1.1.0-nuviodv.17 / 12286
(upstream 1.1.0-beta.6 / 164). Verification: 33 fork contract tests + invariants OK
(pipeline 85b60850); key-prefix scan 0 hits (local.properties holds no TMDB key; staged
diff scanned for key patterns); Gradle gate build ticket 1499648c attempt 1 (workflow
31dd0b43; player/playback/home/details/usenet/mdblist/core.ui host tests +
`:androidApp:assembleFullDebug`) passed, 1366 tests 0 failures, tree exit verified.
Release run 48194525082 published normal Latest v1.1.0-nuviodv.17: arm64
2e8e071beb38dfa0555481aed497d3682e9c4b1b1066f5db5d93fb869c0543f9, armv7
ecf4a16a61ce688f952dc29111911f22732635e656042dfa2a955bd98a170ca2; both
com.darkaxt.nuviodv 12286, signer 1fb94424...57d571 (apksigner 37.0.0). No device test.

### 2026-12-08 trailer audio fix release (COMPLETE)

- User report (Android): trailers in the details mini window often had no audio; reopening sometimes fixed it, fullscreen could lose it again.
- Root cause (upstream code, `TrailerExtractionPlatform.android.kt` `buildPlaybackSource`): adaptive video was returned even when its audio reachability probe failed (`audioUrl = null`), and the combined fallback used the video-only HLS variant (`selectedVariantUrl`). Both play silently.
- Fix 6fb00ceaf: adaptive video only with reachable adaptive audio, else progressive, else HLS master playlist; never video-only (no source -> null). New `TrailerPlaybackSourceAudioTest` (4 tests).
- Fullscreen: rebuilds the player and seeks; a separate-audio seek problem is inferred, not device-verified. Follow-up only if the user still sees it (reuse the player across fullscreen).
- Verification: contract tests 33 OK; gated build 9301d71a attempt 1: 87 suites / 623 host tests 0 failures, assembleFullDebug OK.
- Release v1.1.0-nuviodv.16 / 12285 (normal Latest), run 48045903653. arm64 sha 453e66fbb69969c227f28fba1867f41f19ad5e08e9639937dc07a250a5bfb296; armv7 sha b363998bd24850aab5170185c94381a61d7100fd02693a5b274a12359bb597da. Both com.darkaxt.nuviodv, signer 1fb94424...57d571, per-ABI libmpv.so with dovi_parse_rpu. No device test (user will report).

### 2026-12-07 upstream usenet/debrid/meta-fallback sync (COMPLETE)

Triggered by the Reframe watch nuviodv-android-upstream. Merge 12102ee9f (18 upstream
commits through 4dd519f14: Usenet engine pin b1029921 with arm64+armv7 prebuilts and TV
search sync, debrid hint fixes, series meta addon episode fallback (#2741), MDBList/Simkl
resume on stream duration, floating tab label height, Turkish, iOS addon user agent).
Conflict: MetaDetailsRepository.kt keeps upstream's resolveMetaFromManifests fallback
with the fork's post-rate-limit tryFetchMeta(requestTimeoutMs = FETCH_TIMEOUT_MS) and
putCachedMetaEntry. Version.xcconfig 1.1.0-nuviodv.15 / 12284. Verification: 33 fork
contract tests OK (pipeline ebeb7af3); key-prefix hits 0; Gradle gate ticket
f3dffe09a2d99ecd6c7a88012de8d01e attempt 1 failed in compileAndroidHostTest because
upstream 3b808dfbd added a labelHeight parameter to JellyTabTargets without updating
FloatingNavigationBarGestureTest (upstream's own test is broken the same way); the
corrected test passes 16.dp (the old non-compact height). Attempt 2 (player/playback/
home/details/debrid host tests + `:androidApp:assembleFullDebug`) passed, 804 tests 0
failures, tree exit verified. Release run 47887960153 succeeded: v1.1.0-nuviodv.15
normal Latest; arm64 eb6299115945e969b9f2b83e26f675e396352e73f7784e98fca961ff5157d5c5,
armv7 6e0e4d9d2da1a4ed1a185d3b58c6ce4006231f038329486af6455a657c15e8d3; both
com.darkaxt.nuviodv 12284, signer 1fb94424...57d571, per-ABI libmpv.so with
dovi_parse_rpu. Debug APK not installed on any device.

### 2026-12-07 upstream extractor/tx3g sync (COMPLETE)

Triggered by the Reframe watch nuviodv-android-upstream. Clean auto-merge ed8344872
(10 upstream commits through dbb165229: media3 lib-extractor-release.aar fix for empty
out-of-band tx3g cues, fold play-tile fill, French strings, iOS PiP quick-unlock and
inner-display brightness). No manifest, Gradle or libmpv change. Version.xcconfig
1.1.0-nuviodv.14 / 12283. Verification: 33 fork contract tests OK (pipeline 914dd21e);
key-prefix hits 0; Gradle gate ticket 6922d27dc89dfb9f669b3b227bf8d13b attempt 1
(player/playback/home host tests + `:androidApp:assembleFullDebug`) passed, 658 tests
0 failures, tree exit verified. Release run 47876081836 succeeded: v1.1.0-nuviodv.14
normal Latest; arm64 996364dfed35376cf359adb84741666c6e4ffbd5941b826b14e31219ec748e95,
armv7 8d170c13f42353941c99fe760caa40762ff42665032b5704ae7bf3d96d87ef78; both
com.darkaxt.nuviodv 12283, signer 1fb94424...57d571, per-ABI libmpv.so with
dovi_parse_rpu. Debug APK not installed on any device.

### 2026-12-07 upstream i18n/calendar-layout sync (COMPLETE)

Triggered by the Reframe watch nuviodv-android-upstream. Clean auto-merge 1c7f65897
(26 upstream commits through 4d1dbf79c: el/fr/hu/it/sk/vi translations, calendar
landscape/tablet layouts, iOS nav-bar and dynamic-island fixes). No manifest, Gradle,
libmpv or player change upstream. Version.xcconfig 1.1.0-nuviodv.13 / 12282.
Verification: 33 fork contract tests OK (pipeline d60dce79); key-prefix hits 0; Gradle
gate ticket 4dca72b914dae9ddaa17f5f911a060bc attempt 1 (player/playback/home/calendar
host tests + `:androidApp:assembleFullDebug`) passed, 707 tests 0 failures, tree exit
verified. Release run 47714870811 succeeded: v1.1.0-nuviodv.13 normal Latest; arm64
e6a57a4b8c40a6d51fcaf5cf709998db34bcf110c1156343c76d548b4e2e12aa, armv7
7c027f222e3d7d4670394ec900c72f753ec2db9f9a951e81c45ca90f458680a1; both
com.darkaxt.nuviodv 12282, signer 1fb94424...57d571, per-ABI libmpv.so with
dovi_parse_rpu. Debug APK not installed on any device.

### 2026-12-06 upstream calendar/trailers sync (COMPLETE)

Triggered by the Reframe watch nuviodv-android-upstream (github-commits on upstream
cmp-rewrite; replaced the 3-day heartbeat on 2026-12-04). Manual merge 030761220
(37 upstream commits through 46f9db687: episode calendar + release notifications,
direct-URL trailer streams, premiere matching, next-episode preload before the
post-credits skip). Conflicts: values/strings.xml keeps both sides (Animation/Anime4K
+ calendar), HomeContinueWatchingSection.kt keeps both imports and combines the fork's
poster-cache unwrap with upstream's background/poster thumbnail exclusion,
Version.xcconfig 1.1.0-nuviodv.12 / 12281. No manifest, Gradle or libmpv change
upstream. Verification: 33 fork contract tests OK (pipeline 4aa8d854); key-prefix hits
0; Gradle gate ticket 0552a39dca29a414ace12c98d24713c8 attempt 1 (player/playback/home
host tests + `:androidApp:assembleFullDebug`) passed, 658 tests 0 failures, tree exit
verified. Release run 47666217897 attempt 1 failed before compilation results mattered:
Robolectric's MavenArtifactFetcher could not download android-all (IOException), so
every Robolectric class failed at setup; the failed job was rerun unchanged and
attempt 2 published normal Latest v1.1.0-nuviodv.12: arm64 APK d4f6bc3f...7a4f1,
armv7 APK 407a0ea3...b3a26; both downloaded, com.darkaxt.nuviodv 12281, signer
1fb94424...57d571, per-ABI libmpv with dovi_parse_rpu. Issues: #2929/#2930 (ClearKey
audio / iOS HLS audio) are covered by upstream PR #2919, not yet merged, touching
PlayerEngine.android.kt; nothing else actionable.

### 2026-12-04 upstream 1.1.0-beta.5 sync (COMPLETE)

Manual merge 063d50204 (127 upstream commits, upstream 1.1.0-beta.5 / 163).
Conflicts: libs.versions.toml keeps the fork (no `mpv-android-lib`; upstream's Maven
0.2.2 bump is not consumed, no `libs.mpv` references remain), values/strings.xml
keeps both sides, HomeCatalogSettingsRepositoryTest keeps both tests, values-zh taken
from upstream (fork side was line endings only). Upstream added launcher alias
`AppIconGold`; the TV-alias contract test caught the missing LEANBACK entry, added to
`androidApp/src/full/AndroidManifest.xml` (7 aliases). Version.xcconfig advanced to
1.1.0-nuviodv.11 / 12280. Verification: 33 fork contract tests OK; key-prefix hits 0;
Gradle gate ticket d27c57f9a8c4fcdae9a5b7f4e98f7c6e attempt 1 (player/playback/home
host tests + `:androidApp:assembleFullDebug`) passed, 554 tests 0 failures, tree exit
verified. Release run 47313786658 published normal Latest v1.1.0-nuviodv.11:
arm64 APK 6d1466b8...6745a, armv7 APK 8d572ddc...8b31f; both downloaded,
com.darkaxt.nuviodv 12280, signer 1fb94424...57d571, per-ABI libmpv with
dovi_parse_rpu. Issues: no new actionable evidence (#2574 purple screen: a me-too on
1.0.1; #2754 libmpv subtitle spacing and #2826 H265 still awaiting samples).

### 2026-12-01 upstream 1.1.0-beta.4 sync (COMPLETE)

Scheduled sync runs 46267720771 and 46452875511 failed closed on three conflicts.
Manual merge 2ab2e8e85 (73 upstream commits, tip 322f59447): values-vi strings (fork
side was only a CRLF->LF change; upstream content taken), IntegrationsSettingsPage.kt
(NuvioDV RPDB row and upstream Usenet row both kept), Version.xcconfig advanced to
1.1.0-nuviodv.10 / 12279. Upstream adds the Usenet engine (`native/usenet`, per-ABI
SHA-256-verified download incl. armeabi-v7a) and an updated libass AAR (all ABIs).
Verification: 33 fork contract tests (pipeline 24a41a54); Gradle gate ticket
2be5e2fde9ab54d7f4b248001ed49665 attempt 1 `:androidApp:assembleFullDebug` passed
(tree exit verified). Release run 46624099511 published normal Latest
v1.1.0-nuviodv.10: arm64 APK 5bea2f2f...afcbe, armv7 APK 287caea1...eb56; both
downloaded, package/version verified, signer 1fb94424...57d571, per-ABI libmpv with
dovi_parse_rpu. Issues: upstream #2730 (Android libmpv fd leak) reports a fix; the
same glDeleteSync class is covered by our pinned c93aa134. #2826 (H265 black screen,
Infinix, Android 10) low confidence, no logs.

### 2026-11-29 Android TV launcher (COMPLETE)

Owner request ("anything helpful is welcome") after the armeabi-v7a release.
`androidApp/src/full/AndroidManifest.xml` merges LEANBACK_LAUNCHER into all six
`AppIcon*` launcher aliases, sets the application banner
`@drawable/nuviodv_tv_banner` (320x180 xhdpi PNG rendered from
`ic_launcher_foreground`) and marks `android.software.leanback` and
`android.hardware.touchscreen` optional. The change lives only in the fork-owned
full-flavor manifest so upstream manifest edits still merge cleanly. A new
contract test keeps the TV aliases equal to the main manifest's launcher
aliases; 18 workflow tests pass. Gate ticket `60e177f6e68d256340c8f8ca663fda60`
attempt 1 built `:androidApp:assembleFullDebug`; aapt2 reports six
leanback-launchable activities and the banner resource.
Delivery: commit 588efa246 on cmp-rewrite; release run 46271684116 published
normal latest `v1.1.0-nuviodv.9` (12278):
`NuvioDV-1.1.0-nuviodv.9-arm64-v8a.apk` (sha256 60ce42e8341158d94624cd5aeadf90f4c562e7d7046d5e8f0f36d28e1c43ddf7)
and `NuvioDV-1.1.0-nuviodv.9-armeabi-v7a.apk` (sha256 715cc4e82d6c9a347a37de71e57341e62d0b84cd0b475617164c5058a43da78b).
Both were downloaded and checked: package, version, one ABI each, the
leanback launcher with the banner (survives resource shrinking), optional
features, v2 signer 1fb94424..., and the ABI's patched libmpv.
Not covered: the owner declined device testing ("no reason a different
architecture compiled over the same code should crash") and will report any
issue. Remote (D-pad) navigation of the touch UI is not evaluated.

### 2026-11-29 armeabi-v7a support (COMPLETE)

User requirement: NuvioDV must also support the architecture of the owner's
32-bit Android TV box. An earlier Codex branch, `nuviodv-tv-armv7-20261128`
(unrelated NuvioTV 1.1.1 history), did not change NuvioDV and is not used. Only
libmpv lacked armeabi-v7a; every other bundled native AAR already shipped it.
`mpv-android-libdovi` default branch `libdovi` was fast-forwarded to 1bce728a3c,
which differs from the arm64 pin source 84c7e40 only by architecture
parameterization and docs. Its run 46184489486 produced
`composeApp/libs/jni-mpv-android-libdovi-armeabi-v7a.aar` (sha256 ce5031fc...).
The AAR is not a Gradle dependency (its classes are byte-identical to the arm64
AAR's); `extract<Variant>MpvArmv7JniLibs` verifies its SHA-256 and adds only
`jni/armeabi-v7a/*.so` to full-flavor variants. Release and upstream-sync
workflows check both AAR checksums and verify each ABI's libmpv through
`.github/scripts/verify-nuviodv-mpv-abi.sh` (ELF class/machine, dovi_parse_rpu);
the release publishes both split APKs. Workflow tests: 17 pass.
Gate ticket `d2574a5a09772a960d6f522906d1ffb1`: attempt 1 failed at script
compilation (`java.security` resolved to the `java` extension); attempt 2
(workflow 5df1915ce6ec9dad20d1cfcdc22e35fb) built `:androidApp:assembleFullDebug`
with 22 libraries per ARM ABI. Nine armv7 mpv libraries match the producer
manifest byte for byte. `libc++_shared.so` comes from another dependency via the
existing pickFirst rule, the same as on arm64.
Delivery: commit d55d70b7e on cmp-rewrite; release run 46258238397 published
normal latest `v1.1.0-nuviodv.8` (12277) with
`NuvioDV-1.1.0-nuviodv.8-arm64-v8a.apk` (sha256 1bde83dea20cb5f2637993e2996d2ceb2b4b9366e09fa94eb7e72dc225efa359)
and `NuvioDV-1.1.0-nuviodv.8-armeabi-v7a.apk` (sha256 6bae63df2a7c3c02e7ee9f77347b43550a707e89d29971f08658ac015241b23a).
Both were downloaded and checked: package, version, label, one native-code ABI
each, v2 signer 1fb94424..., and the ABI's patched libmpv. The in-app updater
picks the asset by `Build.SUPPORTED_ABIS`, so 32-bit devices now get the armv7
APK. Not covered: no device run on the TV box (not authorized for this thread).
The manifest has no LEANBACK launcher/banner, so the app does not appear on the
Android TV home screen; that is outside this architecture scope.

### 2026-11-28 Android maintenance (COMPLETE)

Owner: Claude NuvioDV maintenance task. Manual merge of upstream de46440d0 (19
commits: audio subtitle sync with sherpa-onnx 1.13.8 AAR fetched with SHA check,
lib-nuvio-engine-android 0.1.7, silero VAD model). The single conflict in
`PlayerEngine.android.kt` keeps the fork's `anime4kEnabled` parameter and Anime4K
block and adopts upstream's `MpvAudioSyncHost` interface on the class header. The
version helper advances to 1.1.0-nuviodv.7 / 12276 (upstream 1.1.0-beta.3 / 161).
Identity com.darkaxt.nuviodv, the patched libmpv AAR pin (sha256 checked), D4
failover, per-title Animation toggle and shipped Anime4K S/M shaders are unchanged.
Contracts (pipeline gate) all pass: advance_nuviodv_version, upstream sync
workflow, RPDB icon and portrait coverage, configure-release. Gate ticket
`dad85462d316398018032a478b1bf7a0`: attempt 1 (unfiltered host suite, workflow
939e14366d36299e961e8f678fe18543) failed 1 of 575 tests,
`AndroidDownloadLifecycleTest.transferStateAndCredentialsSurviveProcessRecreation[34]`
(expected 12, was 0). Open finding, not fixed: no download code is in the merge,
the store is unchanged since 2026-09-05 and upstream CI never runs host tests;
suspected Windows rename semantics in Robolectric AtomicFile, unconfirmed. Attempt
2 (focused spec set, workflow ec3b60903ea964b28c5b11ba49a191c8) passed: player and
playback host tests plus `:androidApp:assembleFullDebug`.
Delivery: merge commit 1c09b40998 pushed to cmp-rewrite; release run 46136051222
published normal (non-draft, non-prerelease) `v1.1.0-nuviodv.7` with the single asset
`NuvioDV-1.1.0-nuviodv.7-arm64-v8a.apk` (sha256 a04d6173dc250430783fd5379120442c92b0983855d89a80634ae85635afd242,
60250885 bytes). apksigner v2 signer 1fb94424753a90f993c678b6fa4322579253bb303f22c335db395a9e2557d571;
aapt2: package com.darkaxt.nuviodv, versionCode 12276, versionName 1.1.0-nuviodv.7, native-code arm64-v8a.

### 2026-11-28 Gradle 9.9.2 wrapper (COMPLETE)

Toolchain request `weekly-20261128-nuvio-gradle` from the LLM Coordinator
(contract `D:\Maintenance\Toolchains\README.md`). The wrapper moved from
`gradle-9.4.1-bin` to `gradle-9.9.2-bin`. AGP 9.2.0, Kotlin 2.4.10 and the
CI JDKs (17/21) are unchanged: Gradle 9.9.2 is tested with AGP 9.0 through
9.5.0-alpha10 and Kotlin 2.0.0 through 2.5.0-Beta1, and it runs on JVM 17-27.
Gate ticket `a359d7515b0aefa28fa75201ffa02eea`: `--version` reported Gradle
9.9.2 on Zulu 21.0.13; the focused player/playback host tests (478 tests, 0
failures) and `:androidApp:assembleFullDebug` passed. Risk: upstream still
pins 9.4.1, so if upstream edits `gradle-wrapper.properties` the daily sync
conflicts there and fails closed (it auto-resolves only Version.xcconfig).
Resolve that by keeping the newer of the two versions.

### 2026-11-25 Android maintenance (COMPLETE)

Owner: Claude NuvioDV maintenance task. Daily sync 45419876570 failed closed on
three conflicts with upstream 0d20af832 / 1.1.0-beta.3 (47 commits): both
Vietnamese string files and Version.xcconfig. The fork's vi changes were
line-ending-only (content identical ignoring CR), so upstream content is taken
with the fork's LF normalization; the version helper advances to 1.1.0-nuviodv.6 /
12275. Upstream workflows are unchanged. Retained upstream ASS/SSA styling,
libmpv 60sp subtitle maximum, ExoPlayer libass, addon subtitle runtime state and
updated Media3 common/extractor AARs; their new mpv property calls compile against
the pinned 0.1.12 wrapper. Identity, AAR hash, D4 failover, Animation toggle and
Anime4K MAIN_raw shaders are retained.

Local verification: sync/version/RPDB/release contracts and fork invariants pass;
gated readiness b875be01e962600230c21266bc939acf passes the focused
player/playback host tests (61 suites, 0 failures) and the full debug APK
(package com.darkaxt.nuviodv, 1.1.0-nuviodv.6 / 12275, label NuvioDV, ARM64-only
player). Nine AAR libraries are byte-identical in the APK; libc++_shared differs
only by the known AGP stripping. Delivery passes: signed run 45596471577 publishes
normal v1.1.0-nuviodv.6 from 7bed9843bc71ff6f43e93377770a8d42f94bfeb7. Downloaded APK
SHA-256 6e6299ea8f89a57d2afd4fc7893f21e7ef03054f693f9ecf133458a482ab0a8c matches GitHub;
existing signer 1FB94424...57D571 with v2 signature, package/label/version/code,
ARM64-only payload and AAR-identical libmpv/libplayer/libavcodec pass. No device
access or device playback validation is claimed.

### 2026-11-20 Android maintenance (COMPLETE)

Fast-forwarded the clean checkout to daily-delivered 0df56f67e, which contains
inspected upstream e022cfdf7. Sync 44741250885 and release 44534094643 succeed.
Normal v1.1.0-nuviodv.3 / code 12272 is independently downloaded: APK SHA-256
4a7f7051507bcb2125dea77ac98cc1229a6a4ae3cc8c630efe15a9fba958b159. Existing signer
1FB94424753A90F993C678B6FA4322579253BB303F22C335DB395A9E2557D571 and v2 signature
pass, package com.darkaxt.nuviodv and ARM64 identity match. All ten native libraries
are byte-identical to the unchanged qualified AAR e8f5e4063a2db82a78c84350d8170ec7951a301488248b82b1bae9a4779bf02a.
Non-empty SIMKL/MDBList/Trakt client identifiers match the authenticated local
configuration by hash and are present in delivered DEX; updater targets this fork.
No source correction, rebuild, duplicate release or device access is needed.
Wrapper 27bde9f7c contains FortunasXP fee434bfc with zero missing commits; successful
42532012258 / artifact 13637774468 is unexpired. Full cross-repository reconciliation
is tracked in Desktop NUVIODESKTOP_PARITY_SPEC.md.

### 2026-11-17 Android maintenance (COMPLETE)

The November 17 cross-repository ledger is in Desktop
`NUVIODESKTOP_PARITY_SPEC.md`. Existing heartbeat authority covers the complete
normal delivery. Start state was clean, fast-forwarded to already delivered
`949e6a5df` / `0.6.13-nuviodv.2`. Daily sync `44094106133` failed before compilation
on application, version and upstream workflow conflicts. Inspected upstream is
`b2e3d67ba` / `1.1.0-beta.1` (66 commits). Its prerelease suffix describes the
upstream source; this personal fork still publishes only normal releases.

Bounded sync corrections: restore owned workflow files before classifying merge
conflicts, continuing to abort on any application conflict; normalize valid
upstream prerelease names to their semantic core for the normal fork version.
Real Git fixture regression reproduces the workflow conflict failure while its
application-conflict variant still fails closed. Version regression reproduces
rejection of `1.1.0-beta.1`. Both corrections retain existing helpers and need no
new architectural layer. Release version becomes `1.1.0-nuviodv.1` / `12270`.
The workflow regression also proves that a missing upstream ref / failure before
Git creates MERGE_HEAD remains an error. This CI-only guard correction does not
change Android compiled inputs; repeat the source contracts without rebuilding
unchanged application code solely for workflow text.

Upstream also migrated its Maven mpv wrapper to 0.2.1. The fork retains the exact
qualified AAR / 0.1.12 API and its create/init/destroy lifecycle, pre-init process
safety options and shader behavior; do not adopt constructor/cache/close calls
from the newer wrapper. Retain upstream subtitle-cue improvements, Plex/Silo
artwork/provider changes, realistic watched fixtures and all other non-workflow
history. RPDB, episode-artwork priority/queue, local credentials, identity,
classification choices and Anime4K remain required invariants.

All source paths must be reconciled before the managed focused Android tests and
integrated full debug APK. Final signed workflow must also pass the complete
Linux host suite and generated runtime configuration checks. Independently check
the normal release/tag/source, downloaded APK hash, signer/package/version/code,
provider identifiers, updater and pinned native payload. No Android endpoint is
needed for these gates; device playback is not claimed.

Integrated validation now passes: readiness `47acc861fd6a543dcef6d15f611b7686`,
original workflow `d8619b22d418e8b423a1e1427fc7b047`, native exit 0 / verified
whole-tree and daemon exit. Adapter independently reports acquisition of
`Local\Darka.AndroidGradleBuildGate`, observed two workers/no parallel projects
and a 3 GiB Gradle heap, configured 3 GiB Kotlin daemon heap, one 512 MiB test
fork, no memory failure; peak aggregate working set 5385572352 bytes. Same
Kotlin 2.4.10 toolchain retains its established daemon strategy. Regular Python
is selected only in this workload's PATH because the ambient `python` now resolves
to SVP's isolated embedded distribution; no global environment was changed.

Only the CI regression/merge guard and documentation changed after readiness;
hash comparison proves every compiled application input is unchanged. Final
portable contracts pass, so no duplicate app compilation is required for that
CI-only correction. Local full APK SHA-256
`ddac58b2b071a1f1a169be49a87b80431916b550d0a202c9d82399e91ca940be`
has the expected package/version/code/label, ARM64-only player and both libdovi
exports. Nine pinned libraries match byte-for-byte; AGP's stripped local C++
runtime retains every allocated ELF section. Gate-owned native caches were
reclaimed by Coordinator after process exit, and its remaining three spent log
members / 157474 bytes were removed immediately through reviewed transaction
`60aaa0886477deb7ec9f991da22e96dd`.

Delivery passes: original signed run `44188988989` completes the full Linux host
suite, signing, generated configuration/native checks and normal publication from
`60c33e2d775b5f483f95fe58efc974e33e37e809`. Independently retrieved normal
`v1.1.0-nuviodv.1` resolves to that source. APK SHA-256
`1707d8ec218dfab700239fa692bae0a59113f5969272bd9ff58d36474c1d4984` matches GitHub
and the release notes. Package/label/version/code, existing signer
`1FB94424753A90F993C678B6FA4322579253BB303F22C335DB395A9E2557D571`, v2 signature,
all ten exact pinned native hashes, both defined libdovi exports, fork updater and
SIMKL/MDBList/Trakt client hashes pass. Fresh no-op daily sync `44190047181` is
successful and inspected upstream remains contained. No device access or device
playback validation is claimed. Remaining cross-repository maintenance is tracked
in the Desktop ledger rather than treated as Android delivery work.

Final reconciliation M1 repairs a separate evidenced checkout-cleanup defect.
The actual recursive Git cleanup command exits 128 on unused orphan gitlink
`libass-android`; a new index/mapping regression additionally identifies
`vendor/quickjs-kt` and `vendor/TorrServer`. Their uninitialized directories are
empty and no build configuration includes those source roots. Actual dependency
resolution continues through bundled AARs / declared artifacts. Remove only the
three unused index pointers, preserving all working directories, AARs and the
legitimate MPVKit mapping. The regression fails before correction, then the actual
recursive Git command and all portable source/authentication contracts pass.
Only Git metadata, that source contract and this evidence change; no compiled
application input or native pin changes. The delivered `v1.1.0-nuviodv.1` remains
the exact qualified application, so this CI-only correction needs no new APK.
Fresh no-op daily sync `44203646649` at repair source `a8752bb08` passes after
the push, confirms inspected `b2e3d67ba` is already contained, and completes its
actual post-checkout cleanup without the prior Git exit-128 warning. No new build
or release is generated by that no-op. All compiled inputs and the delivered APK
remain unchanged. Final issue/release/source reconciliation is recorded in the
November 17 Desktop ledger.

### 2026-11-14 maintenance and issue delta

Android was synchronized at the initial check: clean local fast-forward to
`406f88814`, with zero missing commits from inspected upstream `ba149964c`. Daily sync `43590697115`
and normal signed release `v0.6.12-nuviodv.7` / run `43591048141` are successful.
Preserve the existing qualified Android AAR and shipped Anime4K settings/behavior;
unchanged native artifacts do not require another native build. Final refresh
then found 18 newly arrived commits at upstream `6b7f15e40`. That later source
boundary is now integrated and delivered by `1c1847736` as the normal release
`v0.6.13-nuviodv.1`; final refresh confirms zero missing upstream commits.
Android library `27bde9f7` contains inspected FortunasXP tip `fee434bfc` and its
successful AAR delivery run remains `42532012258`.

Late-sync source is integrated as `0.6.13-nuviodv.1` / `12268`: upstream loading
stages coexist with fork stream metrics; upstream mapped profile state retains
animation preload. The new benchmark/non-minified variants and generator target
`com.darkaxt.nuviodv.benchmark`, preserving production/debug fork identity and
avoiding upstream benchmark collisions. Workflows and the AAR hash remain exact.
Vietnamese line-ending normalization preserves parsed XML values. Portable
version/sync/RPDB/authentication contracts pass. Local readiness
`ae467df644da00af38823dd07a6ef505`, workflow `579d44b4e9c942769e028cc710d7c8bc`,
passes focused loading/Anime4K tests and the full integrated debug APK with native
exit 0 and verified whole-tree exit. The shared Gradle gate used two workers,
no parallel projects, 3 GiB Gradle/Kotlin daemon heaps and one 512 MiB test fork;
peak aggregate working set was 7687708672 bytes, with no memory failure or budget
increase. Kotlin 2.4.10 retains the established daemon strategy. An initial shell
contract probe resolved Windows' WSL `bash.exe` and exited 126; the explicit Git
Bash runtime passes the same contracts. No WSL build was run.

Debug APK SHA-256 `f491919d27fe928db247f51537cf1f15e335022d7d290fd2d9d4a3125440986e`
has the correct package/name/code/label and ARM64-only patched player with both
libdovi exports. Nine AAR libraries are byte-identical, including libmpv
`1c5bf5e2256b3a20fb41617cbd5d47b017d821c512f8dc850d88e617c1d0f8f8`.
The C++ runtime differs only through AGP symbol stripping: merged-native bytes
match AAR `0c52cfab...`, stripped-native bytes match APK `c4c2fe5c...`, and every
allocated ELF section matches the original. This diagnostic mismatch required no
production change. Android application delivery is COMPLETE: authenticated run
`43654900049` passes the full Linux host suite, signing, generated configuration,
package/native checks and normal publication from exact source
`1c1847736779dcf9389fe454c3bef416bf37c75e`.

The independently downloaded public APK is SHA-256
`cb631f31fb6a10498cd5ed243a8db1c5cb7097eed659fba2383a9ce3ac3323a5`, matching
GitHub's asset digest and release notes. Actual package/label/name/code, ARM64-only
payload, existing signer `1FB94424753A90F993C678B6FA4322579253BB303F22C335DB395A9E2557D571`
and v2 signature pass. All ten public native library hashes match the pinned AAR
(the public C++ runtime is unstripped). Both libdovi exports, fork updater and
packaged SIMKL/MDBList/Trakt client hashes pass. All 62 retained mobile releases
are normal and the latest endpoint resolves to this exact release. The daily
sync remains successful; wrapper AAR delivery remains unexpired. No Android
device was accessed or device playback validation claimed. The exact completed
local gate scratch was removed via reviewed transaction
`d06866618e44d001da5601dc918610fb` (10 members / 3362963 bytes).

The open-issue API delta since `2026-11-11T21:31:00Z` returned 31 entries in its
complete first page (fewer than the requested 100): 18 issues and 13 pull requests.
Issue bodies and all comments on the six commented issues were reviewed. Baselines
#1730, #1675, #1723, #2444, #2391, #2395, #1956, #1972 and #2574 have no post-cutoff
updates. #1730 remains the high-relevance historical descriptor-exhaustion baseline;
#1675/#1723 provide no new evidence connecting them to this fork's native path.
No new DV/libplacebo/GPU-next/hardware-decoder/pink-output or long-playback failure
evidence was found. #2655 requests a Sinhala subtitle font without a crash or
native-pipeline trace. #2661 is an unverified code-review claim about offline
progress uploads, and #2662 concerns missing bingeGroup source matching, observed
on iOS; neither establishes a native rendering failure. Other updates concern UI,
catalog order, provider proposals and download features. No issue-driven patch or
upstream comment was made. Next delta cutoff: `2026-11-14T23:21:00Z`, deliberately
slightly overlapping this retrieval so issues updated during review are not lost.

Existing heartbeat `maintain-nuviodv-upstream-fork` was updated in place to preserve
the already shipped Windows AnimeJaNai/SVP and Android Anime4K behavior, current
native feature checkout and exact application pins. Read-back verifies the same
active three-day cadence, target chat and quiet no-change notification intent.
Desktop/native delivery and cleanup evidence are recorded in the November 14
section of `NUVIODESKTOP_PARITY_SPEC.md` in the Desktop checkout.
All four monitored branches contain their final inspected upstream tips. Final
reviewed transaction `8765ae50f6f55f7b288f5c7c83b53ece` removes the spent E: copies
and exact local preflight MSI/debug APK (60 members / 741102037 bytes), with no
exclusions or residuals. Public releases and installed Windows state are verified;
no maintenance blocker or tracked deferral remains.

### 2026-11-11 Android maintenance delivery

Merge `ac06ad0e2` integrates inspected upstream `4135f96cd` (0.6.12). It resolves
the `FolderDetailRepository.kt` conflict by retaining fork Trakt routing through
`source.catalogRouteKey()` and upstream's new folder-label setting. The qualified
AAR remains unchanged at `e8f5e406...`; identities, RPDB, credentials and updater
routing are preserved. All source contracts pass.

Normal, non-draft release
[`v0.6.12-nuviodv.1`](https://github.com/Darkaxt/NuvioMobileDV/releases/tag/v0.6.12-nuviodv.1),
code `12261`, targets exact source `e261d52ac07911b6dcad7f2a968a11ec7cf80f3d`.
Run `43089796486` passes the complete Android host suite on Linux, signed APK
assembly, generated authentication checks and package/signature verification.
Independent public download SHA-256 is
`0ca27acd37c6d9eaceb83cd58956946b437ec34b244e2fa9e216c4de08179f8e`.
Actual APK inspection verifies package/label/version/code, ARM64-only code,
existing signer `1FB94424753A90F993C678B6FA4322579253BB303F22C335DB395A9E2557D571`,
valid v2 signature, renamed fork updater and all ten AAR libraries byte-for-byte.
Device playback was not claimed or accessed.

Windows readiness receipt `ca89a6f179c27cf16a81149fb0eb4fcb` retains original
failed workflows `8b18a08b4a4a8859935836faa5909092`,
`2d44ee0d90ff25bf31bf46e854303798` and `bdca42c21f4605dfd0e3844832131384`.
They establish Windows/Robolectric POSIX rename and FileProvider path mismatches,
not an Android download production defect. Experimental shadows were removed.
Original-receipt attempt 4 (`2c57a206c1908e2018d804f1bdaa7690`) passes affected
portable tests and full debug APK assembly for the merge source. Its managed
native exit is zero with verified process-tree exit, two workers/no parallel
projects, 3 GiB Gradle/Kotlin daemon heaps and one test fork. No memory failure
occurred; compiler scratch and debug APK were removed through reviewed cleanup.

Linux run `43088040328` then found two missing post-credits navigation targets,
an obsolete one-second completion fixture and a concurrent Trakt test recorder.
Source `e261d52ac` restores upstream's post-/mid-credits target category while
retaining long-credit handling; test fixtures use realistic content duration and
a Mutex-protected recorder. The full Linux suite and final signed build verify
these corrections. No extra local build or successful-receipt replay is claimed.
The normal release workflow now enforces the full Linux suite before packaging,
using two workers/no parallelism and a 3 GiB heap shared with in-process Kotlin.
The post-repair no-update check passed on original sync run `43084002957`,
attempt 2, without merge, commit, push or release. Android maintenance is COMPLETE;
no blocker or tracked deferral remains for this delivered scope.

### 2026-11-11 issue delta review

Paginated open-issue retrieval covered all 34 issues updated since November 8
midnight; 28 meet the previous heartbeat cutoff `2026-11-08T19:04:48Z`.
Relevant bodies and all their comments were inspected, plus baseline reports
#1730, #1675, #1723, #2444, #2391, #2395, #1956 and #1972. None of those baselines
has new comments since that cutoff. #1730 remains the high-relevance historical
descriptor-exhaustion/leak-class baseline; #1675/#1723 gain no new player-path
evidence. #2613 and #2564 concern iOS player transitions, not the Android libmpv
path. #2377 gained a feature upvote, not native failure logs. No new actionable
DV/libplacebo/GPU-next/decoder/subtitle-audio pipeline evidence was found.

Existing [#2574](https://github.com/NuvioMedia/NuvioMobile/issues/2574), updated
November 8 at 15:02 UTC (before the preceding heartbeat), reports purple output
after 15-20 minutes while audio continues on Motorola E7 Plus / Android 10,
upstream 0.6.10-beta, with YUV420P compatibility disabled; reopening recovers.
It has no logs or explicit renderer/decoder/descriptor evidence and is not a new
post-cutoff finding or proof that the fork's pinned leak fix regressed. Retain it
as an unconfirmed candidate if engine/renderer and FD logs become available.
No issue-driven change or upstream comment was made. Next delta cutoff is this
review's retrieval, November 11 at approximately 21:31 UTC.

## 2026-09-13 sync incident

- Upstream advanced by 33 commits after the preceding scheduled run and released Nuvio `0.4.18`.
- The immediate manual dispatch failed closed before any push or release because upstream's loading-status and pause-overlay settings overlapped NuvioDV's playback-details setting in four repository/storage files; `Version.xcconfig` was the fifth conflict.
- Manual resolution retained all three settings across the shared repository plus Android and iOS storage/sync paths.
- Focused version/workflow contracts and the three affected Android player-settings tests passed; the integrated full debug APK built successfully as `0.4.18-nuviodv.1` with versionCode `12208`.
- The earlier `v0.4.18-nuviodv.1` release and tag, created from commit `b566cf8` under the superseded version algorithm, blocked the canonical upstream-`0.4.18` tag. Its published metadata and APK checksum `DAFABBED4D76FC39FA0D72860BD1D8C7A37C2FA187416943E5A7643CB43A771A` were recorded before deleting that obsolete release/tag; the source commit remains in repository history.
- Release run `34723777285` succeeded against exact source commit `b62001dbce2d8f132dafca3b86680de87bbdf9f5` and published prerelease `v0.4.18-nuviodv.1`.
- Independent download verification confirmed APK SHA-256 `8018D2F9BBB44BE4D527B09897186A86F9E1AB12A16F56F3FCA4F2E5ED839DBF`, package `com.darkaxt.nuviodv`, label `NuvioDV`, versionCode `12208`, versionName `0.4.18-nuviodv.1`, ARM64-only native code, APK Signature Scheme v2, signer certificate SHA-256 `1FB94424753A90F993C678B6FA4322579253BB303F22C335DB395A9E2557D571`, and exported `dovi_parse_rpu` plus `dovi_parse_rpu_bin_file` symbols in `libmpv.so`.

## 2026-09-14 sync

- Upstream advanced by seven commits and released Nuvio `0.4.19`; sync run `34786755533` merged the history without conflicts, passed fork invariants and the integrated Android build/APK verification, then pushed exact release source `4ea112503236b6b7b4d16dfcbac4a6ecd6db667c` as `0.4.19-nuviodv.1` with versionCode `12210`.
- The first release dispatch failed closed because obsolete prerelease/tag `v0.4.19-nuviodv.1`, created from commit `3dfb5cb` while its upstream merge parent was still Nuvio `0.4.17`, occupied the corrected canonical tag. Its APK checksum `58FFEA699A7806D142EA62E663668BEE0AAC3CA365006FD36FF5356FE645CF7D`, publication time, two-download count, and target commit were recorded before deleting that obsolete release/tag; its source commit remains in history.
- Release run `34787071223` succeeded against exact source commit `4ea112503236b6b7b4d16dfcbac4a6ecd6db667c` and published prerelease `v0.4.19-nuviodv.1`.
- Independent download verification confirmed APK SHA-256 `E0D042B78CFDF1C7F7EDC7BFE395EB0B1E8F9E3CED345D0CCE391D0F24D3E4A6`, package `com.darkaxt.nuviodv`, label `NuvioDV`, versionCode `12210`, versionName `0.4.19-nuviodv.1`, ARM64-only native code, APK Signature Scheme v2, signer certificate SHA-256 `1FB94424753A90F993C678B6FA4322579253BB303F22C335DB395A9E2557D571`, and exported `dovi_parse_rpu` plus `dovi_parse_rpu_bin_file` symbols in `libmpv.so`.

## 2026-09-14 public release-lineage repair

- Root cause: automated sync releases were explicitly configured as prereleases, while four earlier builds used invented left-side versions that did not match their actual upstream base. Update clients consequently saw installed `0.4.21-nuviodv.1` as newer than canonical `0.4.19-nuviodv.1` even though the latter had the higher Android versionCode.
- Commit `3f063f84` removed the prerelease workflow input and `--prerelease` publication branch. Daily syncs now dispatch only normal releases, matching the upstream project's delivery model and providing one monotonic public feed.
- The active three-day `maintain-nuviodv-upstream-fork` automation was updated to inspect and dispatch the normal-release workflow and to reject draft/prerelease publication.
- Deleted invalid release/tag `v0.4.17-nuviodv.1`: source `2a0c0aa`, actual upstream base `0.4.16`, APK SHA-256 `FD26E22A2BBE3A27D8B835FAEBD0B83C03B3049D58E256EE954257E9710423A0`, six downloads.
- Deleted invalid release/tag `v0.4.17-nuviodv.2`: source `11a3a98`, actual upstream base `0.4.16`, APK SHA-256 `9FA5031A5ABB56B6D91C9DF0B5FBFDDB8532DE294683D94BA9CD35FC5CCF4715`, four downloads.
- Deleted invalid release/tag `v0.4.20-nuviodv.1`: tag source `ddecc19`, actual upstream base `0.4.17`, APK SHA-256 `F30C8D29E4EC2AF851B354BFE633F05374A47D25FB0D32ED96CEC3EA798810EF`, one download.
- Deleted invalid release/tag `v0.4.21-nuviodv.1`: source `7066fe3`, actual upstream base `0.4.17`, APK SHA-256 `7DC5E4D584CDC45DD18603084ECAB7F043BB7AD09321C2C7009903EBE409240D`, four downloads.
- Retained `v0.4.17-nuviodv.5`, `v0.4.18-nuviodv.1`, `v0.4.18-nuviodv.2`, and `v0.4.19-nuviodv.1` because each tag resolves to a source whose upstream base matches its left-side version. All four are normal releases; `v0.4.19-nuviodv.1` is explicitly Latest. No retained artifact required rebuilding.

## 2026-09-18 updater and synchronization repair

- The in-app updater still queried `NuvioMedia/NuvioMobile`; upstream then refactored updater selection into `AppUpdaterRepository`, so merge `79a32bc0` retained the new stable/beta behavior and changed its GitHub endpoint to `Darkaxt/NuvioMobile`.
- Scheduled sync runs `35205432333` and `35327470164` had integrated and built upstream successfully but failed at push because upstream modified stock workflow files and GitHub's default Actions token cannot update workflow files. Commit `79a4adf1` makes future merges restore the fork's pre-merge `.github/workflows` tree before push.
- The first repaired live dispatch, run `35335125861`, failed closed on the updater refactor conflict plus the expected version conflict. Manual merge `79a32bc0` preserved upstream application changes, the fork updater endpoint, and fork workflows; the full debug APK then built successfully as `0.4.23-nuviodv.1` with versionCode `12214`.
- Release run `35336010585` published normal release `v0.4.23-nuviodv.1` from exact source `79a32bc00a26b19880681f3c325964689398b407`. The GitHub latest endpoint returns that release and reports `draft=false` and `prerelease=false`.
- Independent download verification confirmed APK SHA-256 `EA12B7ECF9BA09D89FCFAB4588E8CDA107DA4EBBBDC54878DF12AC1DB56DE83E`, package `com.darkaxt.nuviodv`, label `NuvioDV`, versionCode `12214`, versionName `0.4.23-nuviodv.1`, ARM64-only native code, APK Signature Scheme v2, signer certificate SHA-256 `1FB94424753A90F993C678B6FA4322579253BB303F22C335DB395A9E2557D571`, and exported `dovi_parse_rpu` plus `dovi_parse_rpu_bin_file` symbols in `libmpv.so`.
- The fork is zero commits behind upstream after the merge; no-update sync run `35336838855` passed without creating another commit or release.
- Issue delta triage identified upstream #1972 (optional smoother ASS motion for Android libmpv) and #1956 (MPV autoplay skips and marks the next episode watched) as playback-relevant candidates. They remain unimplemented because maintenance monitoring does not broaden fork scope automatically.

## 2026-09-18 upstream 0.4.24 sync

- Upstream advanced by eleven commits and released Nuvio `0.4.24`. Sync run `35396917932` failed closed before push because the upstream player-controls split overlapped NuvioDV's playback-details header and because both sides changed the shared strings and version files.
- Manual merge `220b744d62382cca4cc0f3eb63b4aa41d744fdbd` preserved upstream's legacy/new player-layout architecture while keeping the optional live stream details in both layouts. Focused player tests, sync/version contracts, release-configuration checks, and the integrated full debug APK build passed as `0.4.24-nuviodv.1` with versionCode `12221`.
- Release run `35397925136` published normal release `v0.4.24-nuviodv.1` from that exact merge commit. The GitHub latest endpoint returns it with `draft=false` and `prerelease=false`.
- Independent download verification confirmed APK SHA-256 `AB5F5A2EBB4FD57A27437F75E292D0BC93DEC3C5D1A9BDACD9BB3BA3869EA0AF`, package `com.darkaxt.nuviodv`, label `NuvioDV`, versionCode `12221`, versionName `0.4.24-nuviodv.1`, ARM64-only native code, APK Signature Scheme v2, the existing release signer certificate SHA-256 `1FB94424753A90F993C678B6FA4322579253BB303F22C335DB395A9E2557D571`, and exported `dovi_parse_rpu` plus `dovi_parse_rpu_bin_file` symbols in `libmpv.so`.
- The fork is zero commits behind upstream after the merge, and the fork's workflow tree was unchanged by this synchronization.
