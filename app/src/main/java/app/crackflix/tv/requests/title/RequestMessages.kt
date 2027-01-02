package app.crackflix.tv.requests.title

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import app.crackflix.tv.AppActions
import app.crackflix.tv.requests.RequestServer
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.receiveAsFlow
import org.koin.compose.koinInject

/**
 * How requests went, for whatever page is open by then. A message waits until there is one, and is dropped once somebody else is
 * signed in.
 */
internal class RequestMessages(private val server: RequestServer) {
	class Message(val generation: Long, val text: String, val isFailure: Boolean)

	private val channel = Channel<Message>(Channel.UNLIMITED)
	val messages: Flow<Message> = channel.receiveAsFlow().filter { it.generation == server.generation }

	/** @param generation of the login the message is meant for. */
	fun tell(generation: Long, text: String, isFailure: Boolean = false) {
		channel.trySend(Message(generation, text, isFailure))
	}
}

/** Shows what became of requests, on every page of the app. */
@Composable
internal fun RequestOutcomes(actions: AppActions) {
	val messages = koinInject<RequestMessages>()
	LaunchedEffect(messages, actions) {
		messages.messages.collect { if (it.isFailure) actions.fail(it.text) else actions.confirm(it.text) }
	}
}
