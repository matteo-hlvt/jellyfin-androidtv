package app.crackflix.tv.ui.login

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.innerShadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.pressable
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixPalette
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.cssLinearGradient
import app.crackflix.tv.ui.theme.cssShadow
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik
import com.google.zxing.qrcode.encoder.ByteMatrix
import java.time.Duration

/**
 * The card that signs this TV in with another device. It shows the code to type and the QR code side by side, and
 * stays the same size whatever it shows.
 *
 * @param qrUrl address behind the QR code. The code takes the place of "{code}" in it, and while there is none its panel is empty.
 * @param usePassword opens the password dialog. Null when that is not offered.
 */
@Composable
internal fun QuickConnectCard(
	code: QuickConnectCode,
	qrUrl: String?,
	group: FocusGroup,
	modifier: Modifier = Modifier,
	usePassword: (() -> Unit)?,
	onRetry: () -> Unit,
) {
	val timeLeft = rememberTimeLeft((code as? QuickConnectCode.Ready)?.expiresAt)
	val hasExpired by remember(timeLeft) { derivedStateOf { timeLeft.value?.isZero == true } }
	// The next code may take a moment to arrive. Nobody should type the old one meanwhile.
	val shown = if (code is QuickConnectCode.Ready && hasExpired) QuickConnectCode.Renewing(code.value.length) else code

	val number = (shown as? QuickConnectCode.Ready)?.value
	val waitsForNumber = number == null && qrUrl != null && "{code}" in qrUrl
	val address = qrUrl?.replace("{code}", number.orEmpty()).takeUnless { waitsForNumber }
	val modules = rememberQrModules(address)
	val hasCode = shown is QuickConnectCode.Ready || shown is QuickConnectCode.Renewing || shown == QuickConnectCode.Loading
	val action: CardAction? = when {
		shown is QuickConnectCode.Failed -> CardAction(R.string.crackflix_login_action_retry, R.string.crackflix_login_retry, onRetry)
		shown == QuickConnectCode.Unavailable ->
			CardAction(R.string.crackflix_login_with_password, R.string.crackflix_login_use_password, usePassword)
		else -> null
	}?.takeIf { it.run != null }

	val focused by group.isFocused(CodeKey)
	val description = cardDescription(shown, address.takeIf { hasCode && modules != null }, usePassword != null)
	Box(
		modifier
			.size(840.px, 370.px)
			.focusItem(group, CodeKey)
			.pressable(role = Role.Button.takeIf { action != null }, label = action?.let { stringResource(it.label) }) { action?.run?.invoke() }
			.semantics {
				contentDescription = description
				liveRegion = LiveRegionMode.Polite
			}
			.focusRing(rememberFocusTransition(focused), RoundedCornerShape(26.px), 26.px)
			.loginCard(26)
			.clearAndSetSemantics {},
	) {
		when {
			hasCode -> CodeView(shown, timeLeft, hasQr = modules != null || waitsForNumber, modules, address)
			else -> OutcomeView(shown, usePassword != null, action)
		}
	}
}

/** Key of the card in its focus group. */
internal const val CodeKey = "code"

/** What select does on the card: [label] for TalkBack, [hint] on screen. */
private class CardAction(@StringRes val label: Int, @StringRes val hint: Int, val run: (() -> Unit)?)

@Composable
private fun cardDescription(code: QuickConnectCode, qrUrl: String?, offersPassword: Boolean): String {
	val parts = when {
		code is QuickConnectCode.Ready -> listOfNotNull(
			stringResource(R.string.crackflix_login_code_title),
			stringResource(R.string.crackflix_login_code_body, stringResource(R.string.crackflix_login_code_path)),
			// Spaces make TalkBack read the characters one by one instead of as one large number.
			stringResource(R.string.crackflix_login_code_description, code.value.toList().joinToString(" ")),
			qrUrl?.let { stringResource(R.string.crackflix_login_qr_description, readableAddress(it) ?: it) },
		)
		code is QuickConnectCode.Renewing -> listOf(stringResource(R.string.crackflix_login_code_renewing))
		code == QuickConnectCode.Loading ->
			listOf(stringResource(R.string.crackflix_login_code_title), stringResource(R.string.crackflix_login_code_loading))
		else -> outcomeOf(code, offersPassword).let { listOf(it.title, it.body) }
	}
	return parts.joinToString(". ") { it.trimEnd('.') }
}

/** The code in boxes, with the QR code beside it if there is one. */
@Composable
private fun CodeView(code: QuickConnectCode, timeLeft: State<Duration?>, hasQr: Boolean, modules: ByteMatrix?, address: String?) {
	val colors = CrackflixTheme.colors
	// Without a QR code there is nothing beside the text, so it moves to the middle.
	val alignment = if (hasQr) Alignment.Start else Alignment.CenterHorizontally
	Box(Modifier.fillMaxSize().padding(horizontal = 45.px, vertical = 41.px)) {
		Column(Modifier.align(if (hasQr) Alignment.TopStart else Alignment.TopCenter), horizontalAlignment = alignment) {
			CardHeading(stringResource(R.string.crackflix_login_code_title))
			val path = stringResource(R.string.crackflix_login_code_path)
			val body = stringResource(if (hasQr) R.string.crackflix_login_code_body_qr else R.string.crackflix_login_code_body, path)
			Text(
				buildAnnotatedString {
					append(body)
					val start = body.indexOf(path)
					addStyle(SpanStyle(color = colors.ink(.86f)), start, start + path.length)
				},
				BodyStyle,
				Modifier.width(400.px).height(48.px),
				color = colors.ink(.62f),
				maxLines = 2,
				align = if (hasQr) TextAlign.Start else TextAlign.Center,
			)
			CodeBoxes(
				(code as? QuickConnectCode.Ready)?.value,
				CodeBoxSize.Large,
				Modifier.padding(top = 26.px),
				length = when (code) {
					is QuickConnectCode.Ready -> code.value.length
					is QuickConnectCode.Renewing -> code.length
					else -> DefaultCodeLength
				},
			)
			when (code) {
				is QuickConnectCode.Ready -> CodeExpiry(timeLeft, code.lifetime, Modifier.padding(top = 22.px).width(420.px))
				is QuickConnectCode.Renewing -> CodeNote(stringResource(R.string.crackflix_login_code_renewing))
				else -> CodeNote(stringResource(R.string.crackflix_login_code_loading))
			}
		}
		if (hasQr) QrPanel(modules, address, Modifier.align(Alignment.TopEnd))
	}
}

@Composable
private fun CodeNote(text: String) {
	Text(text.uppercase(), mono(400, 13, 1, .08), Modifier.padding(top = 22.px), color = CrackflixTheme.colors.ink(.5f))
}

/** The QR code and where it leads. Empty while there is nothing to scan. */
@Composable
private fun QrPanel(modules: ByteMatrix?, url: String?, modifier: Modifier = Modifier) {
	val colors = CrackflixTheme.colors
	Column(modifier.width(PanelSize.px), horizontalAlignment = Alignment.CenterHorizontally) {
		SidePanel(PanelSize) {
			// The space around the code is part of what cameras look for.
			if (modules != null) QrCode(modules, (PanelSize * modules.width / (modules.width + QuietZone * 2f)).px)
		}
		if (modules == null || url == null) return@Column
		Text(
			stringResource(R.string.crackflix_login_qr_scan).uppercase(),
			mono(400, 11, 1, .18),
			Modifier.padding(top = 14.px),
			color = colors.ink(.5f),
		)
		val address = remember(url) { readableAddress(url)?.takeIf { it.length <= AddressLength } }
		if (address != null) {
			val size = if (address.length <= ShortAddressLength) 14 else 12
			Text(address, mono(400, size, 1), Modifier.padding(top = 10.px), color = colors.ink(.72f), maxLines = 1)
		}
	}
}

/** The square at the end of the card, including its hairline. */
private const val PanelSize = 238

/** Characters of the address that fit below the QR code, in the size of the design and in a smaller one. */
private const val ShortAddressLength = 28
private const val AddressLength = 32

/** What the card says when there is no code to show. */
private class Outcome(val title: String, val body: String, val icon: CrackflixIcon, val tone: ChipTone)

@Composable
private fun outcomeOf(code: QuickConnectCode, offersPassword: Boolean): Outcome = when (code) {
	is QuickConnectCode.SigningIn -> Outcome(
		code.userName?.let { stringResource(R.string.crackflix_login_approved_title_name, it) }
			?: stringResource(R.string.crackflix_login_approved_title),
		stringResource(R.string.crackflix_login_approved_body),
		CrackflixIcons.Check,
		ChipTone.Green,
	)
	is QuickConnectCode.Failed -> Outcome(
		stringResource(R.string.crackflix_login_failed_title),
		code.reason ?: stringResource(R.string.crackflix_login_failed_body),
		CrackflixIcons.CloudOff,
		ChipTone.Red,
	)
	else -> Outcome(
		stringResource(R.string.crackflix_login_unavailable_title),
		stringResource(
			if (offersPassword) R.string.crackflix_login_unavailable_body_password else R.string.crackflix_login_unavailable_body,
		),
		CrackflixIcons.Unplug,
		ChipTone.Amber,
	)
}

@Composable
private fun OutcomeView(code: QuickConnectCode, offersPassword: Boolean, action: CardAction?) {
	val colors = CrackflixTheme.colors
	val outcome = outcomeOf(code, offersPassword)
	val tint = colors.chip(outcome.tone)
	Box(Modifier.fillMaxSize().padding(horizontal = 45.px, vertical = 41.px)) {
		Column(Modifier.width(470.px)) {
			CardHeading(outcome.title)
			Text(outcome.body, BodyStyle, Modifier.width(420.px), color = colors.ink(.62f), maxLines = 4)
		}
		if (action != null) {
			Text(stringResource(action.hint), HintStyle, Modifier.align(Alignment.BottomStart), color = colors.ink(.86f))
		}
		SidePanel(PanelSize, Modifier.align(Alignment.TopEnd)) {
			Box(
				Modifier.size(112.px).background(tint.fill, CircleShape).border(1.px, tint.border, CircleShape),
				contentAlignment = Alignment.Center,
			) {
				Icon(outcome.icon, 48.px, tint = tint.text, strokeWidth = 1.8f)
			}
		}
	}
}

@Composable
private fun CardHeading(title: String) {
	CardChip(stringResource(R.string.crackflix_login_quick_connect), CrackflixIcons.Smartphone)
	Text(title, rubik(600, 34, 1.1, -.02), Modifier.padding(top = 20.px, bottom = 12.px))
}

/** The tinted square at the end of the card. [size] includes the hairline. */
@Composable
private fun SidePanel(size: Int, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(20.px)
	Box(
		modifier
			.size(size.px)
			.background(PanelGlow, shape)
			.border(1.px, CrackflixPalette.Cyan.copy(alpha = .28f), shape)
			.innerShadow(shape, cssShadow(y = 1, color = colors.lift(.08f))),
		contentAlignment = Alignment.Center,
		content = content,
	)
}

private val PanelGlow = cssLinearGradient(
	150f,
	0f to CrackflixPalette.Cyan.copy(alpha = .1f),
	1f to CrackflixPalette.Pink.copy(alpha = .07f),
)
private val BodyStyle = rubik(400, 16, 1.5)
private val HintStyle = rubik(500, 16)
