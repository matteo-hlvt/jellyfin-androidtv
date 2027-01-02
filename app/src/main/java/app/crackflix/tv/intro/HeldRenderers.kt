package app.crackflix.tv.intro

import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.metadata.MetadataOutput
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.video.VideoRendererEventListener

/**
 * Makes the renderers of a player that must not show or play anything yet. The player loads as usual, but picture and sound do nothing as
 * long as [isHeld], so it buffers. Renderers only ask for a decoder or a sound output once they have something to do.
 */
@OptIn(UnstableApi::class)
internal class HeldRenderersFactory(
	private val factory: RenderersFactory,
	private val isHeld: () -> Boolean,
) : RenderersFactory {
	override fun createRenderers(
		eventHandler: Handler,
		videoRendererEventListener: VideoRendererEventListener,
		audioRendererEventListener: AudioRendererEventListener,
		textRendererOutput: TextOutput,
		metadataRendererOutput: MetadataOutput,
	): Array<Renderer> = factory
		.createRenderers(eventHandler, videoRendererEventListener, audioRendererEventListener, textRendererOutput, metadataRendererOutput)
		.map { if (it.trackType == C.TRACK_TYPE_VIDEO || it.trackType == C.TRACK_TYPE_AUDIO) HeldRenderer(it, isHeld) else it }
		.toTypedArray()
}

@OptIn(UnstableApi::class)
private class HeldRenderer(renderer: Renderer, private val isHeld: () -> Boolean) : ForwardingRenderer(renderer) {
	override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
		if (!isHeld()) super.render(positionUs, elapsedRealtimeUs)
	}

	override fun isReady() = !isHeld() && super.isReady()
}
