package app.crackflix.tv.app

import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.onAllNodesWithText
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import app.crackflix.tv.config.Deployment
import app.crackflix.tv.id
import app.crackflix.tv.intro.Intro
import app.crackflix.tv.settings.SettingsViewModel
import app.crackflix.tv.ui.settings.SettingsSectionId
import app.crackflix.tv.ui.settings.UpdateAction
import app.crackflix.tv.ui.settings.UpdateBlock
import app.crackflix.tv.ui.settings.UpdateStatus
import app.crackflix.tv.update.Release
import app.crackflix.tv.update.UpdateCheckWorker
import app.crackflix.tv.update.UpdateInstaller
import app.crackflix.tv.update.UpdatePreferences
import app.crackflix.tv.update.UpdateProblem
import app.crackflix.tv.update.UpdateRepository
import app.crackflix.tv.update.UpdateState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.Json
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import okio.ByteString.Companion.toByteString
import org.jellyfin.androidtv.BuildConfig
import org.jellyfin.androidtv.ui.startup.StartupActivity
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.koin.core.context.loadKoinModules
import org.koin.dsl.module
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class UpdateFlowTest : AppTest() {
	private val apk = ByteArray(300_000) { (it % 251).toByte() }
	private val newer = Release(
		versionCode = BuildConfig.VERSION_CODE + 100,
		versionName = "9.8.7",
		applicationId = BuildConfig.APPLICATION_ID,
		size = apk.size.toLong(),
		sha256 = apk.toByteString().sha256().hex(),
		published = "2026-12-31",
		changes = listOf(Release.Change("Something is new"), Release.Change("Something works again", "fix")),
	)

	/** What the server says is the newest version. Null makes it fail. */
	private var published: Release? = newer
	private var body = apk
	private var beforeAnswer: () -> Unit = {}
	private val asked = mutableListOf<String>()
	private val server = MockWebServer().apply {
		dispatcher = object : Dispatcher() {
			override fun dispatch(request: RecordedRequest): MockResponse {
				beforeAnswer()
				synchronized(asked) { asked += request.url.encodedPath }
				return when {
					published == null -> MockResponse(code = 502)
					request.url.encodedPath == "/apk.json" -> MockResponse(body = Json.encodeToString(published))
					else -> MockResponse.Builder().body(Buffer().write(body)).build()
				}
			}
		}
	}
	private val installs = mutableListOf<ByteArray>()
	private var answer = CompletableDeferred<UpdateInstaller.Outcome>()

	private val updates get() = koin<UpdateRepository>()
	private val folder get() = File(application.noBackupFilesDir, "updates")

	@Before
	fun startServer() {
		server.start()
		deployment = Deployment(updateUrl = server.url("/apk").toString())
		loadKoinModules(
			module {
				single<UpdateInstaller> {
					object : UpdateInstaller {
						override suspend fun install(apk: File, release: Release): UpdateInstaller.Outcome {
							installs += apk.readBytes()
							return answer.await()
						}
					}
				}
			},
		)
	}

	@After
	fun stopServer() = server.close()

	private inline fun <reified T : UpdateState> waitForState(): T {
		waitFor(T::class.simpleName!!) { updates.state.value is T }
		return updates.state.value as T
	}

	private fun SettingsViewModel.pane() = state.value.sections.single { it.id == SettingsSectionId.Update }
	private fun SettingsViewModel.status() = (pane().pane.header as UpdateBlock).status

	private fun openSettings() = koin<SettingsViewModel>().also { it.onShow() }

	private fun signInAsA() {
		store(jellyfin.userA)
		signIn(jellyfin.userA)
	}

	private fun holdUpdateWhile(block: () -> Unit) {
		val start = CountDownLatch(1)
		beforeAnswer = { start.await() }
		try {
			block()
		} finally {
			start.countDown()
		}
	}

	@Test
	fun aNewVersionArrivesByItselfAndWaitsForTheUser() {
		openApp()
		waitForFocus("update-notice:later")
		waitForText("CRACKFLIX 9.8.7")
		capture("app-update-ready")
		assertEquals(UpdateState.Ready(newer), updates.state.value)
		assertTrue("Nobody asked for it", installs.isEmpty())

		val page = openSettings()
		waitFor("the page") { page.status() is UpdateStatus.Ready }
		assertEquals(1, page.pane().badge)
		press(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		waitFor("the installer") { installs.size == 1 }
		assertArrayEquals(apk, installs.single())
		assertTrue(page.status() is UpdateStatus.Installing)

		// Turned down in the dialog of Android
		answer.complete(UpdateInstaller.Outcome.Cancelled)
		waitForState<UpdateState.Ready>()
		assertFalse(updates.shouldPrompt(newer))
	}

	@Test
	fun theMessageWaitsForTheIntro() {
		val message = "CRACKFLIX 9.8.7"
		holdUpdateWhile {
			hasIntro = true
			openApp()
			onActivity { koin<Intro>().playAtStart(it as ComponentActivity) }
			intros.single().showPicture()
		}
		waitForState<UpdateState.Ready>()
		settle(3_000)
		assertTrue(compose.onAllNodesWithText(message).fetchSemanticsNodes().isEmpty())

		intros.single().finish()
		waitForText(message)
	}

	@Test
	fun backDefersOnlyThisVersionAndRestoresFocus() {
		jellyfin.resume = listOf(id(1001))
		holdUpdateWhile {
			openApp()
			waitForFocus("row-resume:${id(1001)}")
		}
		waitForFocus("update-notice:later")
		press(KEYCODE_BACK)
		waitForFocus("row-resume:${id(1001)}")
		assertFalse(updates.shouldPrompt(newer))
		assertTrue(updates.shouldPrompt(newer.copy(versionCode = newer.versionCode + 1)))
		interrupt()
		settle()
		assertEquals("row-resume:${id(1001)}", focused)
		koin<UpdatePreferences>()[UpdatePreferences.deferredAt] = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(6)
		interrupt()
		waitForFocus("update-notice:later")
		press(KEYCODE_DPAD_CENTER)
		assertFalse(updates.shouldPrompt(newer))
		assertTrue(installs.isEmpty())
	}

	@Test
	fun viewUpdateOpensTheCombinedPageWithoutDownloading() {
		koin<UpdatePreferences>()[UpdatePreferences.automatic] = false
		holdUpdateWhile {
			openApp()
			waitFor("the first card") { focused?.startsWith("row-") == true }
			press(KEYCODE_BACK)
			waitForFocus("rail:Home")
		}
		waitForFocus("update-notice:later")
		capture("app-update-available")
		press(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		waitForFocus("sections:Update")
		waitForText("Open-source licences")
		waitForText("Something is new")
		assertEquals(listOf("/apk.json"), asked)
		press(KEYCODE_DPAD_RIGHT)
		waitForFocus("pane:update")
		capture("app-settings-update-available")
		press(KEYCODE_DPAD_CENTER)
		waitFor("the installer") { installs.size == 1 }
		answer.complete(UpdateInstaller.Outcome.Installed)
		waitForState<UpdateState.UpToDate>()
	}

	@Test
	fun startupSchedulesOnlyOneConnectedCheckAndManualBuildsRemoveIt() {
		val work = WorkManager.getInstance(application)
		fun scheduled() = work.getWorkInfosForUniqueWork(UpdateCheckWorker.Name).get().filterNot { it.state.isFinished }
		launch<StartupActivity>()
		val check = scheduled().single()
		assertEquals(NetworkType.CONNECTED, check.constraints.requiredNetworkType)
		assertEquals(TimeUnit.HOURS.toMillis(6), check.periodicityInfo?.repeatIntervalMillis)
		assertEquals(TimeUnit.HOURS.toMillis(6), check.initialDelayMillis)
		UpdateCheckWorker.schedule(work, enabled = true)
		assertEquals(check.id, scheduled().single().id)
		UpdateCheckWorker.schedule(work, enabled = false)
		assertTrue(scheduled().isEmpty())
	}

	@Test
	fun aWorkerDownloadsWithoutAPageAndHonorsRecentChecks() {
		val work = WorkManager.getInstance(application)
		fun runWorker() {
			val task = OneTimeWorkRequestBuilder<UpdateCheckWorker>().build()
			work.enqueue(task)
			waitFor("the scheduled check") { work.getWorkInfoById(task.id).get()?.state == WorkInfo.State.SUCCEEDED }
		}
		runWorker()
		assertEquals(UpdateState.Ready(newer), updates.state.value)
		runWorker()
		assertEquals(listOf("/apk.json", "/apk"), asked)
		// WorkManager's timer started slightly before the startup check finished.
		koin<UpdatePreferences>()[UpdatePreferences.checked] = System.currentTimeMillis() - TimeUnit.MINUTES.toMillis(359)
		runWorker()
		assertEquals(listOf("/apk.json", "/apk", "/apk.json"), asked)
		assertTrue(installs.isEmpty())
		openApp()
		waitForFocus("update-notice:later")
		assertEquals(3, asked.size)
	}

	@Test
	fun withoutAutomaticDownloadsNothingHappensUntilTheUserSaysSo() {
		signInAsA()
		koin<UpdatePreferences>()[UpdatePreferences.automatic] = false
		val page = openSettings()
		waitForState<UpdateState.Available>()
		waitFor("the page") { page.status() is UpdateStatus.Available }
		assertEquals(listOf("/apk.json"), asked)

		// One press downloads and installs
		page.onUpdate(UpdateAction.Download)
		waitFor("the installer") { installs.size == 1 }
	}

	@Test
	fun aSkippedVersionStaysQuiet() {
		signInAsA()
		koin<UpdatePreferences>()[UpdatePreferences.automatic] = false
		val page = openSettings()
		waitFor("the page") { page.status() is UpdateStatus.Available }
		page.onUpdate(UpdateAction.Skip)
		koin<UpdatePreferences>()[UpdatePreferences.automatic] = true
		updates.check()
		waitFor("the second look") { asked.size == 2 && updates.state.value is UpdateState.Available }
		assertNull(page.pane().badge)
		assertFalse(updates.shouldPrompt(newer))
		assertFalse("/apk" in asked)
	}

	@Test
	fun aDamagedDownloadIsNeverKept() {
		body = apk.copyOf().also { it[1000] = 0x7f }
		updates.check()
		assertEquals(UpdateProblem.Damaged, waitForState<UpdateState.Failed>().problem)
		assertTrue(folder.listFiles().orEmpty().isEmpty())

		body = apk
		updates.check()
		waitForState<UpdateState.Ready>()
	}

	@Test
	fun anInstalledVersionLeavesNothingBehind() {
		folder.mkdirs()
		File(folder, "1.apk").writeBytes(apk)
		published = newer.copy(versionCode = BuildConfig.VERSION_CODE)
		updates.check()
		waitForState<UpdateState.UpToDate>()
		assertTrue(folder.listFiles().orEmpty().isEmpty())
	}

	@Test
	fun aFinishedDownloadSurvivesAServerThatIsAway() {
		updates.check()
		waitForState<UpdateState.Ready>()
		published = null
		updates.check()
		waitFor("the failed look") { asked.count { it == "/apk.json" } == 2 && updates.state.value is UpdateState.Ready }
	}

	@Test
	fun anotherAppIsRefused() {
		published = newer.copy(applicationId = "app.example.other")
		updates.check()
		assertEquals(UpdateProblem.Refused, waitForState<UpdateState.Failed>().problem)
		assertFalse("/apk" in asked)
	}
}
