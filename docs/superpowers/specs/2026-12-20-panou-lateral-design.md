# Design: Panou lateral categorii LIVE / VOD / SERIES

Data: 2026-12-20
Status: aprobat de utilizator (2026-12-20)

## 1. Intent și de ce

Pe Android TV, bara de tab-uri de jos nu poate fi atinsă cu telecomanda fără a trece prin sute/mii de canale, iar pe telefon grupele providerului sunt un rând orizontal de butoane sortate alfabetic. Providerul trimite însă grupele într-o ordine anume (ex. `Romania`, `⭐⭐⭐GERMANIA⭐⭐⭐`, ..., `Filme 4K`, ..., `Serialul Pro`, `Serial ...`), iar utilizatorul vrea să ajungă direct la LIVE, VOD sau SERIES și la grupa dorită, cu telecomanda sau cu swipe.

## 2. Goals

- Panou lateral care se deschide cu swipe din stânga spre dreapta pe telefon și cu D-pad ← / buton `☰` pe telecomandă.
- În panou: **LIVE / VOD / SERIES** sus, mereu vizibile, plus **FAVS / SRC** în același rând, ca toate destinațiile să fie accesibile cu D-pad ←/→.
- Sub taburi: `TOATE` + grupele secțiunii curente, cu numele exacte ale providerului, în ordinea providerului (fără sortare alfabetică), cu număr de canale.
- Alegerea unei grupe filtrează lista principală la grupa respectivă și închide panoul; `TOATE` arată toate canalele secțiunii.
- Telecomanda: ←/→ schimbă taburile, ↓ intră în grupe, ↑ revine la taburi / grupa anterioară, OK alege, Back închide panoul; focusul/evenimentele nu ajung în lista din spate cât timp panoul e deschis.
- Bara de jos dispare; antetul listei are `☰` + titlul secțiunii (și grupa activă).
- Ordinea grupelor: M3U = ordinea primei apariții în playlist; Xtream = ordinea din `get_*_categories`; Stalker = ordinea din `get_genres` / `get_categories`. Se păstrează în storage pentru a supraviețui restartului.
- Clasificare corectată: `Filme ...` → VOD, `Serial ...` / `Serialul ...` / nume cu tipar episod (`S01 E01`) → SERIES; grupele cu spațiu la final (ex. `Romania `) se potrivesc la filtrare.

## 3. Non-goals

- EPG, catch-up, înregistrare, căutare globală între secțiuni.
- Redesign complet al ecranului SRC sau al playerului.
- Suport iOS/web.

## 4. Approaches

1. **Drawer Material3 cu taburi fixe sus + navigare D-pad custom cât e deschis** (aleasă). Folosește `ModalNavigationDrawer` pentru swipe/scrim și păstrează ordinea/starea în Compose; evenimentele de tastatură cât e deschis sunt interceptate la nivel rădăcină, deci nu depindem de focus traversal care ar putea sări în lista din spate.
2. Tab-uri doar în bara de jos, cu shortcut-uri de telecomandă — respinsă: nu rezolvă problema atingerii VOD/SERIES fără sute de canale și nu oferă lista de grupe.
3. Drawer cu secțiuni LIVE/VOD/SERIES una sub alta (accordion) — respinsă: VOD/SERIES ajung sub sute de grupe LIVE; utilizatorul a respins explicit această așezare.

## 5. Design

- `JarvisApp`: înlocuiește `JarvisBottomBar` cu `ModalNavigationDrawer` (gesturesEnabled doar pe ruta de taburi). Starea globală: `selectedTabName`, `activeGroup`, `searchFocused`, starea panoului (`panelKind`, `panelIndex`, `panelLevel`).
- Deschidere: swipe (drawer), buton `☰` din antet, D-pad ← în lista de canale când căutarea nu e focusată, `KEYCODE_MENU`.
- Panou: rând fix de taburi `LIVE | VOD | SERIES | ★ FAVS | ⚙ SRC`; listă `LazyColumn` cu `TOATE (n)` + grupe; scroll automat la selecția remote; rândurile au highlight de selecție și focus remote.
- `ChannelFilters`: `ALL` + `groupNames(channels, providerOrder)` care păstrează ordinea providerului, normalizează spațiile exterioare, adaugă grupele lipsă din provider în ordinea apariției și tratează grupa goală ca `UNCATEGORIZED`; `filter` compară grupele normalizat.
- `ProviderGroups` (live/vod/series) în modele, în `ChannelsEnvelope` (retrocompatibil, default gol) și în `SourceState`; la hydrate, dacă lipsește, se derivă din ordinea canalelor. Xtream/Stalker întorc ordinea categoriilor din portal.
- `M3uParser`: trimează grupele; `detectKind` extins cu `filme?`, `desene`, `adult`, `serial(ul)?`, plus tipar episod în nume.
- `ChannelListScreen`: fără rândul de chipsuri; antet cu `☰` și grupa activă; search raportează focusul către `JarvisApp`.

## 6. Ce rămâne de decis de builder

- Dimensiunea exactă a panoului (max ~360dp / 86% lățime) și stilul exact al highlight-ului, în tema JARVIS existentă.
- Detaliile de scroll/animare la deschidere/închidere.
- Testele unitare pentru ordinea grupelor, clasificare, filtrare cu spații și serializarea `ProviderGroups`.
