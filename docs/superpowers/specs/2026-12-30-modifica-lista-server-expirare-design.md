# Modifică listă: server editabil, expirare automată și MAC pe telefon — design

**Data:** 2026-12-30
**Branch:** `feat/v73-modify-list-server-expiry`

## Intent

Utilizatorul trebuie să poată edita din „Modifică lista" serverul/configurația oricărei liste salvate, nu doar numele și MAC-ul. Pentru listele Stalker, perioada de expirare se citește automat din portal și se afișează în dialog și în lista de playlists. Pe pagina „Trimite lista pe TV" trebuie să se poată introduce și un MAC, folosit la linkurile portal/M3U.

## Cerințe

1. **Server editabil în „Modifică lista"**
   - Stalker: Nume, Server (portal URL), Adresă MAC.
   - M3U URL: Nume, URL listă, MAC opțional, URL EPG opțional.
   - Xtream: Nume, Host/server, Utilizator, Parolă.
   - M3U File: doar Nume (nu are server).
   - Validare și normalizare identice cu fluxul de adăugare; sursa listei active se actualizează imediat.
   - Dacă serverul/MAC-ul Stalker se schimbă, expirarea veche se șterge până la următorul refresh.

2. **Expirare automată Stalker**
   - `StalkerClient` citește câmpul `expire` din profilul portalului (epoch secunde sau milisecunde) la `load` și `loadLive`.
   - `SavedList.expiresAt: Long?` păstrează expirarea în milisecunde; câmp serializabil cu default `null` pentru compatibilitate cu datele existente.
   - La încărcarea/refresh-ul listei Stalker, expirarea se salvează; refresh-ul actualizează valoarea.
   - Dialogul afișează read-only: data expirării + zilele rămase, „Expirată" sau „Expirare nedisponibilă".
   - Rândul listei Stalker arată expirarea în subtitlu când există.

3. **MAC pe pagina de telefon**
   - `PhoneListPayload` are câmpul `mac`; formularul HTML are input „Adresă MAC (opțional)".
   - MAC-ul introdus e validat (format `AA:BB:CC:DD:EE:FF`), trimis la TV și transmis către `loadM3uUrl(link, mac, ...)`.
   - Linkurile portal cu MAC ajung în fluxul Stalker existent.

## Abordări

- **A (aleasă):** expirarea se stochează pe `SavedList` la fiecare încărcare/refresh Stalker; dialogul folosește un `SavedListEdit` comun pentru toate tipurile. O singură citire de profil per încărcare, afișare instantanee și offline după refresh.
- **B (respinsă):** interogarea portalului la fiecare deschidere a dialogului — încetinește UI-ul, eșuează offline și adaugă cereri inutile.
- **C (respinsă):** expirare introdusă manual — utilizatorul a cerut explicit automat.

## Non-goals

- Nu se modifică fluxul de telecomandă/QR existent și nici securitatea serverului de telefon.
- Nu se adaugă editare manuală a expirării.
- Nu se schimbă formatul backup-ului; `expiresAt` fiind opțional, datele vechi rămân valide.

## Fișiere principale

- `data/model/Models.kt`: `SavedList.expiresAt`, `SavedListEdit`.
- `data/remote/StalkerClient.kt`: parsare `expire` în `StalkerLoadResult.expiresAt`.
- `data/repository/SourceRepository.kt`: propagare expirare la save/refresh, `updateSavedList(id, edit)` cu validare pe tipuri.
- `ui/JarvisViewModel.kt`: wrappers `updateSavedList`/`renameSavedList`, sincronizare draft pentru toate câmpurile.
- `ui/im/ImPlaylistsScreen.kt`: câmpuri editabile pe tip + afișare expirare.
- `data/remote/PhoneListServer.kt`: câmp MAC în payload/formular + validare.
- `res/values/strings_im.xml`, `res/values-ro/strings_im.xml`: texte EN/RO.

## Siguranță

- MAC-ul și credențialele nu se loghează în clar; se păstrează regulile existente de mascare.
- Se păstrează validările de URL și normalizarea MAC/portal.
