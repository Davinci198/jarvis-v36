package com.jarvis.iptv

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.jarvis.iptv.ui.JarvisApp
import com.jarvis.iptv.ui.JarvisViewModel
import com.jarvis.iptv.ui.theme.JarvisColors
import com.jarvis.iptv.ui.theme.JarvisTheme
import com.jarvis.iptv.util.AppLocale
import com.jarvis.iptv.util.JarvisLog

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        JarvisLog.i("APP MainActivity onCreate")
        val app = application as JarvisApplication
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                if (modelClass.isAssignableFrom(JarvisViewModel::class.java)) {
                    return JarvisViewModel(
                        app.container.repo,
                        app.container.updater,
                        app.container.epg,
                    ) as T
                }
                throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
            }
        }
        val viewModel = ViewModelProvider(this, factory)[JarvisViewModel::class.java]

        setContent {
            JarvisTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = JarvisColors.bg,
                ) {
                    JarvisApp(viewModel)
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
