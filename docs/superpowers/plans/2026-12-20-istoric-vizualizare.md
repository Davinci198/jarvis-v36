# Plan — istoric vizualizare (2026-12-20)

1. Model + logică pură: `WatchHistoryEntry` în `Models.kt`, `WatchHistory.record(...)` cu dedupe/move-to-front/limită 100; teste `WatchHistoryTest`.
2. Persistență: `PersistedData.history`, `SourceStorage.saveHistory`, `EncryptedSourceStorage` criptat (`jarvis.history.v1`); test round-trip criptat.
3. Repository + ViewModel: `SourceState.history`, `recordWatch(channel)` la `playChannel`, `clearHistory()`, hydrate; actualizare fake-uri din teste + teste repository/ViewModel.
4. UI: `JarvisTab.HISTORY`, chip `ISTORIC` în `CategoryPanel` + info, `HistoryScreen` + `formatHistoryTime`; integrare în `JarvisApp`.
5. Docs/versiune: README `44.0.0`, `versionCode 44`, notă în `shuricode-findings.md`.
6. CI: push pe `feat/picture-in-picture`, așteptat `Kotlin tests + APK` verde; descărcat APK 44 și instalat pe telefon + TV box; verificat pe TV box: tab ISTORIC în panou, intrare după redare, reluare din istoric, ștergere, persistență după restart.
7. Merge: `main` ← `feat/picture-in-picture` (`--no-ff`), push `main`, verificat CI + release GitHub `v44`, rulat Suricode pe `main` și consemnat rezultatul.
