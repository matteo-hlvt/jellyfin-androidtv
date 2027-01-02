package org.jellyfin.androidtv.integration.dream.composable

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import app.crackflix.tv.screensaver.BounceMemory
import app.crackflix.tv.screensaver.BouncingBox
import app.crackflix.tv.screensaver.TitleLogoImage
import org.jellyfin.androidtv.integration.dream.model.DreamContent
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.composable.ZoomBox

@Composable
fun DreamContentLibraryShowcase(
	content: DreamContent.LibraryShowcase,
	bounceMemory: BounceMemory,
	obstacle: () -> Rect?,
) = Box(
	modifier = Modifier.fillMaxSize(),
) {
	ZoomBox(
		initialValue = 1f,
		targetValue = 1.1f,
		delayMillis = 1_000,
		durationMillis = 30_000,
	) {
		Image(
			bitmap = content.backdrop.asImageBitmap(),
			contentDescription = null,
			alignment = Alignment.Center,
			contentScale = ContentScale.Crop,
			modifier = Modifier.fillMaxSize()
		)

		// Image vignette
		DreamContentVignette()
	}

	// Overlay
	BouncingBox(bounceMemory, obstacle) {
		if (content.logo != null) {
			TitleLogoImage(content.logo, contentDescription = content.item.name)
		} else {
			BoxWithConstraints {
				Text(
					text = content.item.name.orEmpty(),
					style = TextStyle(
						color = Color.White,
						fontSize = 32.sp
					),
					// Leaves room to move
					modifier = Modifier.widthIn(max = maxWidth * 0.5f),
				)
			}
		}
	}
}
