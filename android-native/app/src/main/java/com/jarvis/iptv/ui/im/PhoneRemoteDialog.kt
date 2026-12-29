package com.jarvis.iptv.ui.im

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

internal class PhoneRemoteWindowStack<T : Any> {
    private val views = mutableListOf<T>()

    @Synchronized
    fun register(view: T) {
        views.remove(view)
        views.add(view)
    }

    @Synchronized
    fun unregister(view: T) {
        views.remove(view)
    }

    @Synchronized
    fun top(): T? = views.lastOrNull()
}

internal object PhoneRemoteWindowRegistry {
    private val stack = PhoneRemoteWindowStack<View>()

    fun register(view: View) {
        stack.register(view)
    }

    fun unregister(view: View) {
        stack.unregister(view)
    }

    fun top(): View? = stack.top()
}

@Composable
internal fun PhoneRemoteDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = properties,
    ) {
        val view = LocalView.current
        DisposableEffect(view) {
            PhoneRemoteWindowRegistry.register(view)
            onDispose { PhoneRemoteWindowRegistry.unregister(view) }
        }
        content()
    }
}
