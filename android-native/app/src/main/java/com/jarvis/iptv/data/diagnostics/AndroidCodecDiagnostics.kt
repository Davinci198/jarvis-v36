package com.jarvis.iptv.data.diagnostics

import android.content.Context
import android.media.MediaCodecList

/** Thin Android query over MediaCodecList and the current display HDR capabilities. */
object AndroidCodecDiagnostics {
    fun query(context: Context): CodecReport {
        val mimes = mutableSetOf<String>()
        try {
            val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            for (info in codecList.codecInfos) {
                if (info.isEncoder) continue
                for (type in info.supportedTypes) {
                    mimes += type.lowercase()
                }
            }
        } catch (_: Exception) {
            // Keep the report partial when a device hides codec details.
        }
        val hdrTypes = runCatching { supportedHdrTypes(context) }.getOrDefault(emptySet())
        return CodecDiagnostics.summarize(mimes, mimes, hdrTypes)
    }

    private fun supportedHdrTypes(context: Context): Set<Int> {
        val display = context.display ?: return emptySet()
        return display.hdrCapabilities?.supportedHdrTypes?.toSet() ?: emptySet()
    }
}
