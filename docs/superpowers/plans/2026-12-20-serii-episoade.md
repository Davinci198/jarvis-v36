# Plan — serii cu episoade (2026-12-20)

1. Strat remote + teste (TDD roșu/verde):
   - `StalkerClientTest`: `loadSeasons` parsează sezoane + `cmd` + lista `series`; `resolveLink` pentru episod trimite `type=vod`, `cmd=cmd sezon`, `series=număr episod`; `mapItem` completează `seriesId`.
   - `HttpAndXtreamTest`: `XtreamClient.loadEpisodes` parsează `get_series_info` și construiește URL-urile `/series/user/pass/id.ext`.
   - CI roșu: run `50632896097` pe `6d43f42` (teste eșuate pentru comportamentul lipsă).
   - CI verde: run `50633125466` pe `1258279`.
2. Model + repository + istoric + player + UI + teste (TDD roșu/verde):
   - `SeriesEpisode`, `seriesEpisodeName`, `groupEpisodesBySeason`; `Channel.seasonNumber/episodeNumber`; `WatchHistoryEntry.seriesId/seasonNumber/episodeNumber`.
   - `SourceRepository.loadEpisodes` (Stalker + Xtream), `resolveHistoryEpisode`, `resolveStream` trimite numărul episodului.
   - `PlayerChannels.forPlayer` întoarce doar episodul activ pentru episoade.
   - `SeriesEpisodesScreen` + rută `series` în `JarvisApp`; `ChannelListScreen` deschide ecranul de episoade; `HistoryScreen` rezolvă intrările de episoade.
   - CI roșu: run `50633445453` pe `ec28b4a` (teste eșuate pentru stub-uri).
   - CI verde: run `50633825767` pe `5efe348` (unit tests + APK).
3. Docs/versiune: spec + plan, `README.md` la `47.0.0`, `versionCode 47`, notă în `shuricode-findings.md`.
   - Build 45 instalat pe TV: s-a văzut „Serialul nu are un ID valid.” pentru canalele de serial cache-uite de build 44 (fără `seriesId`). Teste roșu/verde pentru derivarea id-ului din `Channel.id` (`stalker-series-` / `series-`) și pentru căutarea părintelui legacy în istoric; build 46 verde în CI și verificat pe TV (Charmed 2018: 8 sezoane / 171 episoade, S02E09 redat `PLAYER state=READY`, istoric 8 intrări).
   - Build 47: selectare pe sezoane — `seasonsForEpisodes` / `resolveSelectedSeason` (teste roșu `f76ad78` → verde), `SeriesEpisodesScreen` arată mai întâi sezoanele când sunt ≥2, apoi doar episoadele sezonului ales; buton `SEZOANE` / Back revine la sezoane; un singur sezon → episoade direct.
4. Verificare dispozitive: APK 47 instalat pe telefon și TV box; pe TV box se verifică serial → sezoane → episod redabil, intrare în istoric și reluare.
5. Merge: `main` ← `feat/picture-in-picture` (`--no-ff`), push `main`, verificat CI + release GitHub `v45`, rulat Suricode pe `main` și consemnat rezultatul.
