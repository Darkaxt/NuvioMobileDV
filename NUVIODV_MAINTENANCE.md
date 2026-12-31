# Maintaining NuvioDV for phones and tablets

How to test, release and merge upstream in this fork, and the traps found so far. Status and open work are in the issues. What each release contained is in `NUVIODV_UPSTREAM_MAINTENANCE_SPEC.md` and `NUVIODV_UPSTREAM_MAINTENANCE_HISTORY.md`. The TV app is a separate code base on the `tv` branch (`NUVIODV_TV.md` there). Desktop has its own guide in Darkaxt/NuvioDesktopDV.

## Test

- `gh workflow run nuviodv-android-tests.yml -R Darkaxt/NuvioMobileDV --ref <branch>` (optional `-f tests='<filter>'`). It runs `:composeApp:testAndroidHostTest -Pnuvio.android.distribution=full` on GitHub, because the module does not compile within the local 3 GB build limit. The release workflow runs the same suite before it publishes. Without the property the `androidFullHostTest` sources, for the variant that ships, do not run. Expect 0 failed and 0 skipped.
- Contracts: `python -m unittest discover -s .github/scripts -p "test_*.py"`.
- A host test has no Android resources. A failure text built with `getString` in a background job shows up as `UncaughtExceptionsBeforeTest` in the next test class; make the text replaceable, as in `TraktLibraryRepository.loadFailedMessage`.
- An expected failure inside `async` cancels `runBlocking`: wrap it in `runCatching` inside the `async`.
- #32 is a flaky test in the release workflow. If only that one fails, run `gh run rerun <id>`.

## Release

1. The daily workflow "Sync NuvioDV with upstream" may already have merged and bumped the version. Fetch origin first and fast-forward. Never force-push.
2. Get the audit's AUTHORIZE for the commit.
3. Raise version and code in `iosApp/Configuration/Version.xcconfig`, commit and push. The version is `<upstream version>.<n>`, like `1.1.0.54`; `<n>` restarts at 1 with every new upstream version and has no upper limit, the code never restarts. Up to `1.1.0-nuviodv.53` the form was `<upstream version>-nuviodv.<n>`; the app reads both as the same version. The release workflow refuses the old form. Before each commit, check that the staged diff adds no key.
4. `gh workflow run nuviodv-android-release.yml -R Darkaxt/NuvioMobileDV --ref cmp-rewrite -f source_sha=<sha>` (15 to 25 minutes). It runs the full test suite too.
5. Verify: the release is normal and Latest and targets the bump commit; both APKs (arm64-v8a and armeabi-v7a) match their digests; the log's "V2 Signer: certificate SHA-256" is `1fb94424753a90f993c678b6fa4322579253bb303f22c335db395a9e2557d571`.
   The tag (`v1.1.0.54`) and the file names carry the new number, the title the old form (`1.1.0-nuviodv.54`, nothing around it), because installed apps up to `1.1.0-nuviodv.53` cannot read the new tag. The title keeps the old form until the owner's Desktop, phone and tablet run a four-number version; then remove it: set `OLD_FORM_TITLE = False` in `.github/scripts/nuviodv_release_title.py`, here and in Darkaxt/NuvioDesktopDV, and delete `ReleasedUpdater.kt` with the tests that use it. Never give a TV release a bare version as its title: the Beta channel here would offer it.
6. Record it below "## Requirements" in the maintenance spec and move the entry before it to the history file.

## Where our code goes

Files that upstream also edits stay as close to upstream's text as possible: every line of ours in them costs a merge conflict sooner or later, and makes a large file larger. New work goes into our own files, and upstream's file gets only the call. Don't split or reorder upstream's own code: it would conflict with almost every merge.

- Texts: `values/strings_nuviodv.xml` (new keys only; changing an upstream text stays in `strings.xml`).
- Main screen: `MainAppNuvioDv.kt`, called from `MainAppContent.kt`.
- libmpv: `LibmpvAddonSubtitles`, `LibmpvAnime4k` and `VideoFormatDetails.android.kt`, called from `PlayerEngine.android.kt`.
- Keep upstream's line endings (LF) in upstream's files. `git diff --numstat upstream HEAD -- <file>` showing the whole file means they were changed.

## Merging upstream

**Theirs wherever it is as good.** When an update touches a file we changed, compare both versions of our change first. Where upstream now solves the same problem at least as well, take theirs and drop our version, with its extra tests and files. Keep ours only where the user would lose something: a fixed fault comes back, or a feature or choice goes. Name in the merge commit what was dropped, and close or correct its documentation. This lowers the maintenance; it is not a reason to give up our improvements (owner, 31 December 2026).

Keep these:

- The `com.darkaxt.nuviodv` identity and the updater pointing at this repository.
- Both patched libmpv AARs. A libmpv update must rebuild arm64 and armv7. The armv7 one must never be named `lib-*.aar`, or the wrapper classes are packaged twice.
- The switch from ExoPlayer to libmpv when a video track is unsupported (`UnsupportedVideoTrack.kt`). Dolby Vision profile 5 is a black picture on ExoPlayer without it.
- The per-title Animation toggle and Anime4K S/M. The shaders must sample `MAIN_raw`: under gpu-next on Adreno, `MAIN_texOff` passes fail to compile while the status still says Active. A vo_gpu harness does not show this; check in the app.
- A LEANBACK_LAUNCHER entry for every launcher alias, in `androidApp/src/full/AndroidManifest.xml`. A contract test checks it.
- RPDB lookups by IMDb number first (`features/rpdb/RpdbImdbIds.kt`), `features/trakt/TraktLibraryLedger.kt` and the catalog filter files. They are the same in the desktop app; change them together.
- Trailers always play a source with sound: the adaptive pair, then progressive, then the HLS master.

## On a device

- Never put the debug APK on a device that has the released app.
- `screencap` leaves out the video surface; use `screenrecord`.
- Looping a Dolby Vision clip with ffmpeg needs `-strict unofficial` to keep dvcC.

## The released app on an emulator

- Image `system-images;android-30;google_apis;x86_64` with the armeabi-v7a APK and host graphics works. The arm64 APK crashes the emulator itself on the x86_64 images of Android 14 and 15, which cannot install the armeabi-v7a one.
- "Continue Without Account" shows no profile at first: Manage Profiles, Add Profile. Add Cinemeta (`https://v3-cinemeta.strem.io/manifest.json`) for titles.
- For the reviews look at two anime, not only one: a fault of a number source can leave a single title right.
