package com.jarvis.iptv

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.iptv.ui.JarvisViewModel
import com.jarvis.iptv.ui.im.ImApp
import com.jarvis.iptv.ui.im.ImColors
import com.jarvis.iptv.ui.im.ImTheme
import com.jarvis.iptv.util.AppLocale
import com.jarvis.iptv.util.JarvisLog

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        JarvisLog.i("APP MainActivity onCreate")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            runCatching {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
            }
        }
        val app = application as JarvisApplication
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                if (modelClass.isAssignableFrom(JarvisViewModel::class.java)) {
                    return JarvisViewModel(
                        app.container.repo,
                        app.container.updater,
                        app.container.epg,
                        app.container.settingsStore,
                        app.container.omdb,
                        app.container.subtitleCache,
                        app.container.profiles,
                    ) as T
                }
                throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
            }
        }
        val viewModel = ViewModelProvider(this, factory)[JarvisViewModel::class.java]

        setContent {
            val ui by viewModel.ui.collectAsStateWithLifecycle()
            ImTheme(accent = ui.settings.accentColor) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = ImColors.Bg,
                ) {
                    ImApp(viewModel)
                }
            }
        }
        JarvisLog.i("APP MainActivity content set")
    }

    override fun onStart() {
        super.onStart()
        JarvisLog.i("APP MainActivity onStart")
    }

    override fun onStop() {
        JarvisLog.i("APP MainActivity onStop")
        super.onStop()
    }

    override fun onDestroy() {
        JarvisLog.i("APP MainActivity onDestroy")
        super.onDestroy()
    }
}
