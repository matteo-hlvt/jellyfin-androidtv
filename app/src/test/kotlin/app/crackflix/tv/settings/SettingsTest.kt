package app.crackflix.tv.settings

import app.crackflix.tv.app.AppTest
import app.crackflix.tv.profile.ProfilePreferences
import app.crackflix.tv.profile.ProfileRepository
import app.crackflix.tv.ui.settings.ChoiceRow
import app.crackflix.tv.ui.settings.FactsBlock
import app.crackflix.tv.ui.settings.SettingsBlock
import app.crackflix.tv.ui.settings.SettingsRow
import app.crackflix.tv.ui.settings.SettingsSectionId
import app.crackflix.tv.ui.settings.SliderRow
import app.crackflix.tv.ui.settings.SubtitlePreviewBlock
import app.crackflix.tv.ui.settings.ToggleRow
import app.crackflix.tv.ui.theme.CrackflixAccent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import org.jellyfin.androidtv.auth.store.AuthenticationPreferences
import org.jellyfin.androidtv.preference.TelemetryPreferences
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.preference.constant.AVCLevel
import org.jellyfin.androidtv.preference.constant.AudioBehavior
import org.jellyfin.androidtv.preference.constant.BitstreamAudioMode
import org.jellyfin.androidtv.preference.constant.HdrOverrideMode
import org.jellyfin.androidtv.preference.constant.NextUpBehavior
import org.jellyfin.androidtv.preference.constant.StillWatchingBehavior
import org.jellyfin.androidtv.preference.constant.UserSelectBehavior
import org.jellyfin.androidtv.preference.constant.ZoomMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Settings with the real preferences of the app, and a server that keeps some of them. */
class SettingsTest : AppTest() {
	private val userA get() = jellyfin.userA

	private fun open(): SettingsViewModel = koin<SettingsViewModel>().also { it.onShow() }

	private fun openSignedIn(): SettingsViewModel {
		store(userA)
		signIn(userA)
		return open().also { page -> wait("the settings on the server") { page.row("home-row-0").enabled } }
	}

	private fun wait(what: String, condition: () -> Boolean) {
		val end = System.currentTimeMillis() + 10_000
		while (!condition()) {
			check(System.currentTimeMillis() < end) { "Timed out waiting for $what. Requests: ${jellyfin.requests}" }
			Thread.sleep(10)
			idle()
		}
	}

	private val SettingsViewModel.blocks: List<SettingsBlock>
		get() = state.value.sections.flatMap { (_, pane) -> listOfNotNull(pane.header) + (pane.groups + pane.end).flatMap { it.blocks } }

	private fun SettingsViewModel.row(id: String) = blocks.first { it.id == id } as SettingsRow

	private fun SettingsViewModel.choose(id: String, option: String) = onChange(id, SettingsChange.Choose(option))

	/** What a row currently says. */
	private val SettingsRow.current: Any?
		get() = when (this) {
			is ToggleRow -> checked
			is ChoiceRow -> selected
			is SliderRow -> position
			else -> null
		}

	/** Something [row] could be changed to. */
	private fun changeOf(row: SettingsRow): SettingsChange? = when (row) {
		is ToggleRow -> SettingsChange.Toggle(!row.checked)
		is ChoiceRow -> SettingsChange.Choose(row.options.last { it.id != row.selected }.id)
		is SliderRow -> SettingsChange.Slide(if (row.position == 0) 1 else row.position - 1)
		else -> null
	}

	@Test
	fun everyRowKeepsItsChangeAndGoesBackToItsDefault() {
		val page = openSignedIn()
		val ids = page.blocks.map { it.id }
		assertEquals("Ids are used twice", ids.distinct(), ids)

		val rows = page.blocks.filterIsInstance<SettingsRow>().filter { changeOf(it) != null }
		assertTrue("Only ${rows.size} rows", rows.size > 50)
		for (row in rows) {
			if (!page.row(row.id).enabled) continue
			assertFalse("${row.id} can be reset although it is new", row.canReset)

			page.onChange(row.id, changeOf(row)!!)
			val changed = page.row(row.id)
			assertNotEquals("${row.id} does not change", row.current, changed.current)
			assertTrue("${row.id} cannot be reset", changed.canReset)
			// Another page only knows what was stored.
			assertEquals("${row.id} is not stored", changed.current, koin<SettingsViewModel>().row(row.id).current)

			page.onChange(row.id, SettingsChange.Reset)
			assertEquals("${row.id} is not reset", row.current, page.row(row.id).current)
			assertFalse(page.row(row.id).canReset)
		}
	}

	@Test
	fun changesReachThePreferencesTheRestOfTheAppUses() {
		val page = openSignedIn()
		val user = koin<UserPreferences>()
		page.choose("bitrate", "20")
		assertEquals("20", user[UserPreferences.maxBitrate])
		page.choose("next-up", NextUpBehavior.MINIMAL.name)
		assertEquals(NextUpBehavior.MINIMAL, user[UserPreferences.nextUpBehavior])
		page.onChange("next-up-countdown", SettingsChange.Slide(12))
		assertEquals(12_000, user[UserPreferences.nextUpTimeout])
		page.choose("still-watching", StillWatchingBehavior.SHORT.name)
		assertEquals(StillWatchingBehavior.SHORT, user[UserPreferences.stillWatchingBehavior])
		page.choose("resume-rewind", "10")
		assertEquals("10", user[UserPreferences.resumeSubtractDuration])
		page.choose("zoom", ZoomMode.STRETCH.name)
		assertEquals(ZoomMode.STRETCH, user[UserPreferences.playerZoomMode])
		page.choose("segment-intro", "SKIP")
		assertTrue("Intro=SKIP" in user[UserPreferences.mediaSegmentActions])
		page.choose("next-up-days", "30")
		assertEquals(30, user[UserPreferences.homeNextUpMaxDays])
		page.choose("avc-level", AVCLevel.LEVEL_5_1.name)
		assertEquals(AVCLevel.LEVEL_5_1, user[UserPreferences.userAVCLevel])
		page.choose("hdr-dovi_profile_7", HdrOverrideMode.DISABLE.name)
		assertEquals(HdrOverrideMode.DISABLE, user[UserPreferences.doviProfile7Override])
		page.choose("passthrough-dts", BitstreamAudioMode.ENABLE.name)
		assertEquals(BitstreamAudioMode.ENABLE, user[UserPreferences.bitstreamDts])
		page.choose("audio-output", AudioBehavior.DOWNMIX_TO_STEREO.name)
		assertEquals(AudioBehavior.DOWNMIX_TO_STEREO, user[UserPreferences.audioBehaviour])
		assertFalse("Nothing passes through a downmix", page.row("passthrough-dts").enabled)
		page.onChange("crash-reports", SettingsChange.Toggle(false))
		assertFalse(koin<TelemetryPreferences>()[TelemetryPreferences.crashReportEnabled])
		assertFalse(page.row("crash-logs").enabled)
	}

	@Test
	fun subtitlesLookLikeTheyDoInThePlayer() {
		val page = openSignedIn()
		val user = koin<UserPreferences>()
		fun look() = page.blocks.filterIsInstance<SubtitlePreviewBlock>().single().look
		// 24 dp on a screen that is 960 dp wide.
		assertEquals(48, look().size)
		assertFalse(look().isBold)

		page.onChange("subtitle-size", SettingsChange.Slide(12))
		assertEquals(32f, user[UserPreferences.subtitlesTextSize])
		assertEquals(64, look().size)
		page.onChange("subtitle-weight", SettingsChange.Slide(6))
		assertEquals(700, user[UserPreferences.subtitlesTextWeight])
		assertTrue(look().isBold)
		page.choose("subtitle-color", 0xFFEEDC00.toInt().toString())
		assertEquals(0xFFEEDC00, user[UserPreferences.subtitlesTextColor])
		page.onChange("subtitle-position", SettingsChange.Slide(10))
		assertEquals(.2f, user[UserPreferences.subtitlesOffsetPosition])

		// The original client stores the same colour like this, and its own idea of a transparent one.
		user[UserPreferences.subtitlesTextColor] = 0xFFC80000.toInt().toLong()
		user[UserPreferences.subtitlesBackgroundColor] = 0L
		page.refresh()
		assertEquals("Red", (page.row("subtitle-color") as ChoiceRow).run { options.single { it.id == selected }.label })
		assertEquals("None", (page.row("subtitle-background") as ChoiceRow).run { options.single { it.id == selected }.label })
	}

	@Test
	fun rowsOfHomeAreKeptOnTheServer() {
		val page = openSignedIn()
		page.choose("home-row-1", "LATEST_MEDIA")
		page.onChange("skip-forward", SettingsChange.Slide(1))
		wait("the change on the server") { jellyfin.settings[userA.id]?.get("skipForwardLength") == "10000" }
		assertEquals("latestmedia", jellyfin.settings[userA.id]!!["homesection1"])
	}

	@Test
	fun aChangeTheServerRefusesIsTakenBack() {
		val page = openSignedIn()
		val scope = CoroutineScope(Dispatchers.Main)
		var failures = 0
		page.failures.onEach { failures++ }.launchIn(scope)
		jellyfin.acceptsSettings = false

		page.onChange("skip-forward", SettingsChange.Slide(0))
		page.onChange("skip-forward", SettingsChange.Slide(1))
		page.choose("home-row-1", "NONE")
		assertEquals(1, page.row("skip-forward").current)
		wait("the failure") { failures > 0 }
		assertEquals(5, page.row("skip-forward").current)
		assertEquals("RESUME", page.row("home-row-1").current)

		jellyfin.acceptsSettings = true
		page.onChange("skip-forward", SettingsChange.Slide(2))
		wait("the change on the server") { jellyfin.settings[userA.id]?.get("skipForwardLength") == "15000" }
		assertEquals("resume", jellyfin.settings[userA.id]!!["homesection1"] ?: "resume")
		assertEquals(1, failures)
		scope.cancel()
	}

	@Test
	fun settingsOfTheServerWaitUntilItAnswers() {
		store(userA)
		signIn(userA)
		jellyfin.isOffline = true
		val page = open()
		wait("the failure") { page.pane(SettingsSectionId.HomeScreen).notice != null }
		val row = page.row("home-row-0") as ChoiceRow
		assertFalse(row.enabled)
		assertNull("Shows a value nobody knows", row.selected)
		page.choose("home-row-0", "NONE")
		assertTrue("Everything on this TV still works", page.row("next-up-days").enabled)

		jellyfin.isOffline = false
		page.retry()
		wait("the settings on the server") { page.row("home-row-0").enabled }
		assertNull(page.pane(SettingsSectionId.HomeScreen).notice)
		assertEquals("LIBRARY_TILES_SMALL", page.row("home-row-0").current)
		assertNull("Nothing was sent", jellyfin.settings[userA.id])
	}

	@Test
	fun profilesDoNotShareTheirSettings() {
		jellyfin.settings[jellyfin.userB.id] = mapOf("skipForwardLength" to "5000")
		val page = openSignedIn()
		page.onAccent(CrackflixAccent.Green)
		page.onTheme(isLight = true)
		page.onChange("skip-forward", SettingsChange.Slide(2))
		assertEquals(CrackflixAccent.Green, koin<ProfileRepository>().preferences!![ProfilePreferences.accent])

		store(jellyfin.userB)
		signIn(jellyfin.userB)
		idle()
		val other = open()
		wait("the settings on the server") { other.row("skip-forward").enabled }
		assertEquals(0, other.row("skip-forward").current)
		assertEquals(CrackflixAccent.Aurora, koin<ProfileRepository>().preferences!![ProfilePreferences.accent])
		assertEquals("5000", jellyfin.settings.getValue(jellyfin.userB.id)["skipForwardLength"])
	}

	@Test
	fun theServerSectionSaysWhereTheProfileIsSignedIn() {
		store(jellyfin.userB)
		val page = openSignedIn()
		wait("the answer of the server") { page.facts("server").any { it.isGood } }
		assertEquals(listOf("Name", "Address", "Jellyfin", "Answers in"), page.facts("server").map { it.label })
		assertFalse("@" in page.facts("server")[1].value)

		val preferences = koin<AuthenticationPreferences>()
		val choice = page.row("automatic-sign-in") as ChoiceRow
		assertEquals("last-used", choice.selected)
		val profileB = choice.options.single { it.label == jellyfin.userB.name }
		page.choose("automatic-sign-in", profileB.id)
		assertEquals(UserSelectBehavior.SPECIFIC_USER, preferences[AuthenticationPreferences.autoLoginUserBehavior])
		assertEquals(jellyfin.userB.id.toString(), preferences[AuthenticationPreferences.autoLoginUserId])
		assertEquals(profileB.id, page.row("automatic-sign-in").current)
		page.choose("automatic-sign-in", "nobody")
		assertEquals(UserSelectBehavior.DISABLED, preferences[AuthenticationPreferences.autoLoginUserBehavior])
		assertEquals("", preferences[AuthenticationPreferences.autoLoginUserId])
	}

	@Test
	fun clearingTheArtworkEmptiesTheCache() {
		val page = openSignedIn()
		wait("the size of the cache") { page.blocks.any { it.id == "artwork-cache" } }
		page.onAction("artwork-cache")
		wait("an empty cache") { !page.row("artwork-cache").enabled }
	}

	private fun SettingsViewModel.pane(id: SettingsSectionId) = state.value.sections.single { it.id == id }.pane

	private fun SettingsViewModel.facts(id: String) = (blocks.single { it.id == id } as FactsBlock).facts.also { assertNotNull(it) }
}
