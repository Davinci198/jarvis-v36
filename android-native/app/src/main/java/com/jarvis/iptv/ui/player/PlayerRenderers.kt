package com.jarvis.iptv.ui.player

import android.content.Context
import android.os.Looper
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.text.TextOutput

/**
 * Shifts the playback position passed to the text renderer to apply a subtitle delay.
 * Media3 exposes no public subtitle delay API; wrapping the renderer keeps zero extra
 * buffering and works for both embedded and external text tracks.
 *
 * Positive delay (subtitle later): renderer time is reduced by the offset.
 */
class SubtitleOffsetTextRenderer(
    renderer: Renderer,
    private val offsetUsProvider: () -> Long,
) : ForwardingRenderer(renderer) {
    override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
        val offsetUs = offsetUsProvider()
        val adjusted = (positionUs - offsetUs).coerceAtLeast(0L)
        super.render(adjusted, elapsedRealtimeUs)
    }
}

class SubtitleOffsetRenderersFactory(
    context: Context,
    private val offsetUsProvider: () -> Long,
) : DefaultRenderersFactory(context) {
    init {
        setEnableDecoderFallback(true)
    }

    override fun buildTextRenderers(
        context: Context,
        output: TextOutput,
        outputLooper: Looper,
        extensionRendererMode: Int,
        out: ArrayList<Renderer>,
    ) {
        val start = out.size
        super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, out)
        for (index in start until out.size) {
            out[index] = SubtitleOffsetTextRenderer(out[index], offsetUsProvider)
        }
    }
}
