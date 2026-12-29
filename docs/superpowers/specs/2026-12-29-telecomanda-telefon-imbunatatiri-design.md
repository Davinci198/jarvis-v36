# Îmbunătățire telecomandă telefon — design

Data: 2026-12-29
Status: aprobat de utilizator („Hai sa vedem ce iese”)

## 1. Scop

Pagina de telecomandă deschisă din telefon (`PhoneRemoteServer`) trebuie să acopere toate tastele din
Setări → Telecomandă și să permită introducerea de text de pe telefon în câmpul activ de pe TV
(căutare filme/seriale, formulare de provider/playlist, alte câmpuri text).

## 2. Ce lipsește acum

Față de `RemoteKey` din `RemoteControlSettings.kt`, pagina are deja: OK, Back, Up/Down/Left/Right,
Play/Pause, Rewind, Fast forward, Info, Menu, Channel +/-, plus Volume -/+/Mute. Lipsesc:

- Guide
- Previous / Next
- Red / Green / Yellow / Blue
- Bookmark

Pagina nu are tastatură, iar cardul de transfer setări este mereu extins și ocupă mult spațiu.

## 3. Abordare

Extindem serverul HTTP existent și pagina servită de el, fără dependențe noi:

- `PhoneRemoteAction` primește acțiunile lipsă (`guide`, `previous`, `next`, `red`, `green`,
  `yellow`, `blue`, `bookmark`) plus `backspace` pentru tastatură.
- `MainActivity` le trimite ca `KeyEvent`-uri Android (`KEYCODE_GUIDE`, `KEYCODE_MEDIA_PREVIOUS`,
  `KEYCODE_MEDIA_NEXT`, `KEYCODE_PROG_RED/GREEN/YELLOW/BLUE`, `KEYCODE_BOOKMARK`,
  `KEYCODE_DEL`), deci respectă și remaparea tastelor din player.
- Endpoint nou `POST /r/<token>/text` cu corp `text/plain; charset=utf-8`; păstrează protecția
  prin token și expirarea sesiunii existente. Respinge textul gol sau mai lung de 4096 caractere.
  Nu loghează textul (poate conține URL-uri cu credențiale).
- `PhoneRemoteServer` primește callback-ul `onText`; `JarvisViewModel` îl leagă de un handler nou,
  iar `MainActivity` îl execută pe thread-ul UI. Textul se inserează în câmpul focusat prin
  `InputConnection.commitText`; dacă nu există conexiune activă, se încearcă generarea de
  `KeyEvent`-uri ASCII cu `KeyCharacterMap` ca fallback.
- În pagină, tastatura este un panou vizibil sus: câmp text + `Trimite` + `⌫`. Câmpul are
  autocorectare/autocapitalizare oprite pentru URL-uri; după trimitere reușită se golește și apare
  o confirmare scurtă. Butonul `⌫` trimite `backspace` în câmpul activ de pe TV.

### De ce nu alternativele

- Butoane dedicate în aplicație pentru fiecare formular (search/provider) ar duplica logica și nu
  ar acoperi toate câmpurile text; inserarea în câmpul focusat funcționează uniform.
- Trimiterea caracter cu caracter la fiecare tastă ar crea curse de rețea și probleme cu
  autocorectarea; trimiterea explicită prin `Trimite` este previzibilă și simplu de controlat.

## 4. Aspect și interacțiune

- Butoanele lipsă se adaugă în grupuri clare:
  - rândul de sus: Acasă, Ghid, Meniu, Info, Marcaj;
  - transport media: Rewind, Anterior, Redare/Pauză, Următor, Forward;
  - canal/volum: Can −, Can +, Vol −, Vol +, Mut;
  - rând colorat: Roșu, Verde, Galben, Albastru, cu culorile respective.
- Panoul de tastatură este deasupra telecomenzii, ca să rămână vizibil când telefonul deschide
  tastatura proprie.
- Transferul setărilor LAN devine o secțiune pliabilă (`<details>`) închisă implicit; inputul de
  fișier este stilizat cu buton și nume de fișier selectat.
- Feedback discret pentru trimiterea textului / erori; butoanele păstrează starea de apăsare.
- Fără assets externe; CSS/JS rămân inline, compatibile cu CSP-ul actual.

## 5. Non-obiective

- Fără oglindire live a conținutului TV în pagină.
- Fără modificarea setării `exitValidation` sau a protocolului de transfer setări.
- Fără sincronizare automată caracter cu caracter a tastaturii telefonului.

## 6. Restricții

- Fără dependențe Gradle noi.
- Strings pentru pagina HTML rămân bilingve prin `AppMessages.t(EN, RO)`.
- Sesiunea și tokenul rămân neschimbate; nicio comandă fără token valid.
- Testele noi folosesc serverul real pe `127.0.0.1`, ca testele existente.

## 7. Teste

- `PhoneRemoteServerTest`:
  - pagina conține butoanele pentru toate acțiunile noi, câmpul de tastatură și secțiunea de setări;
  - `POST /text` trimite textul exact (UTF-8) callback-ului `onText`;
  - text gol sau peste limită returnează 400; metodă greșită returnează 405;
  - `PhoneRemoteAction.fromWire` recunoaște acțiunile noi.
