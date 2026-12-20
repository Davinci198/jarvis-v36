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
- Versiune: `49.0.0` / `versionCode 49` (build 48 a avut regresia de autoplay din umbrirea lui `playWhenReady`; build 49 o repară).
