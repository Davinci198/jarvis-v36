package com.jarvis.iptv.update

import com.jarvis.iptv.util.AppMessages
import java.io.File

data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sizeBytes: Long?,
    val sha256: String?,
    val notes: String?,
    val releaseUrl: String?,
)

interface AppUpdater {
    val currentVersionCode: Long
    val currentVersionName: String

    suspend fun checkForUpdate(): Result<UpdateInfo?>
    suspend fun downloadUpdate(info: UpdateInfo, onProgress: (Int) -> Unit): Result<File>
    fun canInstallPackages(): Boolean
    fun openInstallPermissionSettings()
    fun installUpdate(file: File, versionCode: Int): Result<Unit>
}

class UpdateException(message: String, cause: Throwable? = null) : Exception(message, cause)

class InstallPermissionRequiredException :
    Exception(AppMessages.t("Allow installing unknown apps for JARVIS.", "Permite instalarea aplicațiilor necunoscute pentru JARVIS."))
