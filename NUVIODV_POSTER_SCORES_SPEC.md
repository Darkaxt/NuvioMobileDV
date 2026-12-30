# Our own score labels on posters

The requirements are common to all apps and stand in `docs/POSTER_SCORES_SPEC.md` of Darkaxt/NuvioDesktopDV (L1 to L9, the scores
server and its tables). This file has what the phone and tablet app adds. Status lives in the issues.

## Where the labels are

| Place | Labels | Files |
|---|---|---|
| Home rows, collection rows, media-server rows, search results | yes | `HomeCatalogSection`, `HomePosterCard` |
| Similar titles, a film's collection, person pages, studio pages | yes | `DetailPosterRailSection` |
| "See all" | yes, the sorted score first | `CatalogScreen`, `CatalogFilterState` |
| Collection folders | yes | `FolderDetailScreen` |
| Discover in the search, saved library as a list | yes | `PosterGrid`, `SearchDiscoverContent`, `LibrarySavedContent` |
| Library shelves | yes | `LibraryScreen` |
| Continue watching: poster cards and the poster strip of the wide cards; its menu | yes, above the progress bar; never over an episode's picture | `HomeContinueWatchingSection`, `ContinueWatchingActionSheet` |
| The poster enlarged by a long press | yes, it is the card itself | `PosterZoomActionOverlay` |
| Hero, title page | the scores of the same store, as numbers | `HomeHeroMetaRepository`, `MetaDetailsScreen` |
| Resume prompt at the start (54 dp wide), downloads (48 dp) | no room: the plain poster, a rating service's only with "Rating service" | `MainAppNuvioDv`, `DownloadArtwork` |
| Wide cards, continue watching as cards | no, as they show a title logo there | `HomePosterCard` |
| Calendar, notifications, what the system shows while playing | no: the title's own picture, never a rating service's address | `CalendarRepository`, `EpisodeReleaseNotificationsRepository` |

There is no hover preview, no widget, no row in Android's launcher and no page of recommendations after playing.

## Phone and tablet

- The size follows the poster: a grid on a phone (from 101 dp) and a usual row (126 dp) have room for two labels, a tablet's grid for three.
  Where the second one misses its place by little, both are drawn 12% smaller. The 80 to 100 dp strip of a wide continue-watching card shows one.
- The labels follow Android's text size up to one and a half times; a label that no longer fits is left out.
- TalkBack reads the title, then each site with its score, as one description.

## Settings, synchronisation and backup

- "Scores on posters" is under Integrations, "Scores server" (address, key, Save, Check) under Integrations > MDBList. The search of the
  settings finds both.
- The choice is synchronised between the phones and tablets of an account. This app also synchronises the own poster address; it
  is applied before the choice is read, so a restored rating service's address leads to "Rating service" (L3a).
- The server's address and key are kept per profile, on this device only: not in the synchronised settings or keys, and in no log.
- The app is in no Android backup (`allowBackup` is off).
- Removing the account clears the scores, the daily limits, the numbers of server titles, and the server's address and key.

## Shared code

The store, the server's client, the labels and their tests are the same files as on Desktop. The phone's own parts are
`MdbListScoresStorage.android.kt`, `MdbListServerStorage.android.kt`, the cards named above, and the start in `MainActivity`.
