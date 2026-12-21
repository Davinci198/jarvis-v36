package com.jarvis.iptv.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast
import com.jarvis.iptv.util.AppMessages
import com.jarvis.iptv.util.JarvisLog

class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(
            PackageInstaller.EXTRA_STATUS,
            PackageInstaller.STATUS_FAILURE,
        )
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        JarvisLog.i("UPDATE install status=$status")
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    val legacy = intent.getParcelableExtra(Intent.EXTRA_INTENT) as? Intent
                    legacy
                }
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(confirm) }
                        .onFailure { JarvisLog.e("UPDATE installer UI launch failed", it) }
                } else {
                    JarvisLog.e("UPDATE installer UI intent missing")
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                JarvisLog.i("UPDATE install success")
            }

            else -> {
                JarvisLog.e("UPDATE install failed status=$status message=${message ?: ""}")
                Toast.makeText(
                    context,
                    AppMessages.t(
                        "Installing the update failed: ${message ?: "code $status"}",
                        "Instalarea actualizării a eșuat: ${message ?: "cod $status"}",
                    ),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    companion object {
        const val ACTION_INSTALL_STATUS = "com.jarvis.iptv.action.UPDATE_INSTALL_STATUS"
    }
}
