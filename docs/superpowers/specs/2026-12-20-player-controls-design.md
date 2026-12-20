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
- Versiune: `52.0.0` / `versionCode 52` (build 50 adaugă seek pe bară, ținere apăsată pe `±10s` și reluare; build 51–52 mută controalele sus și afișează întâi doar bara de derulare, ca subtitrările să nu mai fie acoperite).

## Build 50 — seek pe bară, hold pe ±10s, reluare

- **Bară de progres interactivă**: `PlayerSeekRow` e focusabilă; Left/Right derulează ±10 s, OK face pauză/redare; pe touch, tap pe bară sare la poziția atinsă (`detectTapGestures`), iar drag orizontal derulează și aplică poziția la eliberare (`detectHorizontalDragGestures`).
- **Ținere apăsată pe `-10s` / `+10s`**: `HoldSeekButton` declanșează imediat un pas de 10 s, apoi după 450 ms repetă la fiecare 300 ms cât timp butonul e ținut apăsat (OK pe telecomandă sau atingere pe telefon), oprindu-se la eliberare / pierderea focusului.
- **Reluare de unde a rămas**: pozițiile pentru VOD și seriale (nu LIVE) se salvează periodic (5 s), la pauză, seek, bară și la închiderea playerului, criptat în `EncryptedSourceStorage` (`jarvis.playback.v1`, max 100 intrări). La redeschidere, playerul pornește de la poziția salvată dacă nu e în primele secunde sau în ultimele 15 s de final; afișează `RELUIAT DE LA mm:ss` și loghează `PLAYER resume`. La finalul redării poziția se șterge.

## Build 51 — seek fără acoperirea subtitrărilor

- **Seek cu controalele ascunse** (taste media rewind/fast-forward): nu mai deschide panoul complet; apare doar `PlayerSeekHud` — o bară subțire de progres cu timp curent/total, sus-centru, care se ascunde după 2,5 s de la ultima derulare. Pașii consecutivi se acumulează din `positionMs`.
- **Subtitrări deasupra panoului**: `PlayerVideoSurface` primește fracția de ridicare calculată de `PlayerOverlay.subtitleFraction(panelHeightPx, rootHeightPx, gapPx)` din înălțimea reală a panoului de jos (`onSizeChanged`) și o aplică pe `PlayerView.subtitleView.setBottomPaddingFraction(...)`. Când panoul complet e vizibil (inclusiv la ținerea apăsată pe `±10s`), subtitrările urcă deasupra lui; când controalele sunt ascunse revin la poziția implicită.

## Build 52 — centru = bară de derulare, panou sus (fără acoperirea subtitrărilor)

- **OK / butonul din mijloc când controalele sunt ascunse**: afișează doar bara compactă de derulare (`PlayerSeekHud`, sus-centru, 3 s). Cu bara vizibilă: Stânga/Dreapta derulează ±10 s, Back o închide, iar **OK din nou** deschide panoul complet de controale. Tastele media rewind/fast-forward afișează și ele doar bara.
- **Panoul complet mutat sus**: în fullscreen, bara de titlu și panoul cu seek + butoane sunt acum un singur `Column` aliniat `TopStart`; nimic nu mai acoperă zona de jos unde apar subtitrările (inclusiv cele arse în video). `PlayerOverlay`/`subtitleFraction`/`setBottomPaddingFraction` au fost eliminate.
- **Banner scurt actualizat**: `← EPISOADE · ↑↓ EPISOD · OK BARĂ · OK×2 MENIU` (respectiv `CANALE`).

## Build 53 — Ghid TV inspirat de iMPlayer (doar UI, fără modificări de streaming)

- **Ghid TV fullscreen** (`TvGuideScreen`, ruta `guide` din tab-ul LIVE, buton `GHID`): antet cu titlu, contor canale, ceas permanent, grup activ; bară de timp cu `ACUM ÎN DIRECT` + 4 intervale de 30 min; rânduri mari de canal (număr, logo, nume, grup, celulă EPG `Fără informații · <canal>` cu grilă de 5 coloane, marcaj `▶ ACUM` pe canalul care redă); focus clar și memorie pe canal; OK redă canalul focalizat; Back iese.
- **Drawer de grupuri în ghid** (Stânga): listă de grupuri live cu contor, navigare sus/jos, OK alege grupul și închide drawer-ul, Dreapta/Back închide; focusul revine în listă.
- **Overlay canale în player** (`ChannelPickerPanel`): două coloane — stânga lista de canale/episoade cu index/ACUM, dreapta panou `PROGRAM`/`EPISOD` cu card oră+dată live, logo, nume, grup/sezon și celula EPG pentru canalul selectat; navigarea existentă rămâne neschimbată.
- **Ceas permanent sus-dreapta** în player (overlay când controalele sunt ascunse, în bara de sus când sunt vizibile, și în header-ul modului NORMAL).
- **Fără atingerea codului de streaming**: nu s-au modificat `data/remote/*`, `SourceRepository`, `JarvisViewModel` sau secțiunile ExoPlayer/rezolvare URL din `PlayerScreen`; toate schimbările sunt UI + `TvGuideState` pur testabil; tema verde existentă (`JarvisColors`) păstrată.
