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
import com.jarvis.iptv.data.omdb.EncryptedOmdbKeyStore
import com.jarvis.iptv.data.omdb.OmdbClient
import com.jarvis.iptv.data.omdb.OmdbKeyStore
import com.jarvis.iptv.data.omdb.OmdbRepository
import com.jarvis.iptv.data.profiles.ProfileManager
import com.jarvis.iptv.data.repository.SourceRepository
import com.jarvis.iptv.data.settings.SharedPrefsAppSettingsStore
import com.jarvis.iptv.data.settings.UserAgentConfig
import com.jarvis.iptv.data.storage.EncryptedSourceStorage
import com.jarvis.iptv.data.storage.KeystoreCrypto
import com.jarvis.iptv.data.storage.SharedPrefsKeyValueStore
import com.jarvis.iptv.data.storage.SourceStorage
import com.jarvis.iptv.data.subtitles.SubtitleCache
import com.jarvis.iptv.update.AndroidAppUpdater
import com.jarvis.iptv.update.AppUpdater
import com.jarvis.iptv.util.AppLocale
import com.jarvis.iptv.util.JarvisLog

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val http = HttpFetcher(userAgentProvider = { UserAgentConfig.requestUserAgent() })

    val profiles: ProfileManager = ProfileManager(SharedPrefsKeyValueStore(appContext))
    val storage: SourceStorage = EncryptedSourceStorage(
        crypto = KeystoreCrypto(),
        prefs = SharedPrefsKeyValueStore(appContext),
        filesDir = appContext.filesDir,
        profileScope = { profiles.storageScope() },
    )
    val m3u: M3uRemote = M3uClient(http)
    val xtream: XtreamRemote = XtreamClient(http)
    val stalker: StalkerRemote = StalkerClient(http)
    val repo: SourceRepository = SourceRepository(storage, m3u, xtream, stalker)
    val epg: EpgController = EpgController(
        remote = EpgClient(userAgentProvider = { UserAgentConfig.requestUserAgent() }),
        cache = EpgDiskCache(java.io.File(appContext.filesDir, "epg-cache.json")),
    )
    val updater: AppUpdater = AndroidAppUpdater(appContext)
    val settingsStore: SharedPrefsAppSettingsStore = SharedPrefsAppSettingsStore(
        context = appContext,
        profileScope = { profiles.storageScope() },
    )
    val subtitleCache: SubtitleCache = SubtitleCache(java.io.File(appContext.filesDir, "subtitles"))
    val omdbKeyStore: OmdbKeyStore = EncryptedOmdbKeyStore(
        crypto = KeystoreCrypto(),
        prefs = SharedPrefsKeyValueStore(appContext),
    )
    val omdb: OmdbRepository = OmdbRepository(
        remote = OmdbClient(http),
        keyStore = omdbKeyStore,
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
