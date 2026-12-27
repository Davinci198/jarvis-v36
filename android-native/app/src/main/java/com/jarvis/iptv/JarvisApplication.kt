package com.jarvis.iptv

import android.app.Application
import android.content.Context
import com.jarvis.iptv.data.remote.HttpFetcher
import com.jarvis.iptv.data.remote.M3uClient
import com.jarvis.iptv.data.remote.M3uRemote
import com.jarvis.iptv.data.remote.StalkerClient
import com.jarvis.iptv.data.remote.StalkerRemote
import com.jarvis.iptv.data.remote.XtreamClient
import com.jarvis.iptv.data.remote.XtreamRemote
import com.jarvis.iptv.data.epg.EpgClient
import com.jarvis.iptv.data.epg.EpgController
import com.jarvis.iptv.data.epg.EpgDiskCache
import com.jarvis.iptv.data.repository.SourceRepository
import com.jarvis.iptv.data.settings.SharedPrefsAppSettingsStore
import com.jarvis.iptv.data.storage.EncryptedSourceStorage
import com.jarvis.iptv.data.storage.KeystoreCrypto
import com.jarvis.iptv.data.storage.SharedPrefsKeyValueStore
import com.jarvis.iptv.data.storage.SourceStorage
import com.jarvis.iptv.data.tmdb.EncryptedTmdbKeyStore
import com.jarvis.iptv.data.tmdb.TmdbClient
import com.jarvis.iptv.data.tmdb.TmdbKeyStore
import com.jarvis.iptv.data.tmdb.TmdbRepository
import com.jarvis.iptv.update.AndroidAppUpdater
import com.jarvis.iptv.update.AppUpdater
import com.jarvis.iptv.util.AppLocale
import com.jarvis.iptv.util.JarvisLog

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val http = HttpFetcher()

    val storage: SourceStorage = EncryptedSourceStorage(
        crypto = KeystoreCrypto(),
        prefs = SharedPrefsKeyValueStore(appContext),
        filesDir = appContext.filesDir,
    )
    val m3u: M3uRemote = M3uClient(http)
    val xtream: XtreamRemote = XtreamClient(http)
    val stalker: StalkerRemote = StalkerClient(http)
    val repo: SourceRepository = SourceRepository(storage, m3u, xtream, stalker)
    val epg: EpgController = EpgController(
        remote = EpgClient(),
        cache = EpgDiskCache(java.io.File(appContext.filesDir, "epg-cache.json")),
    )
    val updater: AppUpdater = AndroidAppUpdater(appContext)
    val settingsStore: SharedPrefsAppSettingsStore = SharedPrefsAppSettingsStore(appContext)
    val tmdbKeyStore: TmdbKeyStore = EncryptedTmdbKeyStore(
        crypto = KeystoreCrypto(),
        prefs = SharedPrefsKeyValueStore(appContext),
    )
    val tmdb: TmdbRepository = TmdbRepository(
        remote = TmdbClient(http),
        keyStore = tmdbKeyStore,
    )

    init {
        JarvisLog.i("APP container initialized")
    }
}

class JarvisApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        AppLocale.applyCurrent(this)
        JarvisLog.i("APP language=${AppLocale.currentLanguage(this)}")
    }
}
