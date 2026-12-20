# Design: Liste salvate cu nume

Data: 2026-12-20
Status: aprobat de utilizator (2026-12-20, cerere „listele încă nu se salvează cu nume")

## 1. Intent și de ce

Acum aplicația păstrează doar sursa activă; dacă încarci altă listă, cea veche se pierde. Utilizatorul vrea să poată salva mai multe liste cu nume, să le activeze ulterior și să le șteargă, păstrând credențialele și canalele criptate.

## 2. Goals

- Câmp **NUME LISTĂ** în SRC (salvat în draft, opțional). La încărcarea cu succes a unei surse (M3U URL / fișier M3U / Xtream / Stalker), lista se salvează automat cu numele introdus; dacă e gol, primește nume automat `Listă 1`, `Listă 2`, ...
- Același nume (fără diferență de majuscule, trim) actualizează lista existentă (păstrează id-ul, înlocuiește sursa + canalele).
- Panou **LISTE SALVATE** în SRC: carduri pentru fiecare listă cu nume, tip + țintă mascată, număr de canale, badge `ACTIVĂ`; butoane `ACTIVEAZĂ` și `ȘTERGE`.
- Buton `SALVEAZĂ CURENTA`: salvează sursa activă + canalele sub numele din câmpul NUME LISTĂ (util pentru lista activă veche, nesalvată încă, și pentru redenumire/duplicare rapidă fără re-descărcare).
- Sursa activă veche, care nu există în lista salvată, apare ca un card `Listă activă` cu badge `ACTIVĂ`.
- Fiecare listă salvată are fișier propriu criptat cu canalele ei; indexul listelor (cu sursele, deci credențiale) este criptat în prefs. Ștergerea unei liste șterge și fișierul ei; dacă lista ștearsă e cea activă, se golește și sursa activă.
- Compatibilitate cu datele existente: `channels.enc` vechi (fără grupe) se încarcă și derivă grupele din ordinea canalelor; listele vechi nu există în index până nu sunt salvate.

## 3. Non-goals

- Sincronizare în cloud, export/import listelor salvate.
- Favorite separate pe listă (rămân globale ca acum).
- Editare nume in-place (se poate salva din nou cu alt nume; redenumirea nu e cerută).

## 4. Approaches

1. **Index criptat în prefs + câte un fișier criptat de canale per listă** (aleasă). Izolează datele, permite ștergere curată și refolosirea `ChannelsEnvelope` existent.
2. Un singur fișier mare cu toate listele — respinsă: încărcare/scriere costisitoare pentru liste de 19k canale și risc de corupere a tuturor listelor.
3. Salvare doar a sursei, re-descărcare la activare — respinsă: cere rețea și pierde listele locale M3U_file.

## 5. Design

- Modele: `SavedList(id, name, source, channelCount, createdAt, updatedAt)`, `ProviderGroups`; `FormDraft` + `DraftState` primesc `listName`.
- Storage: `PersistedData` primește `providerGroups` și `savedLists`; `SourceStorage` primește `saveSavedLists`, `saveListChannels`, `loadListChannels`, `deleteListChannels`; `saveChannels` primește `ProviderGroups`. Fișiere listă în `filesDir/lists/<id>.enc` (id validat `[A-Za-z0-9_-]{1,80}`), scriere atomică tmp+rename. `ChannelsEnvelope` primește `groups` cu default gol.
- Repository: `loadM3uUrl/loadM3uRaw/loadXtream/loadStalker` primesc `listName: String?`; după parsare salvează lista (upsert după nume) înainte de a persista sursa activă; `saveCurrentList(name)`, `activateSavedList(id)`, `deleteSavedList(id)`; `SourceState` primește `providerGroups`, `savedLists`.
- ViewModel: `onListNameChange`, `saveCurrentList`, `activateSavedList`, `deleteSavedList`, toast-uri și loguri `JARVIS` sanitizate (fără URL-uri cu credențiale / MAC complet).
- SRC: câmp `NUME LISTĂ (OPȚIONAL)` deasupra selectorului de mod; panou `LISTE SALVATE` după formular cu carduri focusabile pentru telecomandă.

## 6. Ce rămâne de decis de builder

- Formatarea exactă a cardurilor și a toast-urilor.
- Mesajele de eroare pentru fișier lipsă/corupt la activare.
- Testele unitare pentru upsert pe nume, auto-nume, activare/ștergere, compatibilitate envelope vechi.
