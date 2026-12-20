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
3. Docs/versiune: spec + plan, `README.md` la `45.0.0`, `versionCode 45`, notă în `shuricode-findings.md`.
4. Verificare dispozitive: APK 45 instalat pe telefon și TV box; pe TV box se verifică serial → sezoane → episod redabil, intrare în istoric și reluare.
5. Merge: `main` ← `feat/picture-in-picture` (`--no-ff`), push `main`, verificat CI + release GitHub `v45`, rulat Suricode pe `main` și consemnat rezultatul.
