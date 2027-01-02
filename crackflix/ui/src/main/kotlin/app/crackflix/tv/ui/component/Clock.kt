package app.crackflix.tv.ui.component

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.theme.ClockRuleGradient
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.CrackflixType
import app.crackflix.tv.ui.theme.blurRadius
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A fixed time for previews and screenshots. Null follows the device clock. */
val LocalFixedTime = staticCompositionLocalOf<ZonedDateTime?> { null }

/** The current time, updated every minute and whenever the clock or time zone changes. */
@Composable
fun rememberCurrentTime(): ZonedDateTime {
	LocalFixedTime.current?.let { return it }

	val context = LocalContext.current
	var time by remember { mutableStateOf(ZonedDateTime.now()) }
	DisposableEffect(context) {
		val receiver = object : BroadcastReceiver() {
			override fun onReceive(context: Context, intent: Intent) {
				time = ZonedDateTime.now()
			}
		}
		val filter = IntentFilter().apply {
			addAction(Intent.ACTION_TIME_TICK)
			addAction(Intent.ACTION_TIME_CHANGED)
			addAction(Intent.ACTION_TIMEZONE_CHANGED)
		}
		// System broadcasts only, so the receiver does not need to be exported or protected.
		context.registerReceiver(receiver, filter)
		time = ZonedDateTime.now()
		onDispose { context.unregisterReceiver(receiver) }
	}
	return time
}

/** Day, date and time in the top right corner of every page. */
@Composable
fun BoxScope.Clock(modifier: Modifier = Modifier) {
	val time = rememberCurrentTime()
	val colors = CrackflixTheme.colors
	val locale = LocalLocale.current.platformLocale
	val spokenPattern = if (uses24Hours()) "EEEE d MMMM, HH:mm" else "EEEE d MMMM, h:mm a"
	val day = remember(time, locale) { DateTimeFormatter.ofPattern("EEE", locale).format(time).uppercase(locale) }
	val date = remember(time, locale) { DateTimeFormatter.ofPattern("d MMM", locale).format(time).uppercase(locale) }
	val spoken = remember(time, locale, spokenPattern) { DateTimeFormatter.ofPattern(spokenPattern, locale).format(time) }

	Row(
		modifier
			.align(Alignment.TopEnd)
			// Three pixels less than the margin: the negative tracking leaves that much room behind the last digit.
			.padding(top = 30.px, end = 53.px)
			.clearAndSetSemantics { contentDescription = spoken },
		horizontalArrangement = Arrangement.spacedBy(20.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(7.px)) {
			Text(day, mono(500, 12, 1, .24).withGroundHalo(), color = colors.ink(.86f))
			Text(date, mono(400, 12, 1, .18).withGroundHalo(), color = colors.ink(if (colors.isLight) .7f else .44f))
		}
		Box(Modifier.size(2.px, 46.px).alpha(.9f).background(ClockRuleGradient, RoundedCornerShape(2.px)))
		ClockTime(time)
	}
}

/** The time alone, as the player shows it. */
@Composable
fun ClockTime(time: ZonedDateTime, modifier: Modifier = Modifier, scale: Float = 1f) {
	val colors = CrackflixTheme.colors
	val hour = if (uses24Hours()) "%02d".format(Locale.ROOT, time.hour) else ((time.hour + 11) % 12 + 1).toString()
	val density = LocalDensity.current
	val shadow = remember(density, colors) {
		with(density) { Shadow(colors.ground(.55f), Offset(0f, 2.px.toPx()), blurRadius(26).px.toPx()) }
	}
	val style = CrackflixType.Clock.copy(
		fontSize = CrackflixType.Clock.fontSize * scale,
		lineHeight = CrackflixType.Clock.lineHeight * scale,
		fontFeatureSettings = "tnum",
		shadow = shadow,
	)
	// Hours come first in right-to-left languages too.
	CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
		Row(modifier) {
			Text(hour, style)
			Text(":", style, Modifier.padding(end = (1 * scale).px), color = colors.ink(.3f))
			Text("%02d".format(Locale.ROOT, time.minute), style)
		}
	}
}

@Composable
private fun uses24Hours(): Boolean = DateFormat.is24HourFormat(LocalContext.current) || LocalFixedTime.current != null
