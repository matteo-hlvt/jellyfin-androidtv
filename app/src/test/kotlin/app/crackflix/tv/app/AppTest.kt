package app.crackflix.tv.app

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.startup.AppInitializer
import androidx.startup.InitializationProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import androidx.work.await
import app.crackflix.tv.config.Deployment
import app.crackflix.tv.intro.IntroVideo
import app.crackflix.tv.navigation.CrackflixFragment
import app.crackflix.tv.navigation.CrackflixNavigator
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.requests.EncryptedSessionStore
import app.crackflix.tv.requests.RequestNetwork
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.requests.sessionKeys
import app.crackflix.tv.seerr.LinkResult
import app.crackflix.tv.seerr.SeerrOrigin
import app.crackflix.tv.seerr.SessionStore
import app.crackflix.tv.seerr.fake.FakeAccount
import app.crackflix.tv.seerr.fake.FakeSeerr
import app.crackflix.tv.server.FakeJellyfin
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.network.ConnectivityChecker
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.serviceLoaderEnabled
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import org.jellyfin.androidtv.auth.model.AuthenticationStoreServer
import org.jellyfin.androidtv.auth.model.AuthenticationStoreUser
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.repository.SessionRepositoryState
import org.jellyfin.androidtv.auth.store.AuthenticationStore
import org.jellyfin.androidtv.ui.browsing.MainActivity
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.sdk.model.api.UserDto
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.koin.core.context.loadKoinModules
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLog
import java.io.File
import java.nio.ByteBuffer
import java.time.Duration
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.crypto.spec.SecretKeySpec

/**
 * Runs the real app against [FakeJellyfin]: its activities, navigation, dependency injection and network code. Only the television
 * around it is simulated.
 */
@RunWith(RobolectricTestRunner::class)
abstract class AppTest {
	@get:Rule
	val compose = createEmptyComposeRule()

	protected val jellyfin = FakeJellyfin()

	/** The request server that belongs to [jellyfin]. The app knows it once a test calls [setUpRequests]. */
	protected val seerr = FakeSeerr()
	protected val application: Application get() = ApplicationProvider.getApplicationContext()
	protected inline fun <reified T : Any> koin(): T = GlobalContext.get().get()

	/** What this build knows about its installation. Nothing by default. */
	protected var deployment = Deployment()

	/** Every time the intro began. It does not play, like on a television without a decoder for it, unless a test sets [hasIntro]. */
	protected val intros = mutableListOf<FakeIntroVideo>()
	protected var hasIntro = false

	/** Class of the last activity the app started. */
	protected val nextActivity: String? get() = shadowOf(application).peekNextStartedActivity()?.component?.className

	private var scenario: ActivityScenario<out Activity>? = null
	private val crashReporter = Thread.getDefaultUncaughtExceptionHandler()

	@Before
	fun startApp() {
		// The crash reporter of the app ends the process, and the reason would be lost with it.
		Thread.setDefaultUncaughtExceptionHandler { thread, error ->
			File("build/uncaught-exceptions.txt").appendText("${this::class.simpleName}, ${thread.name}: ${error.stackTraceToString()}\n")
			crashReporter?.uncaughtException(thread, error)
		}
		jellyfin.start()
		if (System.getenv("APP_LOG") != null) ShadowLog.stream = System.out
		shadowOf(application).grantPermissions(Manifest.permission.INTERNET, Manifest.permission.ACCESS_NETWORK_STATE)
		// Robolectric's native graphics set themselves up on first use and abort when several image decoders do that at once.
		Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(ByteBuffer.allocate(Int.SIZE_BYTES))
		Settings.Secure.putString(application.contentResolver, Settings.Secure.ANDROID_ID, "fixture-tv")
		// Android does this before the application starts, Robolectric leaves providers alone until somebody asks for them.
		val process = ProcessLifecycleOwner.get().lifecycleScope.coroutineContext.job
		val earlier = process.children.toSet()
		Robolectric.setupContentProvider(InitializationProvider::class.java)
		// This starts to restore the last session, which must not go on after a short test has taken the app apart.
		runBlocking { (process.children.toSet() - earlier).joinAll() }
		// Android's key store does not exist here, and every start of a television finds the same key.
		val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
		loadKoinModules(
			module {
				factory { deployment }
				factory<IntroVideo> { (context: Context) ->
					FakeIntroVideo(context).also {
						intros += it
						if (!hasIntro) it.fail()
					}
				}
				single { RequestNetwork(seerr) }
				// With a cache of its own, because the usual one is shared by everything that runs on this machine.
				single {
					val network = OkHttpNetworkFetcherFactory(
						callFactory = { OkHttpClient.Builder().addInterceptor(::pictureFrom).build() },
						connectivityChecker = { ConnectivityChecker.ONLINE },
					)
					ImageLoader.Builder(application)
						.serviceLoaderEnabled(false)
						.diskCache { DiskCache.Builder().directory(application.cacheDir.resolve("pictures")).build() }
						.components { add(network) }
						.build()
				}
				single<SessionStore> {
					val origin = SeerrOrigin.parse(RequestAddress)!!
					val profiles = get<AuthenticationStore>()
					EncryptedSessionStore(File(application.noBackupFilesDir, "requests"), { profiles.sessionKeys(origin) }) { key }
				}
			},
		)
	}

	/** Pictures of other sites come from [jellyfin] too, so that no test leaves the machine. */
	private fun pictureFrom(chain: Interceptor.Chain): Response {
		val url = chain.request().url
		if (url.toString().startsWith(jellyfin.url)) return chain.proceed(chain.request())
		val item = UUID(0, url.encodedPath.hashCode().toLong())
		return chain.proceed(chain.request().newBuilder().url("${jellyfin.url}/Items/$item/Images/Primary").build())
	}

	/** Lets this build have a request server, whose accounts are those of [jellyfin]. */
	protected fun setUpRequests() {
		deployment = deployment.copy(seerrUrl = RequestAddress, seerrServerId = jellyfin.serverId)
		jellyfin.acceptsCode = { code, user -> seerr.approveCode(code, user.id.toString()) }
		for ((id, user) in RequestAccounts.zip(listOf(jellyfin.userA, jellyfin.userB))) {
			seerr.setAccount(FakeAccount(id, user.id.toString().replace("-", ""), user.name!!))
		}
	}

	@After
	fun stopApp() {
		Thread.setDefaultUncaughtExceptionHandler(crashReporter)
		scenario?.close()
		// A job that ends later would find its database closed, which ends the process.
		runBlocking { WorkManager.getInstance(application).cancelAllWork().await() }
		jellyfin.close()
		stopKoin()
		// These exist once per process on a television, and all tests share one process.
		AppInitializer::class.java.clear("sInstance")
		Class.forName("androidx.work.impl.WorkManagerImpl").run {
			clear("sDefaultInstance")
			clear("sDelegatedInstance")
		}
		val sessions = Class.forName("androidx.media3.session.MediaSession").getDeclaredField("SESSION_ID_TO_SESSION_MAP")
		(sessions.apply { isAccessible = true }.get(null) as MutableMap<*, *>).clear()
	}

	private fun Class<*>.clear(field: String) = getDeclaredField(field).apply { isAccessible = true }.set(null, null)

	/** Signs [user] in without the sign-in screens and opens the main activity. */
	protected fun openApp(user: UserDto = jellyfin.userA) {
		store(user)
		signIn(user)
		// The last thing the start activity does before it opens the main one.
		koin<NavigationRepository>().reset(clearHistory = true)
		launch<MainActivity>()
	}

	/** Leaves [user] on this TV, as if they had signed in before. */
	protected fun store(user: UserDto) = koin<AuthenticationStore>().run {
		if (getServer(jellyfin.serverId) == null) {
			putServer(jellyfin.serverId, AuthenticationStoreServer(name = "Fixture", address = jellyfin.url, version = "10.11.11"))
		}
		putUser(jellyfin.serverId, user.id, AuthenticationStoreUser(name = user.name!!, accessToken = jellyfin.tokenOf(user)))
	}

	protected fun signIn(user: UserDto) = runBlocking {
		val sessions = koin<SessionRepository>()
		// The app restores its last session when the process starts.
		sessions.state.first { it == SessionRepositoryState.READY }
		check(sessions.switchCurrentSession(jellyfin.serverId, user.id)) { "Unable to sign in" }
	}

	protected inline fun <reified A : Activity> launch() = launch(Intent(application, A::class.java))

	protected fun launch(intent: Intent) {
		scenario?.close()
		scenario = ActivityScenario.launch(intent)
	}

	protected fun onActivity(block: (Activity) -> Unit) = scenario!!.onActivity { block(it) }

	/** Covers the app for a moment without stopping it, like the voice assistant does. */
	protected fun interrupt() {
		scenario!!.moveToState(Lifecycle.State.STARTED)
		scenario!!.moveToState(Lifecycle.State.RESUMED)
		settle()
	}

	/** Leaves the app for a moment, as HOME or an app that shows a trailer does, and comes back to it. */
	protected fun leaveAndReturn() {
		scenario!!.moveToState(Lifecycle.State.CREATED)
		// The main activity looks at the session in the background when it stops.
		Thread.sleep(300)
		idle()
		scenario!!.moveToState(Lifecycle.State.RESUMED)
		settle()
	}

	/** Connects whoever is signed in to the request server. */
	protected fun connectRequests() {
		val client = koin<RequestServer>().client!!
		runBlocking {
			client.connect()
			check(client.link(client.offerLink()!!) is LinkResult.Linked)
		}
	}

	/** Shows a page of the app on top of whatever is open. */
	protected fun openRoute(route: Route) =
		onActivity { koin<NavigationRepository>().navigate(CrackflixFragment.destination(route)) }

	/** Opens a page after the current one, as a press on a card does. */
	protected fun openInStack(route: Route) {
		onActivity { activity ->
			val fragment = (activity as FragmentActivity).supportFragmentManager.fragments.filterIsInstance<CrackflixFragment>().last()
			ViewModelProvider(fragment)[CrackflixNavigator::class.java].open(route)
		}
		settle(1_500)
	}

	/** Presses Select twice, [gap] milliseconds apart. */
	protected fun pressTwice(gap: Long) = repeat(2) {
		val now = SystemClock.uptimeMillis()
		send(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0))
		send(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0))
		settle(gap)
	}

	/** Presses a key on the remote. */
	protected fun press(vararg keys: Int) = keys.forEach { key ->
		tap(key)
		settle()
	}

	/** The same, but no time passes afterwards. */
	protected fun tap(key: Int) {
		send(KeyEvent(KeyEvent.ACTION_DOWN, key))
		send(KeyEvent(KeyEvent.ACTION_UP, key))
	}

	/** Holds a key on the remote until it has repeated [repeats] times. */
	protected fun hold(key: Int, repeats: Int = 20) {
		for (count in 0..repeats) send(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, key, count))
		send(KeyEvent(KeyEvent.ACTION_UP, key))
		settle()
	}

	/** Gives a key to the window on top, as Android does. Those of the original client may be dialogs. */
	protected fun send(event: KeyEvent) = onActivity { activity ->
		ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.dispatchKeyEvent(event) ?: activity.dispatchKeyEvent(event)
	}

	/** Types with the keys of a search page, starting from the letter A. */
	protected fun type(text: String) {
		var (row, column) = 0 to 0
		text.forEach { letter ->
			val index = letter - 'a'
			repeat(index / KeyColumns - row) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
			repeat(row - index / KeyColumns) { press(KeyEvent.KEYCODE_DPAD_UP) }
			repeat(index % KeyColumns - column) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
			repeat(column - index % KeyColumns) { press(KeyEvent.KEYCODE_DPAD_LEFT) }
			press(KeyEvent.KEYCODE_DPAD_CENTER)
			row = index / KeyColumns
			column = index % KeyColumns
		}
	}

	/** Holds a key on the remote for longer than a press takes, and does something [meanwhile]. */
	protected fun longPress(key: Int, meanwhile: () -> Unit = {}) {
		send(KeyEvent(KeyEvent.ACTION_DOWN, key))
		settle()
		meanwhile()
		send(KeyEvent(KeyEvent.ACTION_UP, key))
		settle()
	}

	/** Runs what waits for the main thread, in a test without a page on screen. */
	protected fun idle() = shadowOf(Looper.getMainLooper()).idle()

	/** Lets animations, delayed loads and focus requests finish. */
	protected fun settle(millis: Long = 600) {
		compose.waitForIdle()
		compose.mainClock.advanceTimeBy(millis)
		shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS)
		compose.waitForIdle()
	}

	/** Lets the television draw a frame every 16 ms during [block]. Otherwise it draws them all at once, and nothing can happen in between. */
	protected fun atScreenPace(block: () -> Unit) {
		val usualDelay = ShadowChoreographer.getFrameDelay()
		ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
		ShadowChoreographer.setPaused(true)
		block()
		ShadowChoreographer.setPaused(false)
		ShadowChoreographer.setFrameDelay(usualDelay)
		// The frame that is still due. Nothing would ever draw it otherwise.
		pass(16)
	}

	/** Lets [millis] go by [atScreenPace]. In steps shorter than a frame, because a layout that is due makes Robolectric skip to their end. */
	protected fun pass(millis: Long) = repeat((millis / TimeStep).toInt()) {
		shadowOf(Looper.getMainLooper()).idleFor(TimeStep, TimeUnit.MILLISECONDS)
	}

	/** Test tag of the focused control: "<group>:<key>". */
	protected val focused: String?
		get() = compose.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes().lastOrNull()
			?.config?.getOrNull(SemanticsProperties.TestTag)

	/** Gives up after [timeout], but on a busy computer not before the app has had [MinRounds] chances. */
	protected fun waitFor(what: String, timeout: Long = 10_000, condition: () -> Boolean) {
		val end = System.currentTimeMillis() + timeout
		var rounds = 0
		while (!condition()) {
			check(rounds++ < MinRounds || System.currentTimeMillis() < end) {
				"Timed out waiting for $what." + if (scenario != null) "\n${describe()}" else ""
			}
			Thread.sleep(20)
			// A background worker has no Compose root to wait for.
			if (scenario == null) pass(100) else settle(100)
		}
	}

	/** What the app is doing, for the message of a failed test. */
	private fun describe() = buildString {
		onActivity { appendLine("${it::class.simpleName}: ${(it as FragmentActivity).supportFragmentManager.fragments}") }
		appendLine("Focused: $focused")
		val texts = compose.onAllNodes(hasText("", substring = true)).fetchSemanticsNodes().flatMap { it.config[SemanticsProperties.Text] }
		appendLine("On screen: ${texts.take(40)}")
		append("Requests: ${jellyfin.requests.takeLast(20)}")
	}

	/** Waits for something that says [text], on screen or to a screen reader. */
	protected fun waitForText(text: String) = waitFor("\"$text\"") {
		compose.onAllNodes(hasText(text) or hasContentDescription(text)).fetchSemanticsNodes().isNotEmpty()
	}

	protected fun waitForFocus(tag: String) = waitFor("focus on $tag") { focused == tag }

	/** Gives the answer [tag] to a question, once it has focus and there was time to read it. An earlier press does not count. */
	protected fun answerWith(tag: String) {
		waitForFocus(tag)
		settle()
		press(KeyEvent.KEYCODE_DPAD_CENTER)
	}

	protected companion object {
		const val RequestAddress = "https://seerr.example.com"
		private const val TimeStep = 2L

		/** Numbers of the accounts of user A and B on the request server. */
		val RequestAccounts = listOf(21, 22)

		/** Each lets a tenth of a second go by in the app. */
		private const val MinRounds = 100

		/** Keys next to each other on a search page. */
		private const val KeyColumns = 6
	}

	/** Saves what is on screen to `build/screenshots/<name>.png`. */
	protected fun capture(name: String) {
		settle()
		val roots = compose.onAllNodes(isRoot())
		val image = roots[roots.fetchSemanticsNodes().lastIndex].captureToImage().asAndroidBitmap()
		val file = File("build/screenshots/$name.png")
		file.parentFile!!.mkdirs()
		file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
	}
}
