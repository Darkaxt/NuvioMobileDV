# Our own score labels on posters (Android TV)

The requirements are common to all apps and stand in `docs/POSTER_SCORES_SPEC.md` of Darkaxt/NuvioDesktopDV (L1 to L9, the scores
server and its tables). This file has what the TV app adds. Status lives in the issues.

## Where a poster is shown

| Place | Labels | Files, below `ui/` | Check |
|---|---|---|---|
| Home rows, classic; search rows; folder rows; library shelves of media servers | yes (L1) | `components/CatalogRowSection`, `ContentCard` | `PosterScoresOverlayTest` |
| Home rows, modern | yes (L1) | `screens/home/ModernHomeRows`, `ModernPosterScores` | only on a device; the same overlay as the other cards |
| Home, grid layout; "See all"; folder as a grid; saved library; Discover; people; studios and networks | yes (L1) | `components/GridContentCard` | `PosterScoresOverlayTest` |
| Full list with filters | yes, the sorted score first (L2) | `screens/catalog/CatalogBrowseScreen`, `CatalogListScores` | `PosterScoresTest`, `CatalogFilterLoaderTest` |
| Continue watching, poster style and the strip of the wide style, in all three layouts | yes, above the progress bar (L1) | `components/ContinueWatchingSection` | `PosterScoresOverlayTest` |
| Hero, title page, recommendations after playing | the scores of the same store, as numbers (L6) | `MetaPreviewEnricher`, `MetaDetailsViewModel`, `PostPlayRecommendationController` | `MdbListTitlePageScoresTest`, `MDBListRepositoryTest` |

No labels, because what is shown there is no upright poster of the title: similar titles, a film's collection and trailers (wide
pictures); rows in landscape mode; a card while it is opened to its wide picture; continue watching as cards; the picture of an
episode; tiles of folders; cards with a title logo on them; the backgrounds of the stream page, the party page, the
recommendations after playing and the idle screen, which use a poster only where there is no wide picture. A menu opened by a
long press shows no poster. Android TV's own home screen draws its cards itself: it keeps the poster address as it is set.

A poster that has scores printed on it already, from an add-on or a saved entry, gets no labels (L4).

## Remote control

- Labels take no part in focus or layout. The card scales them together with its picture, inside its rounded shape; logos are
  decoded at twice their size, so they stay sharp on the enlarged card.
- Each card follows its own title only: an answer composes the cards it concerns, not their row. Logos are decoded once for all
  cards, and the numbers of a row are read once, both off the interface thread (L7).
- The size follows the poster's width as in the other apps: the usual card (126 dp) has room for two labels.
- TV reads the title, then each site with its score (L9). Continue watching, poster and wide style: title, episode and what is left
  or next, then the scores.
- A title is saved to the library with its original picture, never the generated one of the rating service, and with none when it has
  none; a preprinted picture of an add-on is its original one. For pictures saved that way earlier, the library shows the original
  one of the add-on, or none when the add-on has none. That is looked up anew after each start and only shown: the saved title
  changes, and is synchronised, only when the user saves it again. Without an answer the old picture stays. A media server title is saved with its IMDb and TMDB numbers, which stay
  on the device.

## Settings

- "Scores and Posters" in the layout settings has the choice (L3) above the custom poster address. TV has no switch for
  RPDB: "Rating service" is an address of such a service, and the first start decides by the table (L3a) without the rows about
  RPDB. An address used only for Android TV's home screen counts as none.
- The choice is synchronised with the layout settings. A copy on the device keeps it when settings from an older app arrive.
  Only a choice someone made is synchronised; what the first start settled stays on the device.
- "Scores server" is in the MDBList settings: address and key together in one dialog, Check, and the page for the phone.
  Up and Down leave a field of the dialog with every remote, also one that does not report a D-pad.
  They are kept per profile on this device: not synchronised, in no log, and in no backup (`allowBackup` is off).
- The phone page is a plain http page of the TV in the home network, like the ones for the poster address and for add-ons, open as
  long as its QR code is shown and the settings are on the screen. It says that a key is stored, never the key, and takes only
  requests from itself.
- In the dialog and on the phone page a typed key belongs to its address: it goes when the address becomes another one, not with
  another spelling. It is masked, and key and Save wait for an address that can be used.
- A check ends when the settings are left or the pair changes, and then changes nothing. Check without a key opens the key field.
- Checking an MDBList key counts for the same daily limit as the posters, and is not done while MDBList says to stop.
- Signing out clears the scores, the daily limits, the numbers of server titles, and the server's address and key.

## Differences from the phone app

- TV shares no code with the other apps. The names of the store, its sources and the labels are the same, so that a fix can be
  carried over.
- TV titles also come with `mal` and `tvdb` numbers. The number that opens a title goes first (L4a).
- The hero and the recommendations after playing take one answer and wait at most 4.5 seconds for it; a later one shows the next
  time the title is focused. The title page follows the store.
