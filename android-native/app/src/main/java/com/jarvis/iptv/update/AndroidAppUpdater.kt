package com.jarvis.iptv.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.jarvis.iptv.util.AppMessages
import com.jarvis.iptv.util.JarvisLog
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AndroidAppUpdater(
    context: Context,
    private val client: UpdateClient = UpdateClient(),
) : AppUpdater {
    private val appContext = context.applicationContext
    private val updatesDir = File(appContext.filesDir, "updates")

    override val currentVersionName: String
    override val currentVersionCode: Long

    init {
        val packageInfo = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
        currentVersionName = packageInfo.versionName.orEmpty()
        currentVersionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            packageInfo.versionCode.toLong()
        }
    }

    override suspend fun checkForUpdate(): Result<UpdateInfo?> =
        client.checkForUpdate(currentVersionCode)

    override suspend fun downloadUpdate(
        info: UpdateInfo,
        onProgress: (Int) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        updatesDir.mkdirs()
        val target = File(updatesDir, "jarvis-iptv-${info.versionCode}.apk")
        updatesDir.listFiles()?.forEach { file ->
            if (file.name != target.name && file.name != "${target.name}.tmp") {
                runCatching { file.delete() }
            }
        }
        client.downloadUpdate(info, target, onProgress)
    }

    override fun canInstallPackages(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            appContext.packageManager.canRequestPackageInstalls()

    override fun openInstallPermissionSettings() {
        val packageUri = Uri.parse("package:${appContext.packageName}")
        val candidates = listOf(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, packageUri),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri),
        )
        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                appContext.startActivity(intent)
                JarvisLog.i("UPDATE opened install permission settings")
                return
            } catch (error: Exception) {
                JarvisLog.w("UPDATE settings intent failed: ${intent.action}")
            }
        }
        JarvisLog.e("UPDATE no install permission settings activity")
    }

    override fun installUpdate(file: File, versionCode: Int): Result<Unit> = runCatching {
        if (!canInstallPackages()) throw InstallPermissionRequiredException()
        if (!file.exists() || file.length() <= 0L) {
            throw UpdateException(AppMessages.t("The update file does not exist.", "Fișierul actualizării nu există."))
        }
        val installer = appContext.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(
            PackageInstaller.SessionParams.MODE_FULL_INSTALL
        )
        params.setSize(file.length())
        val sessionId = installer.createSession(params)
        val session = installer.openSession(sessionId)
        try {
            session.openWrite("base.apk", 0, file.length()).use { output ->
                file.inputStream().use { input -> input.copyTo(output) }
                session.fsync(output)
            }
            val callback = Intent(appContext, UpdateInstallReceiver::class.java).apply {
                action = UpdateInstallReceiver.ACTION_INSTALL_STATUS
            }
            val mutableFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_MUTABLE
            } else {
                0
            }
            val pendingIntent = PendingIntent.getBroadcast(
                appContext,
                sessionId,
                callback,
                PendingIntent.FLAG_UPDATE_CURRENT or mutableFlag,
            )
            session.commit(pendingIntent.intentSender)
        } catch (error: Exception) {
            runCatching { installer.abandonSession(sessionId) }
            throw error
        } finally {
            runCatching { session.close() }
        }
        JarvisLog.i("UPDATE install session committed version=$versionCode")
    }
}
