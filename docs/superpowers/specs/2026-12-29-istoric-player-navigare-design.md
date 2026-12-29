# Istoric în player, reluare seriale și navigare rapidă — design

Data: 2026-12-29
Cerere utilizator:
- La închiderea playerului să pot alege din istoric direct din dialogul de închidere.
- Serialele să reia ultimul sezon/episod vizionat și poziția salvată, fără să mă mai trimită la S1E1 și fără confirmare.
- Din player să pot sări ușor în Live / Filme / Seriale fără să ies complet din aplicație.

## 1. Dialogul de închidere a playerului

Când validarea la ieșire este `CONFIRM`, dialogul existent („Rămâi / Ieși") devine o grilă de 6 acțiuni (3 rânduri × 2 coloane):

| Rând | Coloana 1 | Coloana 2 |
|------|-----------|-----------|
| 0 | Rămâi | Istoric |
| 1 | Live | Filme |
| 2 | Seriale | Ieși |

- Navigare D-pad: sus/jos schimbă rândul, stânga/dreapta schimbă coloana; OK activează; Back = Rămâi.
- Focus inițial pe „Rămâi".
- **Istoric**: închide dialogul și deschide panoul de istoric din player (toate tipurile: live, filme, seriale).
- **Live / Filme / Seriale**: închide dialogul și playerul și navighează direct la secțiunea aleasă (`ImRoute.LIVE/MOVIES/SERIES`), curățând ecranele de detaliu suprapuse.
- **Ieși**: comportamentul actual (`onBack()`), întoarce la ecranul de dedesubt.
- Butonul de istoric din bara de controale a playerului devine disponibil pentru toate tipurile de conținut (nu doar live), controlat în continuare de setarea `osdShowRecent`.

## 2. Istoric în player (toate tipurile)

Model nou în `ui/player/PlayerHistory.kt`:

```kotlin
data class PlayerHistoryItem(
    val entry: WatchHistoryEntry,
    val channel: Channel?,
    val positionMs: Long,
    val durationMs: Long,
)
```

Reguli `PlayerHistory.build(history, channels, positions, hidden, limit)`:
- include live, VOD și seriale; elimină intrările ascunse (`ChannelVisibility.filterHistory`);
- ordonează descrescător după `watchedAt`;
- live/VOD: păstrează doar intrările al căror canal există în lista curentă vizibilă;
- seriale: grupează după seria părinte (`SeriesResume.seriesKeyOf(entry)` sau `seriesId`/`channelId`) și păstrează doar **cea mai recentă** intrare (ultimul episod vizionat); intrarea rămâne selectabilă și dacă episodul nu e în lista de canale, fiind rezolvată la cerere prin `resolveHistoryEpisode(entry)`;
- atașează poziția și durata din `PlaybackPositions` după `channelId`;
- limitează la `recentChannelsLimit`.

`HistoryPanel` afișează pentru fiecare intrare:
- logo, nume, etichetă tip (LIVE / FILM / SERIAL) + grup;
- progres vizibil: bară proporțională `positionMs / durationMs` când durata > 0, plus timpul format `mm:ss` (și `mm:ss / hh:mm:ss` când există durata);
- stare „Se încarcă episodul..." pentru intrarea de serial în curs de rezolvare.

Selectarea:
- live/VOD cu canal disponibil: `selectTarget(PlaybackTarget(entry.listId ?: activeProviderListId, channel))`;
- serial: `viewModel.resolveHistoryEpisode(entry)` pe corutină, apoi `selectTarget(...)`; dacă rezolvarea eșuează se afișează mesajul `player_history_unavailable`;
- acțiunile „Șterge" / „Golește tot" rămân funcționale.

Persistarea duratei:
- `PlaybackPositionEntry` primește `durationMs: Long = 0L` (compatibil înapoi cu JSON existent);
- `PlaybackPositions.record(..., durationMs: Long = 0L)` păstrează durata anterioară dacă noua valoare e 0;
- `SourceRepository.recordPlaybackPosition(channelId, positionMs, durationMs = 0L)` și `JarvisViewModel.savePlaybackPosition(channelId, positionMs, durationMs = 0L)`;
- `PlayerScreen.saveCurrentPosition` trimite durata curentă.

## 3. Reluare seriale de la ultimul episod

`SeriesResume` în `data/model/SeriesResume.kt`:

```kotlin
data class SeriesResumeTarget(val seasonNumber: Int, val episodeNumber: Int)
data class SeriesSelection(val seasonIndex: Int, val episodeIndex: Int)

object SeriesResume {
    fun seriesKey(series: Channel): String?
    fun seriesKeyOf(entry: WatchHistoryEntry): String?
    fun lastWatched(history: List<WatchHistoryEntry>, series: Channel): SeriesResumeTarget?
    fun selection(seasons: List<SeasonEpisodes>, target: SeriesResumeTarget?): SeriesSelection
}
```

- `seriesKey` derivă din `series.seriesId` sau din prefixele de id (`series-<id>`, `stalker-series-<id>`).
- `seriesKeyOf(entry)` folosește `entry.seriesId` sau extrage id-ul din `channelId` (`...-s<season>-e<episode>`).
- `lastWatched` alege intrarea `kind == SERIES` cu cel mai mare `watchedAt` pentru seria dată.
- `selection` întoarce indexul sezonului/episodului în lista încărcată, sau 0/0 dacă nu există potrivire.

Aplicare:
- `ImSeriesDetailScreen` primește `resumeTarget: SeriesResumeTarget?`. Când episoadele se încarcă prima dată și există target, selectează sezonul și episodul vizionat, intră direct în zona episoadelor și derulează la episod. Butonul „Urmărește Sxx Exx" și acțiunea OK din bara de acțiuni redau episodul selectat (ultimul vizionat), nu primul episod. Schimbarea manuală a sezonului resetează episodul la 0, cu excepția sezonului cu reluare, unde sare la episodul reluat.
- `ImSeriesSeasonsPanel` primește `resumeTarget`; după încărcarea episoadelor selectează sezonul/episodul reluat și deschide zona episoadelor pe el (dacă există target).
- `ImBrowseScreen` (panoul TV de seriale) calculează target-ul pentru seria focalizată din `ui.source.history` și inițializează `paneSeasonIndex`/`paneEpisodeIndex` pe episodul reluat; trecerea în panou cu D-pad păstrează episodul reluat pentru sezonul potrivit.
- `ImApp` pasează `resumeTarget` calculat cu `SeriesResume.lastWatched(ui.source.history, series)` către ecranele de seriale.

Player:
- Pentru `ChannelKind.SERIES` (episoade), poziția salvată se aplică automat la `STATE_READY` (seek + mesaj `player_resumed_from`), fără dialogul „Continuă / De la început".
- Pentru VOD (filme) rămâne promptul existent.
- Se adaugă `PlayerResume.mode(kind)` în `ui/player/PlayerResume.kt` pentru decizia testabilă: `NONE` (live), `AUTO` (serial), `PROMPT` (VOD).

## 4. Navigare din player către secțiuni

- `PlayerScreen` primește `onExitToRoute: (ImRoute) -> Unit = { onBack() }`.
- `ImApp` implementează `exitPlayerTo(target)`: oprește multi-screen, închide playerul, curăță `detailChannel`, `seriesDetail`, `quickSeries`, `selectedCategoryId` și setează `routeName = target.name`.
- Callback-urile „Live", „Filme", „Seriale" din dialog apelează `onExitToRoute(...)`.

## 5. Strings EN/RO

Se adaugă perechi în `values/strings_player.xml` și `values-ro/strings_player.xml`:
- `player_exit_history` = HISTORY / ISTORIC
- `player_history_title` = HISTORY / ISTORIC
- `player_history_hint` = `%1$d recent items · ...` / `%1$d intrări recente · ...`
- `player_history_empty_hint`, `player_history_empty` adaptate pentru toate tipurile
- `player_history_remove` = Remove from history / Șterge din istoric
- `player_history_kind_live` = LIVE / LIVE
- `player_history_kind_movie` = MOVIE / FILM
- `player_history_kind_series` = SERIES / SERIAL
- `player_history_resolving` = Loading episode... / Se încarcă episodul...
- `player_history_unavailable` = This entry can no longer be played. / Această intrare nu mai poate fi redată.
- `player_history_position` = `%1$s` (sau formatul `%1$s / %2$s`)

## 6. Teste

- `PlaybackPositionsTest`: păstrarea duratei, fallback la durata anterioară când durata nouă e 0, compatibilitate cu apeluri fără durată.
- `SeriesResumeTest`: potrivire după `seriesId` și prin prefix id, alegerea celei mai recente intrări, ignorarea altor seriale, selecția sezon/episod și fallback.
- `PlayerHistoryTest`: toate tipurile, grupare seriale pe ultimul episod, ascundere, sortare, limită, progres/poziție atașată, păstrarea serialelor fără canal încărcat.
- `PlayerResumeTest`: modul de reluare pe tipuri.
- `PlayerExitModelTest` (dacă se extrage modelul de acțiuni al dialogului): ordinea celor 6 acțiuni și maparea index → acțiune.

## 7. Restricții

- Fără dependențe Gradle noi.
- Backward-compatible cu JSON-ul existent (`durationMs` are default 0).
- Strings în perechi EN/RO.
- Build/test doar prin GitHub CI.
