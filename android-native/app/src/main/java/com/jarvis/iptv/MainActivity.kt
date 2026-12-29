package com.jarvis.iptv

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.iptv.data.epg.EpgReminderScheduler
import com.jarvis.iptv.data.remote.PhoneRemoteAction
import com.jarvis.iptv.ui.JarvisViewModel
import com.jarvis.iptv.ui.im.ImApp
import com.jarvis.iptv.ui.im.ImColors
import com.jarvis.iptv.ui.im.ImTheme
import com.jarvis.iptv.ui.im.PhoneRemoteWindowRegistry
import com.jarvis.iptv.util.AppLocale
import com.jarvis.iptv.util.JarvisLog

class MainActivity : ComponentActivity() {
    private var attachedViewModel: JarvisViewModel? = null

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
        attachedViewModel = viewModel
        handleLaunchIntent(intent, viewModel)
        val audioManager = getSystemService(AudioManager::class.java)
        viewModel.setPhoneRemoteHandler { action ->
            runOnUiThread { handlePhoneRemoteAction(action, audioManager) }
        }
        viewModel.setPhoneRemoteTextHandler { text ->
            runOnUiThread { handlePhoneRemoteText(text) }
        }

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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val viewModel = attachedViewModel
        if (viewModel != null) {
            handleLaunchIntent(intent, viewModel)
        }
    }

    private fun handleLaunchIntent(intent: Intent?, viewModel: JarvisViewModel) {
        if (intent == null) return
        when (intent.action) {
            EpgReminderScheduler.ACTION_OPEN_REMINDER -> {
                val channelId = intent.getStringExtra(EpgReminderScheduler.EXTRA_CHANNEL_ID)
                val listId = intent.getStringExtra(EpgReminderScheduler.EXTRA_LIST_ID)
                if (!channelId.isNullOrBlank()) {
                    JarvisLog.i("APP open reminder channel id=$channelId list=${listId ?: "-"}")
                    viewModel.openReminderChannel(channelId, listId)
                }
            }

            Intent.ACTION_VIEW -> {
                val data = intent.dataString
                if (!data.isNullOrBlank()) {
                    JarvisLog.i("APP deep link received")
                    viewModel.openDeepLink(data)
                }
            }
        }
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
        attachedViewModel?.setPhoneRemoteHandler(null)
        attachedViewModel?.setPhoneRemoteTextHandler(null)
        attachedViewModel = null
        JarvisLog.i("APP MainActivity onDestroy")
        super.onDestroy()
    }

    private fun handlePhoneRemoteAction(action: PhoneRemoteAction, audioManager: AudioManager?) {
        when (action) {
            PhoneRemoteAction.HOME -> runCatching {
                startActivity(
                    Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_HOME)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }

            PhoneRemoteAction.VOLUME_UP -> audioManager?.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_RAISE,
                AudioManager.FLAG_SHOW_UI,
            )

            PhoneRemoteAction.VOLUME_DOWN -> audioManager?.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_LOWER,
                AudioManager.FLAG_SHOW_UI,
            )

            PhoneRemoteAction.MUTE -> audioManager?.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_TOGGLE_MUTE,
                0,
            )

            else -> {
                val keyCode = when (action) {
                    PhoneRemoteAction.UP -> KeyEvent.KEYCODE_DPAD_UP
                    PhoneRemoteAction.DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
                    PhoneRemoteAction.LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
                    PhoneRemoteAction.RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
                    PhoneRemoteAction.OK -> KeyEvent.KEYCODE_DPAD_CENTER
                    PhoneRemoteAction.BACK -> KeyEvent.KEYCODE_BACK
                    PhoneRemoteAction.MENU -> KeyEvent.KEYCODE_MENU
                    PhoneRemoteAction.INFO -> KeyEvent.KEYCODE_INFO
                    PhoneRemoteAction.GUIDE -> KeyEvent.KEYCODE_GUIDE
                    PhoneRemoteAction.PLAY_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                    PhoneRemoteAction.REWIND -> KeyEvent.KEYCODE_MEDIA_REWIND
                    PhoneRemoteAction.FORWARD -> KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
                    PhoneRemoteAction.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                    PhoneRemoteAction.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
                    PhoneRemoteAction.CHANNEL_UP -> KeyEvent.KEYCODE_CHANNEL_UP
                    PhoneRemoteAction.CHANNEL_DOWN -> KeyEvent.KEYCODE_CHANNEL_DOWN
                    PhoneRemoteAction.RED -> KeyEvent.KEYCODE_PROG_RED
                    PhoneRemoteAction.GREEN -> KeyEvent.KEYCODE_PROG_GREEN
                    PhoneRemoteAction.YELLOW -> KeyEvent.KEYCODE_PROG_YELLOW
                    PhoneRemoteAction.BLUE -> KeyEvent.KEYCODE_PROG_BLUE
                    PhoneRemoteAction.BOOKMARK -> KeyEvent.KEYCODE_BOOKMARK
                    PhoneRemoteAction.BACKSPACE -> KeyEvent.KEYCODE_DEL
                    else -> null
                }
                if (keyCode != null) {
                    dispatchPhoneRemoteKey(keyCode)
                }
            }
        }
    }

    private fun dispatchPhoneRemoteKey(keyCode: Int) {
        val down = KeyEvent(KeyEvent.ACTION_DOWN, keyCode)
        val up = KeyEvent(KeyEvent.ACTION_UP, keyCode)
        val dialogView = PhoneRemoteWindowRegistry.top()
        if (dialogView != null) {
            dialogView.rootView.dispatchKeyEvent(down)
            dialogView.rootView.dispatchKeyEvent(up)
        } else {
            dispatchKeyEvent(down)
            dispatchKeyEvent(up)
        }
    }

    private fun handlePhoneRemoteText(text: String) {
        if (text.isEmpty()) return
        val dialogView = PhoneRemoteWindowRegistry.top()
        val committed = runCatching {
            val target = dialogView ?: currentFocus ?: window.decorView.findFocus()
            target?.onCreateInputConnection(EditorInfo())?.commitText(text, 1) == true
        }.getOrDefault(false)
        if (committed) return
        val events = runCatching {
            KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(text.toCharArray())
        }.getOrNull() ?: return
        if (dialogView != null) {
            events.forEach { event -> dialogView.rootView.dispatchKeyEvent(event) }
        } else {
            events.forEach { event -> dispatchKeyEvent(event) }
        }
    }
}
