# Player controls — plan (2026-12-20)

1. Teste roșu (CI): `PlayerSeekTest`, teste `PlayerChannelsTest` pentru sezonul curent, `JarvisViewModelTest` pentru `activeSeriesEpisodes`, `SourceRepositoryTest` pentru `resolveHistoryEpisodeWithEpisodes`.
2. Implementare:
   - `PlayerSeek` (seek limitat, progres, format timp).
   - `PlayerChannels.forPlayer(..., seriesEpisodes)` → episoadele sezonului curent.
   - `SourceRepository.resolveHistoryEpisodeWithEpisodes` + cache `activeSeriesEpisodes` în `JarvisViewModel`/`JarvisUiState`, transmis din `JarvisApp`.
   - `PlayerScreen`: Back explicit în `onPreviewKeyEvent` (+ `playerBackKey` pe resolving/eroare), butoane `-10s`/`+10s`, `PAUZĂ`/`REDĂ`, bară de progres, taste media, controale vizibile în pauză, picker `SEZONUL N` cu episoade.
3. Docs/versiune: spec + plan, `README.md` la `48.0.0`, `versionCode 48`, notă în `shuricode-findings.md` (inclusiv scanarea Suricode pe `main` `95b8920`).
4. Verificare: CI verde, APK 48 instalat pe telefon și TV box; pe TV box se verifică seek/pauză, Back la prima apăsare și D-pad stânga cu episoadele sezonului.
5. Fix autoplay (build 49): în `PlayerContent` starea locală `playWhenReady` umbrea `ExoPlayer.playWhenReady` în `apply { playWhenReady = true }`, deci playerul pornea pe pauză și zapping-ul live cerea apăsarea butonului. Redenumit `isPlayWhenReady` + `setPlayWhenReady(true)` explicit; versiune `49.0.0` / `versionCode 49`.
6. Build 50: seek pe bară (tap + drag + taste), `HoldSeekButton` pentru `-10s`/`+10s` (repeat 450 ms / 300 ms) și reluare poziție pentru VOD/seriale (`PlaybackPositions`, `SourceStorage.savePlaybackPositions`, `SourceRepository.recordPlaybackPosition/clearPlaybackPosition`, `JarvisViewModel` delegare, `PlayerScreen` salvare periodică + la pauză/seek/dispose + resume la `READY` cu reset lângă final). Versiune `50.0.0` / `versionCode 50`.
7. Build 51: seek cu controalele ascunse afișează doar bara (`PlayerSeekHud`, ascundere 2,5 s) în loc de panoul complet; subtitrările sunt ridicate deasupra panoului prin `PlayerOverlay.subtitleFraction` + `SubtitleView.setBottomPaddingFraction`; teste `PlayerOverlayTest` (roșu `8afcc35` → verde). Versiune `51.0.0` / `versionCode 51`.
8. Build 52: butonul din mijloc afișează întâi doar bara de derulare (al doilea OK deschide meniul complet); cât bara e vizibilă, Stânga/Dreapta derulează ±10 s, Back o închide. Panoul complet mutat în partea de sus în fullscreen ca să nu mai acopere subtitrările; eliminat `PlayerOverlay`/`PlayerOverlayTest` (lift-ul pe `SubtitleView` nu era suficient / subtitrări arse). Versiune `52.0.0` / `versionCode 52`.
9. Build 53 (branch `feat/tv-guide-ui`): ghid TV fullscreen + drawer grupuri + panou EPG în overlay-ul de canale + ceas permanent, inspirate de iMPlayer, doar UI (fără cod de streaming MAC/M3U/Stalker). Teste `TvGuideStateTest` roșu (`abb2321`) → verde. Versiune `53.0.0` / `versionCode 53`.
