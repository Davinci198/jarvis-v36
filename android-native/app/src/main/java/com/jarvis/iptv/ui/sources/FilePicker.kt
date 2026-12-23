package com.jarvis.iptv.ui.sources

import android.content.Context
import android.net.Uri
import com.jarvis.iptv.util.AppMessages
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_M3U_BYTES = 25L * 1024L * 1024L
private const val MAX_BACKUP_BYTES = 64L * 1024L * 1024L

suspend fun readBytesUri(context: Context, uri: Uri, maxBytes: Long = MAX_BACKUP_BYTES): ByteArray =
    withContext(Dispatchers.IO) {
        val input = try {
            context.contentResolver.openInputStream(uri)
        } catch (error: SecurityException) {
            throw IOException(
                AppMessages.t(
                    "You do not have permission to read the selected file.",
                    "Nu am permisiunea de a citi fișierul selectat.",
                ),
                error,
            )
        } catch (error: IOException) {
            throw IOException(
                AppMessages.t(
                    "The selected file cannot be opened.",
                    "Fișierul selectat nu poate fi deschis.",
                ),
                error,
            )
        } ?: throw IOException(
            AppMessages.t(
                "The selected file cannot be opened.",
                "Fișierul selectat nu poate fi deschis.",
            ),
        )
        input.use { stream ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                if (read == 0) continue
                total += read
                if (total > maxBytes) {
                    throw IllegalArgumentException(
                        AppMessages.t(
                            "The selected file is too large.",
                            "Fișierul selectat este prea mare.",
                        ),
                    )
                }
                output.write(buffer, 0, read)
            }
            output.toByteArray()
        }
    }

suspend fun writeBytesUri(context: Context, uri: Uri, bytes: ByteArray) = withContext(Dispatchers.IO) {
    val output = try {
        context.contentResolver.openOutputStream(uri, "wt")
    } catch (error: SecurityException) {
        throw IOException(
            AppMessages.t(
                "You do not have permission to write the selected file.",
                "Nu am permisiunea de a scrie fișierul selectat.",
            ),
            error,
        )
    } ?: throw IOException(
        AppMessages.t(
            "The selected file cannot be written.",
            "Fișierul selectat nu poate fi scris.",
        ),
    )
    output.use { it.write(bytes) }
}

/**
 * Reads a local M3U playlist selected through SAF as UTF-8 text.
 *
 * @throws IllegalArgumentException when the file exceeds the 25 MB limit.
 * @throws IOException when the URI cannot be opened or read.
 */
suspend fun readM3uUri(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    val input = try {
        context.contentResolver.openInputStream(uri)
    } catch (error: SecurityException) {
        throw IOException(
            AppMessages.t(
                "You do not have permission to read the selected file.",
                "Nu am permisiunea de a citi fișierul selectat.",
            ),
            error,
        )
    } catch (error: IOException) {
        throw IOException(
            AppMessages.t(
                "The selected file cannot be opened.",
                "Fișierul selectat nu poate fi deschis.",
            ),
            error,
        )
    } ?: throw IOException(
        AppMessages.t(
            "The selected file cannot be opened.",
            "Fișierul selectat nu poate fi deschis.",
        ),
    )

    input.use { stream ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            if (read == 0) continue
            total += read
            if (total > MAX_M3U_BYTES) {
                throw IllegalArgumentException(
                    AppMessages.t(
                        "The M3U file exceeds the 25 MB limit.",
                        "Fișierul M3U depășește limita de 25 MB.",
                    ),
                )
            }
            output.write(buffer, 0, read)
        }
        String(output.toByteArray(), Charsets.UTF_8).removePrefix("\uFEFF")
    }
}
