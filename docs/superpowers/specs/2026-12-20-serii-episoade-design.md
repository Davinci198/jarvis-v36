# Serii cu episoade (Stalker + Xtream) — design (2026-12-20)

## Intent
În tab-ul `SERIES`, apăsarea pe un serial trebuie să deschidă lista de sezoane/episoade și să permită redarea unui episod. Înainte, `ChannelListScreen` afișa „seriile nu au episoade încă. Alege Live sau VOD.” pentru orice serial Stalker/Xtream.

## Cauza rădăcină
- `StalkerClient.mapItem` mapează elementele `type=series` cu `url=""` și `cmd=null` și nu completa `Channel.seriesId`; `ChannelListScreen.handlePlay` bloca serialele fără URL/cmd, iar `SourceRepository.resolveStream` arunca eroare.
- Portalul Stalker (verificat pe `myvipmedia.com:8080`, API 343 / portal 5.6.1) expune serialele în trei pași:
  1. `type=series&action=get_ordered_list&category=*&p=1&sortby=added&fav=0` → serialele (ex. `id="6461:6461"`).
  2. `type=series&action=get_ordered_list&movie_id=6461:6461&season_id=0&episode_id=0&p=1` → sezoanele; fiecare are `id="6461:1"`, `cmd` (base64 `{"series_id":6461,"season_num":1,"type":"series"}`) și `series=[1..24]` (numerele episoadelor).
  3. `type=vod&action=create_link&cmd=<cmd sezon>&series=<număr episod>` → link-ul redabil (`cmd: "ffmpeg http://.../play/movie.php?..."`).
- Xtream: `get_series_info&series_id=<id>` întoarce `episodes` grupat pe sezoane; URL-ul episodului este `{host}/series/{user}/{pass}/{id}.{container_extension}`.

## Comportament
- `Channel` primește `seasonNumber` și `episodeNumber`; `StalkerClient` completează `seriesId` pentru seriale. Pentru canalele deja cache-uite de build-urile anterioare (fără `seriesId`), `SourceRepository` derivă id-ul din prefixul `stalker-series-` / `series-` al `Channel.id`, deci nu mai apare „Serialul nu are un ID valid.”.
- `StalkerRemote.loadSeasons(portal, mac, seriesId)` întoarce `List<StalkerSeason>` (`number`, `cmd`, `episodes`); `resolveLink(..., episode)` trimite `type=vod`, `cmd=cmd sezon`, `series=număr episod` când este episod.
- `XtreamRemote.loadEpisodes(host, user, pass, seriesId)` întoarce `List<XtreamEpisode>` cu URL direct.
- `SourceRepository.loadEpisodes(series)` construiește `SeriesEpisode` cu `Channel` redabil:
  - Stalker: `id="stalker-series-<seriesId>-s<sezon>-e<episod>"`, `name="<serial> · S01E01"`, `cmd=cmd sezon`, `stalker=true`, fără URL.
  - Xtream: `id="series-<seriesId>-s<sezon>-e<episod>"`, nume cu titlul episodului dacă există, `url` direct.
- UI: cardul de serial deschide `SeriesEpisodesScreen` (rută `series`): încărcare, `S01E01` + titlu/episod, buton `ÎNAPOI`, stări `SERIE FĂRĂ EPISOADE` / `EPISOADE INDISPONIBILE` + `REÎNCEARCĂ`.
  - Dacă serialul are mai multe sezoane, se afișează mai întâi lista de sezoane (`SEZONUL N · M EPISOADE`); alegerea unui sezon afișează doar episoadele acelui sezon, iar butonul `SEZOANE` / Back revine la lista de sezoane. Dacă are un singur sezon, episoadele apar direct. Primul element (sezon sau episod) primește focusul.
- Alegerea unui episod apelează `playChannel` (deci intră în istoric) și navighează la player.
- Zapping în player: pentru un episod de serial lista de zapping conține doar episodul activ (cardurile părinte nu sunt redabile direct).
- Istoric: `WatchHistoryEntry` salvează `seriesId`, `seasonNumber`, `episodeNumber` (fără URL/cmd/credențiale). La apăsarea unei intrări de episod, `resolveHistoryEpisode` reîncarcă episoadele din sursa activă și pornește episodul corespunzător.
- Serialurile M3U cu URL direct continuă să se redea direct.

## Non-goals
- Titluri de episoade de la portaluri Stalker care întorc doar numere (se afișează `EPISODUL N`).
- Poziția de reluare în episod.

## Constraints
- Doar Android nativ Kotlin/Compose; fără modificări în `frontend/` / `backend/`.
- Build/test doar în GitHub Actions; verificare pe dispozitive prin ADB.
- Versiune nouă: `47.0.0` / `versionCode 47` (build 45 a eșuat pe canalele cache-uite fără `seriesId`, rezolvat în 46; build 47 aduce selectarea pe sezoane).
