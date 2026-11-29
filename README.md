# NuvioDV

> [!IMPORTANT]
> This is a personal Android fork of
> [NuvioMobile](https://github.com/NuvioMedia/NuvioMobile), maintained only to
> cover player gaps that are not yet addressed upstream. It is not an official
> Nuvio build.

NuvioDV currently covers focused player and collection gaps:

- improved Dolby Vision handling through a libdovi-enabled libmpv build;
- an included libplacebo correction relevant to the late-playback pink-screen
  failure—the pink-screen issue is not being treated as a Dolby Vision issue;
  and
- an optional player metadata row sourced from the active decoder, showing
  resolution, codec, dynamic range, and frame rate; and
- first-class authenticated Trakt collection sources for recommendations,
  watchlists, Up Next, Recently Aired, and calendar rows.

The Android app uses the package ID `com.darkaxt.nuviodv`, the visible name
`NuvioDV`, and `NuvioDV-*.apk` output names, so it can be installed alongside
the standard Nuvio app. The Kotlin namespace remains unchanged intentionally.

This fork should be deprecated as soon as upstream Nuvio and its player stack
cover these gaps. A possible later expansion with mpvEx features is explicitly
outside the current scope.

## Patched player provenance

The Android build vendors `composeApp/libs/lib-mpv-android-libdovi-arm64.aar`
from [Darkaxt/mpv-android-libdovi](https://github.com/Darkaxt/mpv-android-libdovi):

- source commit: `84c7e40cb83ba66918edf4ce811b4a177b742c79`
- successful build: [GitHub Actions run 42532012258](https://github.com/Darkaxt/mpv-android-libdovi/actions/runs/42532012258)
- artifact: `mpv-android-libdovi-arm64`
- AAR SHA-256: `E8F5E4063A2DB82A78C84350D8170EC7951A301488248B82B1BAE9A4779BF02A`
- mpv core: `8bc468896ec711cc5a3ac33dae9cbc0e266bcfa4` (matching the owned Windows baseline)
- libplacebo: `9fabf6d5057c40089afb020017c6347002b07308`, API 387, retaining leak fix `c93aa134`

FFmpeg 8.1.1, libdovi 3.3.2, the MediaCodec RPU/P010 patches and the 0.1.12
wrapper API remain unchanged.

The 32-bit `armeabi-v7a` libraries come from
`composeApp/libs/jni-mpv-android-libdovi-armeabi-v7a.aar`, built from the same
native pins with only the target architecture changed:

- source commit: `1bce728a3c9d5d12543387f882c84e7386790274`
- successful build: [GitHub Actions run 46184489486](https://github.com/Darkaxt/mpv-android-libdovi/actions/runs/46184489486)
- artifact: `mpv-android-libdovi-armv7l`
- AAR SHA-256: `CE5031FC51532FF82F914BBE3CABEC812C3D31F90BF7DED9720448739DA19178`
- per-library digests: `jni-mpv-android-libdovi-armeabi-v7a.native-manifest.json`

Its wrapper classes are byte-identical to the ARM64 AAR, so it is not a Gradle
dependency: the `extract*MpvArmv7JniLibs` task verifies its SHA-256 and adds only
its `jni/armeabi-v7a/*.so` files to the full-flavor APK. Both the upstream-sync
and signed-release workflows verify both vendored AARs against their adjacent
SHA-256 files before building.

The native libmpv payload covers `arm64-v8a` and `armeabi-v7a`. This integration does not claim full
Dolby Vision Profile 7 FEL decoding. Device playback validation is intentionally
performed by the fork owner as real-world samples become available.

Public NuvioDV builds are distributed as `arm64-v8a` and `armeabi-v7a` APKs
(the latter for 32-bit devices such as Android TV boxes) on this fork's
[GitHub Releases](https://github.com/Darkaxt/NuvioMobileDV/releases) page. They
are consistently signed by the fork's dedicated release key and can be tracked
by release-monitoring clients such as Obtainium or ObtainX. Every published build
is a normal release so update clients see one monotonic release lineage.

NuvioDV versions use `<upstream version>-nuviodv.<fork build>`. The semantic
version on the left always matches the current upstream Nuvio release; only the
final NuvioDV build counter advances while that upstream version is unchanged.

Future releases are produced by the Android-only
`Publish NuvioDV Android Release` workflow. It builds, signs, verifies, and
publishes the APK without invoking the inherited iOS or store-release paths.

The `Sync NuvioDV with upstream` workflow checks the upstream `cmp-rewrite`
branch daily. When new commits exist, it merges their history, advances both
the release-visible base version and Android version code, verifies the fork's
identity and patched player in a full Android build, pushes the merge, and then
dispatches the release workflow. Unexpected merge conflicts fail closed for
manual maintenance; no commit or release is created when upstream is unchanged.

## Native Trakt collection sources

The collection editor supports both public Trakt lists and authenticated
account catalogues. Account catalogues reuse the Trakt account connected under
Nuvio settings for the active profile; they do not require an AIOMetadata addon
or a second Trakt login. Supported native rows are movie and series
recommendations, movie and series watchlists, series Up Next, series Recently
Aired, and a configurable series calendar window.

The reconciled import that migrates the seven existing AIOMetadata-backed Trakt
rows to these native sources is available locally at:

`C:\Users\darka\Documents\Projects\Stremio Add-on Tester\output\nuvio-collections-kaptain-mega-hybrid-2026-09-18-nuviodv-trakt.reconciled.json`

Connect Trakt in Nuvio settings before opening those rows. Existing imported
public-list sources remain compatible and keep their list sorting controls.
Exports include the positive list-ID compatibility sentinel required by the
deployed `nuvio.tv` validator while retaining explicit native account-source semantics.

## Upstream project

<div align="center">

  <img src="https://nuvio.tv/assets/nuvio-app-logo-wordmark.webp" alt="Nuvio" width="320" />

  <p>
    A free, open-source media app for your phone, your desktop, and the TV you already own.
    <br />
    Bring your own sources. Nuvio turns them into a library with artwork, ratings, subtitles, and your place saved on every screen.
  </p>

  [Website](https://nuvio.tv) · [GitHub releases](https://github.com/NuvioMedia/NuvioMobile/releases/latest) · [Support Nuvio](https://nuvio.tv/support)

</div>

### Get official Nuvio Mobile

- [Android on Google Play](https://play.google.com/store/apps/details?id=com.nuvio.app)
- [Android APK](https://github.com/NuvioMedia/NuvioMobile/releases/latest)
- iOS via AltStore or SideStore: add [this source URL](https://raw.githubusercontent.com/NuvioMedia/NuvioMobile/cmp-rewrite/store.json) in the app's Sources section, then install Nuvio.
- iOS beta builds: add [the beta source URL](https://raw.githubusercontent.com/NuvioMedia/NuvioMobile/cmp-rewrite/store-beta.json) instead to get pre-releases as well.

## Build from source

```bash
git clone https://github.com/Darkaxt/NuvioMobileDV.git
cd NuvioMobile
```

### Android

Android development requires Android Studio and the Android SDK.

```bash
./gradlew :androidApp:assembleFullDebug
```

### iOS

iOS development requires macOS and Xcode.

```bash
env NUVIO_IOS_DISTRIBUTION=full xcodebuild \
  -project iosApp/iosApp.xcodeproj \
  -scheme iosApp \
  -configuration Debug \
  -sdk iphonesimulator \
  -derivedDataPath build/ios-derived-full-simulator \
  CODE_SIGNING_ALLOWED=NO \
  build
```

The shared app is built with Kotlin Multiplatform and Compose Multiplatform.

## License

[GNU General Public License v3.0](./LICENSE)
