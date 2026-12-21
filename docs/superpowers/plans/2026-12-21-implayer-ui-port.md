# Plan: Port UI iMPlayer în Jarvis IPTV (Android nativ, Compose)

Data: 2026-12-21
Branch: `feat/implayer-ui` (din `main` 741bba0)
Spec de referință: layout-urile și capturile iMPlayer extrase din APK (`com.myiptvonline.implayer`) + dump-ul de pe TV box (1920×1080).

## Scop
Rescrierea completă a stratului UI Jarvis în stil iMPlayer, păstrând toată logica existentă (M3U URL/fișier, Xtream, Stalker MAC, Live/VOD/Series, favorite, istoric, EPG, player intern/extern/PiP, setări, update, EN/RO). TV box 1920×1080 + D-pad prioritar, layout adaptiv și pentru telefon.

## Design tokens iMPlayer
- Fundal: `#0F0F0F`; panouri: `#13161B` / `#1C2026`; carduri: `#292E34`; rânduri canal: `#202020`; glass EPG: `#0DAAAAAA`.
- Accent focus: `#3974F4`; accent secundar: `#F55663`; text: `#FFFFFF`; text secundar: `#888888`; mut: `#616161`.
- Rază carduri: `18dp`; rază mică: `10dp`; meniu lateral: `300dp`.
- Preview: `300×169dp`; rând canal: `55dp`; grilă EPG: `150dp / 30 min`.
- Tipografie: sans-serif, titluri 16–28sp bold/medium, meta 12–14sp.

## Ecrane (adaptate funcțiilor Jarvis)
1. **ImApp** – shell cu rutare, meniu lateral, toast, montare player, zap channels.
2. **ImSideMenu** – panou 300dp (logo Jarvis, playlist activă, itemi Live TV / Movies / TV Series / Favorites / History / Update Playlist / Playlists Manager / Settings).
3. **ImLiveTvScreen** – ghid Live TV: preview+info sus, timeline EPG, rânduri canale + celule program; pe telefon listă compactă. Grupuri + ascundere grupuri în dialog stil iMPlayer.
4. **ImBrowseScreen** – grilă postere Movies / TV Series / Favorites cu panou info și selector grup.
5. **ImDetailsScreen** – detalii film (Watch Now / Favorite) + detalii serial (sezoane + episoade, Watch S1 E1, retry).
6. **ImHistoryScreen** – istoric în carduri iMPlayer, reluare episoade, clear.
7. **ImSearchScreen** – căutare pe tip (Toate / Live / Movies / Series), input TV + rezultate.
8. **ImPlaylistsScreen** – manager playlist: adaugă sursă (M3U URL/fișier, Xtream, Stalker), listă salvată, cache activ.
9. **ImSettingsScreen** – limbă, update aplicație, vizibilitate grupuri, despre.
10. **PlayerScreen** – restilizare overlay iMPlayer (clock+date pill, logo canal, titlu program, progress, iconițe, pastile Next/program, buton central albastru, PiP/VLC/reload/episoade/favorite).

## Pași
- [x] Analiză layout-uri iMPlayer + dump TV box + capturi.
- [x] Design system: `ui/im/ImTheme.kt`, componente, iconițe.
- [x] Shell + meniu + dialog grupuri.
- [x] Ecrane Live TV, Browse, Detalii, History, Search, Playlists, Settings.
- [x] Restilizare PlayerScreen.
- [x] Strings EN/RO + MainActivity wiring.
- [x] Teste pure helpers noi + compile local (`gradle testDebugUnitTest`).
- [ ] Push branch → CI → instalare APK pe TV box/emulator → capturi → fixuri.
- [ ] Suricode scan după push.
