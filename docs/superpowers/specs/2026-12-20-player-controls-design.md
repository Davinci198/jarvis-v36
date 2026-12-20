# Player: derulare, pauză, Back și episoadele sezonului (2026-12-20)

## Intent
În player-ul intern (fullscreen pe TV box și pe telefon):
- utilizatorul poate derula înainte/înapoi în filme și seriale (pași de 10 s) și poate pune pe pauză / relua;
- butonul Back iese din film la prima apăsare;
- în timpul redării unui episod de serial, D-pad stânga deschide lista cu tot sezonul curent și episoadele lui, iar OK pe alt episod îl pornește.

## Cauza problemei cu Back
Pe TV box (MiTV, Android 14), în fullscreen, primul `KEYCODE_BACK` apăsat cât timp focusul era pe rădăcina player-ului nu ajungea la `BackHandler` (în loguri: 16:22:29 și 16:26:13 fără `UI player back`; a doua apăsare la 16:22:30 a funcționat). `BackHandler` rămâne fallback, dar player-ul tratează explicit `KEYCODE_BACK` / `KEYCODE_ESCAPE` în `onPreviewKeyEvent`:
- în `PlayerContent`, când lista de canale/episoade este închisă: la `ACTION_UP` apelează `onBack()` și consumă evenimentul (down + up);
- când lista este deschisă: Back o închide la `ACTION_UP`, fără să iasă din player;
- pe ecranele de resolving/eroare se aplică același tratament prin `Modifier.playerBackKey`.

## Comportament
- **Seek**: butoane `-10s` / `+10s` în controalele fullscreen și în modul normal, plus tastele `MEDIA_REWIND` / `MEDIA_FAST_FORWARD` (și `MEDIA_STEP_BACKWARD` / `MEDIA_STEP_FORWARD`). Poziția este limitată la `[0, durată]` când durata este cunoscută; fără durată nu coboară sub 0.
- **Progress**: bară de progres + timp `MM:SS` / `H:MM:SS`; poziția se actualizează la 500 ms cât timp controalele sunt vizibile; durata necunoscută apare ca `--:--`.
- **Pauză**: butonul devine `PAUZĂ` / `REDĂ`; controalele rămân vizibile cât timp redarea este în pauză și se ascund automat după 6 s doar când redă.
- **Autoplay la zapping**: `PlayerContent` pornește `ExoPlayer` cu `setPlayWhenReady(true)`; starea locală se numește `isPlayWhenReady` ca să nu umbrească proprietatea `ExoPlayer.playWhenReady` din blocul `apply` (build 48 pornea pe pauză și cerea apăsarea butonului la fiecare canal).
- **D-pad stânga în seriale**: `JarvisUiState.activeSeriesEpisodes` păstrează episoadele încărcate (`loadEpisodes`, respectiv `resolveHistoryEpisode`); `PlayerChannels.forPlayer` întoarce pentru un episod toate episoadele sezonului curent, sortate după sezon și episod (fallback: episodul activ). Picker-ul afișează `SEZONUL N`, `M episoade`, iar rândurile `SEZONUL N · EPISODUL M`. UP/DOWN schimbă episodul, OK pornește episodul selectat și îl adaugă în istoric.
- Banner-ul inițial indică `← EPISOADE · ↑↓ SCHIMBĂ EPISODUL` pentru episoade.

## Teste
- `PlayerSeekTest`: limitarea seek-ului, formatarea timpului, fracția de progres.
- `PlayerChannelsTest`: sezonul întreg pentru episodul activ + fallback.
- `JarvisViewModelTest`: `activeSeriesEpisodes` după `loadEpisodes` și `resolveHistoryEpisode`.
- `SourceRepositoryTest`: `resolveHistoryEpisodeWithEpisodes` întoarce episodul + lista completă.

## Constraints
- Doar Android nativ Kotlin/Compose; fără modificări în `frontend/` / `backend/`.
- Build/test doar în GitHub Actions; verificare pe dispozitive prin ADB.
- Versiune: `50.0.0` / `versionCode 50` (build 49 a reparat autoplay-ul după zapping; build 50 adaugă seek pe bară, ținere apăsată pe `±10s` și reluare de unde a rămas filmul/episodul).

## Build 50 — seek pe bară, hold pe ±10s, reluare

- **Bară de progres interactivă**: `PlayerSeekRow` e focusabilă; Left/Right derulează ±10 s, OK face pauză/redare; pe touch, tap pe bară sare la poziția atinsă (`detectTapGestures`), iar drag orizontal derulează și aplică poziția la eliberare (`detectHorizontalDragGestures`).
- **Ținere apăsată pe `-10s` / `+10s`**: `HoldSeekButton` declanșează imediat un pas de 10 s, apoi după 450 ms repetă la fiecare 300 ms cât timp butonul e ținut apăsat (OK pe telecomandă sau atingere pe telefon), oprindu-se la eliberare / pierderea focusului.
- **Reluare de unde a rămas**: pozițiile pentru VOD și seriale (nu LIVE) se salvează periodic (5 s), la pauză, seek, bară și la închiderea playerului, criptat în `EncryptedSourceStorage` (`jarvis.playback.v1`, max 100 intrări). La redeschidere, playerul pornește de la poziția salvată dacă nu e în primele secunde sau în ultimele 15 s de final; afișează `RELUIAT DE LA mm:ss` și loghează `PLAYER resume`. La finalul redării poziția se șterge.
