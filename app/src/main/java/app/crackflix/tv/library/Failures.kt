package app.crackflix.tv.library

import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.NoticeKind
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.api.client.exception.SecureConnectionException
import org.jellyfin.sdk.api.client.exception.TimeoutException
import java.io.IOException
import java.net.HttpURLConnection

/** Why something could not be loaded, as far as it changes what the user can do about it. */
enum class Failure {
	/** The server did not answer: no network, wrong network, or it is down. */
	Offline,

	/** The server no longer accepts the access token of this profile. */
	SignedOut,

	/** The item is gone, or this profile may not see it. */
	NotFound,

	/** The server answered with something unusable. */
	Server,
	;

	companion object {
		fun of(error: Throwable): Failure = when {
			error is TimeoutException || error is SecureConnectionException || error.isFromNetwork -> Offline
			error is InvalidStatusException -> when (error.status) {
				HttpURLConnection.HTTP_UNAUTHORIZED -> SignedOut
				HttpURLConnection.HTTP_NOT_FOUND -> NotFound
				HttpURLConnection.HTTP_BAD_GATEWAY, HttpURLConnection.HTTP_UNAVAILABLE, HttpURLConnection.HTTP_GATEWAY_TIMEOUT -> Offline
				else -> Server
			}

			else -> Server
		}
	}
}

/** Coroutines can wrap an exception in a copy of itself, so the cause may be further down. */
private val Throwable.isFromNetwork: Boolean get() = generateSequence(this) { it.cause }.any { it is IOException }

/** The full-page message for a failure. Its action is to try again, except after a sign-out, where it is to sign in. */
fun Strings.notice(failure: Failure): Notice = when (failure) {
	Failure.Offline -> Notice(
		NoticeKind.Offline,
		get(R.string.crackflix_offline_title),
		get(R.string.crackflix_offline_message),
		get(R.string.crackflix_retry),
	)

	Failure.SignedOut -> Notice(
		NoticeKind.Locked,
		get(R.string.crackflix_signed_out_title),
		get(R.string.crackflix_signed_out_message),
		get(R.string.crackflix_sign_in),
	)

	Failure.NotFound -> Notice(
		NoticeKind.Empty,
		get(R.string.crackflix_gone_title),
		get(R.string.crackflix_gone_message),
		get(R.string.crackflix_back),
	)

	Failure.Server -> Notice(
		NoticeKind.Error,
		get(R.string.crackflix_error_title),
		get(R.string.crackflix_error_message),
		get(R.string.crackflix_retry),
	)
}
