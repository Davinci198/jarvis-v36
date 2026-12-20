# Istoric vizualizare — design (2026-12-20)

## Intent
Utilizatorul vrea să vadă rapid canalele pornite recent (LIVE / VOD / SERIES), direct din aplicație, și să poată relua un canal cu OK din telecomandă. După livrare, branch-ul `feat/picture-in-picture` se merge-uiește în `main`.

## Abordări
1. **Tab nou `ISTORIC` în panoul lateral + ecran dedicat** (aleasă): consistent cu `FAVS` / `SRC`, accesibil cu D-pad ←/→ + OK din panou; listă simplă, fără grupuri.
2. Secțiune în panoul lateral: ar încărca panoul cu o listă variabilă și ar amesteca navigarea pe niveluri.
3. Doar „ultimul canal" în ecranul LIVE: prea puțin pentru un istoric real.

## Comportament
- La fiecare `playChannel` (selecție din listă, picker fullscreen sau zapping), canalul este înregistrat în istoric: `channelId`, `watchedAt`, plus snapshot `name`, `kind`, `group`, `logo`.
- Ordine: cel mai recent primul; reluarea unui canal îl mută în cap; maximum 100 intrări; duplicatele după `channelId` sunt eliminate.
- Persistență criptată AES-GCM în `EncryptedSourceStorage` (`jarvis.history.v1`), încărcată la `hydrate()`.
- Ecran `ISTORIC`: header „JARVIS // ISTORIC", contor, buton `ȘTERGE` (cu confirmare? nu — șterge direct, ca acțiune explicită), listă cu număr, logo, nume, grup + tip și timp relativ (ACUM / ACUM n MIN / ACUM n H / IERI / ACUM n ZILE).
- OK pe o intrare: pornește canalul din lista curentă (după `channelId`); dacă canalul nu mai există în lista curentă, afișează notificare și nu pornește nimic.
- Navigarea D-pad: cardurile folosesc `FocusableCard`, butonul `ȘTERGE` folosește `FocusableButton`.
- Nu se stochează URL-uri sau credențiale în istoric — doar metadate și id-ul canalului.

## Non-goals
- Poziția de reluare (minutul) pentru VOD.
- Istoric per sursă sau sincronizare între dispozitive.

## Constraints
- Doar Android nativ Kotlin/Compose; fără modificări în `frontend/` / `backend/`.
- Build/test doar în GitHub Actions; verificare pe TV box prin ADB.
- Versiune nouă: `44.0.0` / `versionCode 44`.
