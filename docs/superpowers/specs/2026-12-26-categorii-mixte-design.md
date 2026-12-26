# Design: Categorii mixte personalizate, dialog grupuri unificat și canale ascunse

Data: 2026-12-26
Status: aprobat de utilizator („perfect contiuna cu propunerea ta” + „si contiunua si cu asta”)

## 1. Scop

1. **Categorii mixte personalizate** — utilizatorul creează categorii proprii și adaugă în ele canale din oricare provider activ, ca să poată sări de la un canal al providerului 1 la un canal al providerului 2 fără să piardă lista mixtă.
2. **Stage 2 din designul multi-provider** — dialogul de grupuri unificat (taburi Live / Filme / Seriale, buton focusabil Administrează/Gata, D-pad stânga/dreapta, selecții per provider).
3. **Stage 3 din designul multi-provider** — meniu pe ținere lungă pe canal (favorite, ascundere, categorii), ecran „Canale ascunse” și filtrarea canalelor ascunse din toată navigarea.

## 2. Decizii aprobate prin votul agenților (12–1 pentru varianta A)

- **A: categorii mixte create manual**, nu listă automată „Toate” (B).
- La deschiderea unui canal dintr-o categorie, dacă aparține altui provider, **se comută providerul curent pe providerul canalului și apoi se redă** prin fluxul existent. Astfel EPG, favoritele, istoricul, reminderele și pozițiile rămân corecte pe providerul canalului.
- Identitatea unui canal într-o categorie este perechea **`(listId, channelId)`**, stocată criptat; nu se copiază `Channel` în categorie.
- Pe canal: **ținere lungă OK (TV D-pad)** sau **long-press (atingere telefon)** → meniu cu favorite / ascunde / categorii. Submeniul de categorii permite bifarea mai multor categorii sau crearea uneia noi direct cu canalul curent.
- Back din player revine în categoria mixtă; Back din categoria mixtă revine pe ecranul de unde a fost deschisă.

## 3. Model de date și stocare

`data/model/CustomCategories.kt`:

```kotlin
@Serializable data class ChannelRef(val listId: String, val channelId: String)
@Serializable data class CustomCategory(
    val id: String,
    val name: String,
    val entries: List<ChannelRef> = emptyList(),
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)
data class ResolvedCategoryEntry(
    val listId: String, val channelId: String, val channel: Channel?,
    val providerName: String, val providerActive: Boolean,
) {
    val key: String get() = "$listId|$channelId"
    val available: Boolean get() = channel != null && providerActive
}
data class ResolvedCustomCategory(val category: CustomCategory, val entries: List<ResolvedCategoryEntry>) {
    val id: String get() = category.id
    val name: String get() = category.name
}
data class PlaybackTarget(val listId: String?, val channel: Channel) {
    val key: String get() = "${listId.orEmpty()}|${channel.id}"
}
```

- Persistare criptată în `EncryptedSourceStorage` (cheie prefs `jarvis.customCategories.v1`, ca `savedLists`).
- `SourceStorage.saveCustomCategories` are implementare implicită goală pentru a nu rupe fake-urile existente din teste; storage-ul real o suprascrie.
- `PersistedData` și `SourceState` primesc `customCategories: List<CustomCategory> = emptyList()`.
- Backup: `BackupPayload` primește `customCategories`; `buildBackup` scrie `formatVersion = 3`; restore acceptă în continuare v1/v2 (categorii goale) și filtrează referințele către liste inexistente.
- La ștergerea unei liste se curăță referințele ei din toate categoriile (categoria rămâne). La dezactivare referințele rămân, dar apar indisponibile. La refresh referințele rămân; canalele dispărute sunt marcate indisponibile.

## 4. Repository

Metode noi (toate sub `sourceMutex` unde modifică starea):

- `createCategory(name, initialRef: ChannelRef? = null): Result<Unit>`
- `renameCategory(id, newName): Result<Unit>`
- `deleteCategory(id): Result<Unit>`
- `toggleCategoryMembership(categoryId, listId, channelId): Result<Boolean>`
- `removeFromCategory(categoryId, listId, channelId): Result<Unit>`
- `resolveCategories(): List<ResolvedCustomCategory>`

Validări nume: obligatoriu, max 60 caractere, unic case-insensitive între celelalte categorii. Mesaje prin `AppMessages` (EN/RO).

`resolveCategories()` folosește canalele curente pentru `currentListId` și un cache în memorie pentru fișierele celorlalți provideri; cache-ul este invalidat la refresh/save/delete/restore. Filtrul de canale ascunse se aplică aici: o intrare ascunsă în providerul ei nu apare în categorie (rămâne stocată și reapare la reactivare). O intrare cu canal lipsă sau provider dezactivat rămâne în listă cu `available = false`.

## 5. ViewModel și redare

`JarvisUiState`: `resolvedCategories: List<ResolvedCustomCategory>` + `activeListId: String?`.

ViewModel:

- la fiecare schimbare a `repo.state`, recalculează `resolvedCategories` (job anulabil, cache în repository);
- `suspend fun createCategory/renameCategory/deleteCategory(...)` cu toast la succes;
- `fun toggleChannelInCategory(categoryId, listId, channelId)` / `removeChannelFromCategory(...)`;
- `fun playTarget(target: PlaybackTarget)` — dacă `target.listId` diferă de providerul curent, comută providerul (`selectProvider`) și apoi setează `activeChannel` + `recordWatch`; altfel redă direct; serializează comutările cu un `Mutex`;
- `fun playCategoryEntry(entry, onStarted)` — verifică disponibilitatea, comută providerul dacă e nevoie, redă canalul și abia apoi cheamă `onStarted` (ca să nu se deschidă playerul pe canalul vechi);
- `fun withProvider(listId, onReady)` — pentru VOD/serial din categorii: comută providerul înainte de a deschide ecranul de detalii (pentru favorite/serial/episoade corecte).

Player:

- `PlayerScreen` primește `zapTargets: List<PlaybackTarget>` și `scopeCategoryId: String?`.
- Toate salturile din player (canal, istoric, episoade, arhivă, cifre, prev/next, picker) folosesc `PlaybackTarget` și `viewModel.playTarget`; `previousTarget` păstrează providerul.
- În scop de categorie, picker-ul arată canalele categoriei, fără filtrare pe grupuri de provider; cheile LazyColumn folosesc index + id ca să nu cadă la ID-uri identice între provideri.
- `ImApp` construiește `zapTargets` din categoria selectată când ruta este `CATEGORY`, altfel din `PlayerChannels.forPlayer` pe providerul curent (cu filtrarea canalelor ascunse).

## 6. UI

### 6.1 Dialog grupuri unificat (Stage 2 + Categorii)

`ImGroupsDialog` primește `initialKind`, toate grupurile/hidden pe tipuri, `activeSelection: GroupSelection`, `categories`, `hiddenChannelIds`, callbacks. Are:

- header cu titlu + pastilă focusabilă `Administrează` / `Gata`;
- taburi Live / Filme / Seriale;
- zonă de focus `HEADER` / `TABS` / `LIST` cu D-pad: sus/jos în listă, dreapta din listă → header, stânga din header → listă, stânga/dreapta pe taburi schimbă tabul, centru pe tab confirmă și intră în listă, jos din taburi → listă, Back iese din manage sau închide;
- în mod selectare: `Administrează`, secțiunea `Categorii` (rândurile categoriilor cu nume + număr, apoi `Categorie nouă…`), apoi `Toate` + grupurile vizibile ale tabului;
- în mod administrare: `Gata` (primul rând), toate grupurile tabului cu toggle ascuns/visibil, `Ascunde toate`, `Arată toate`;
- selecția unui grup actualizează selecția providerului curent pentru tipul respectiv și navighează pe ruta potrivită; categoria deschide ecranul categoriei.

### 6.2 Ecran categorie și dialoguri de administrare

- Rută nouă `ImRoute.CATEGORY`; `ImCategoryScreen` afișează intrarea mixtă cu logo, nume, badge provider, tip; intrările indisponibile sunt gri cu text `Canal indisponibil` / `Provider dezactivat`.
- D-pad sus/jos pe intrări, centru deschide/redă; sus de pe prima intrare → pastila `Gestionează`; centru pe `Gestionează` deschide dialogul de administrare; long-press/OK lung pe intrare deschide meniul canalului cu `Scoate din această categorie` + `Categorii…`.
- `ImCategoryManageDialog`: listă categorii + `Creează categorie…`; pe o categorie → `Redenumește`, `Șterge categoria` (cu confirmare), `Înapoi`.
- `ImCategoryNameDialog`: câmp text + Salvează/Anulează, folosit pentru creare (opțional cu o referință inițială) și redenumire.
- `ImApp` ține starea dialogurilor și ruta de întoarcere pentru `CATEGORY`.

### 6.3 Meniu canal pe ținere lungă + canale ascunse (Stage 3)

- `ImChannelMenuDialog` global în `ImApp`, deschis din Live/Browse/Categorie:
  - stadiul `MENU`: favorite (doar din listele providerului curent), `Ascunde canalul` (doar provider curent), `Categorii…`; în categoria mixtă: `Scoate din această categorie`, `Categorii…`;
  - stadiul `CATEGORII`: `Categorie nouă…`, categoriile cu bifă pentru `(listId, channelId)`, `Înapoi`.
- `ImCenterHold` detectează ținerea lungă pentru D-pad (550 ms, consumă evenimentele ca să nu pornească redarea); pe touch se folosește `detectTapGestures(onLongPress)`.
- Ecran nou `ImRoute.HIDDEN` + intrare în meniul lateral `Canale ascunse`: buton `Reactivează toate` (clear set inclusiv ID-uri dormite) + rândurile canalelor ascunse ale providerului curent cu `Reactivează`; D-pad sus/jos/centru + atingere.
- Filtrarea `hiddenChannelIds` (și a serialelor părinte ascunse prin `seriesId`) se aplică în: Live, Browse/Favorite, Search, Guide, Istoric (inclusiv filtrare intrări), poziții de reluare, picker player / zap, liste de episoade din player, `PlayerChannels`, `ChannelHistory`. Se păstrează o funcție pură `ChannelVisibility` testată.

### 6.4 Navigare

- `ImRoute` primește `CATEGORY` și `HIDDEN`.
- Meniul lateral primește intrarea `Canale ascunse` (pictogramă existentă `ic_star_outline_im` sau `ic_history`, fără asset nou).
- Back: detaliu → categorie; categorie → ruta de origine; player → categorie; ascunse → Live (ca restul rutelor).

## 7. Testare

- Pure: `CustomCategory` validation/helpers, `ChannelVisibility` (canal ascuns, episod al serialului ascuns, istoric), `PlaybackTarget`, dialog row builder pentru grupuri/categorii (dacă e extras).
- Repository: CRUD categorii, validări nume, toggle membership fără duplicate, rezolvare cu provider activ/inactiv/șters/canal lipsă, canal ascuns exclus din rezolvare, curățare la ștergere provider, backup v3 roundtrip + restore v1/v2 păstrează compatibilitatea, cache invalidare.
- ViewModel: categorii rezolvate în UI, playCategoryEntry comută providerul și pornește canalul, cu provider inactiv nu pornește, withProvider, playTarget cross-provider, toggle membership.
- PlayerChannels: filtrare canale ascunse inclusiv episoade cu părinte ascuns.
- Toate testele existente rămân verzi; validarea se face exclusiv în GitHub CI.

## 8. Riscuri și limite

- ID-uri identice între provideri: rezolvate prin `(listId, channelId)` pentru stocare/UI și `PlaybackTarget` în player.
- Comutarea providerului la redare poate întârzia puțin (decriptare); butonul/focus-ul rămâne stabil, iar eroarea este afișată ca toast fără a porni canalul vechi.
- Seriile din categorii se deschid pe ecranul de detalii după comutarea providerului (episoadele se încarcă din providerul corect).
- Fără căutare globală între provideri, fără reordonare manuală a categoriilor în această etapă.
- Subtitrările românești și Dolby rămân în planul/PR-ul următor (Stage 4–5).
