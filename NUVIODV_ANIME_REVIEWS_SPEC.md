# Reviews for anime

The requirements are common to all apps and stand in `docs/ANIME_REVIEWS_SPEC.md` of Darkaxt/NuvioDesktopDV (R1 to R9; the
translation, R10, is Desktop's only). This file has what the phone and tablet app adds. Status lives in the issues.

## Which anime a title is

- The AniList and MyAnimeList numbers come from the public list of Fribb/anime-lists (`anime-list-mini.json`). No lookup
  service is asked.
- The app keeps a short copy with a checksum, one for all profiles: in `noBackupFilesDir/anime-list`, so it is in no backup,
  and it stays when an account signs out, as it is public.
- After 7 days the list is asked for again in the background, and sent only if it changed. The old copy is used until then.
- A failed, short or damaged download never replaces a copy. After a failure an hour passes before the next attempt; Retry
  asks at once when there is no copy.
- One download at a time. It goes on when the page is left.
- A title with its own AniList or MyAnimeList number does not wait for the list.

## Titles of a media server

- The id of such a title only opens it on its server. It is never read as a number and never sent to a review service.
- Its real numbers come from the server's answer (`MetaDetails.externalIds`). One of AniList, MyAnimeList, Kitsu, IMDb or TMDB
  is enough, for the reviews and for Trakt's comments.
- Order: the number in the title's own id, then AniList, MyAnimeList, Kitsu, IMDb, TMDB. Numbers below 1 or above
  2,147,483,647 are none.
- A title for which the server knows only a Trakt number gets no Trakt comments. Servers that give it also give IMDb or TMDB.
- When the server's answer brings other numbers than the kept page had, the reviews start again.

## Shared code

`features/comments` and `features/details/DetailCommentsState.kt` are the same files as on Desktop. The phone's own parts are
`AnimeListPlatform.android.kt`, `AnimeListDownload.kt` and the start in `MainActivity`.
