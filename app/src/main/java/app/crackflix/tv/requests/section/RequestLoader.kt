package app.crackflix.tv.requests.section

import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * Keeps a page of the request server up to date. It runs [load] when the page is shown for the first time, and again when the page comes
 * back after a while, after something was requested, or when something is missing. While something is on its way it runs [update] once a
 * minute for as long as the page is visible. At most one of them runs at a time. Use it on the main thread.
 *
 * @param changes something was requested or taken back.
 * @param isIncomplete whether a part of the page could not be loaded.
 * @param waiting whether the page shows something that will change by itself before long.
 * @param update brings what can change by itself up to date. It returns the same as [load].
 * @param load returns whether it worked. It must leave what is on screen in place, so a refresh never moves focus.
 */
internal class RequestLoader(
	private val scope: CoroutineScope,
	changes: Flow<Unit>,
	private val clock: Clock,
	private val isIncomplete: () -> Boolean = { false },
	private val waiting: Flow<Boolean> = flowOf(false),
	update: suspend () -> Boolean = { true },
	load: suspend () -> Boolean,
) {
	private val requests = Channel<Unit>(Channel.CONFLATED)
	private var isVisible = false
	private var isDirty = false
	private var needsAll = false
	private var loadedAt: Instant? = null
	private var updatedAt: Instant? = null
	private var following: Job? = null

	init {
		scope.launch {
			for (ignored in requests) {
				updatedAt = clock.instant()
				if (needsAll) {
					needsAll = false
					isDirty = false
					loadedAt = updatedAt
					if (!load()) isDirty = true
				} else if (!update()) {
					isDirty = true
				}
			}
		}
		scope.launch {
			changes.collect {
				isDirty = true
				if (isVisible) reload()
			}
		}
	}

	fun onShow() {
		if (isVisible) return
		isVisible = true
		if (isDirty || isIncomplete() || isOutdated()) reload()
		following = scope.launch { waiting.distinctUntilChanged().collectLatest { isWaiting -> if (isWaiting) follow() } }
	}

	fun onHide() {
		isVisible = false
		following?.cancel()
	}

	private suspend fun follow(): Nothing {
		while (true) {
			val age = updatedAt?.let { Duration.between(it, clock.instant()) } ?: MaxWait
			if (age < MaxWait) {
				delay((MaxWait - age).toMillis())
			} else {
				updatedAt = clock.instant()
				requests.trySend(Unit)
			}
		}
	}

	/** Loads again no matter how old the data is. */
	fun reload() {
		needsAll = true
		requests.trySend(Unit)
	}

	private fun isOutdated() = loadedAt.let { it == null || Duration.between(it, clock.instant()) >= MaxAge }

	private companion object {
		val MaxAge: Duration = Duration.ofMinutes(5)
		val MaxWait: Duration = Duration.ofMinutes(1)
	}
}
