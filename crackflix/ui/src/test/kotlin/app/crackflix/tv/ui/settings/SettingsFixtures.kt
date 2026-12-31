package app.crackflix.tv.ui.settings

import androidx.compose.ui.graphics.Color
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.theme.CrackflixAccent

/** The settings of the drawings, and sample content for the sections that are not drawn. */
internal object SettingsFixtures {
	private val Languages = listOf(
		"Arabic", "Czech", "Danish", "Dutch", "English", "Finnish", "French", "German", "Greek", "Hindi", "Hungarian", "Italian",
		"Japanese", "Korean", "Norwegian", "Polish", "Portuguese", "Romanian", "Spanish", "Swedish", "Turkish", "Ukrainian",
	)

	val appearance = SettingsPane(
		groups = listOf(
			SettingsGroup("Theme", listOf(ThemeBlock("theme", isLight = false))),
			SettingsGroup("Accent", listOf(AccentBlock("accent", CrackflixAccent.Aurora))),
			SettingsGroup(
				title = null,
				blocks = listOf(
					ToggleRow("ambient", "Ambient backdrop light", true, "Tints the page with colour sampled from the artwork"),
					ToggleRow("unwatched", "Unwatched indicators", true, "Dot on posters, count badge on series"),
					ToggleRow("motion", "Reduce motion", false, "Cross-fades instead of scale and parallax"),
					posterSize(4),
				),
			),
		),
	)

	fun posterSize(position: Int) = SliderRow(
		id = "poster-size",
		title = "Poster size",
		position = position,
		steps = 8,
		detail = "${position + 4} per row on this screen",
		startIcon = CrackflixIcons.Grid2x2,
		endIcon = CrackflixIcons.LayoutGrid,
		canReset = position != 3,
	)

	val resetQuestion = SettingsConfirmation(
		title = "Reset app data?",
		message = "This signs out every profile on this TV and puts all settings back to their defaults. Nothing on the server changes.",
		confirm = "Reset app data",
	)

	val advanced = SettingsPane(
		groups = listOf(
			SettingsGroup(
				"Playback engine",
				listOf(
					choice("decoding", "Hardware decoding", "MediaCodec · AV1, HEVC, VP9 available on this device", "Auto", "On", "Off")
						.copy(icon = CrackflixIcons.Cpu),
					ToggleRow("direct", "Prefer direct play", true, "Never transcode when the file already fits the device")
						.copy(icon = CrackflixIcons.Zap),
					choice("bitrate", "Max streaming bitrate", "Off the local network only · local plays untouched", "40 Mbps", "80 Mbps")
						.copy(icon = CrackflixIcons.Gauge, canReset = true),
					ToggleRow(
						"passthrough",
						"Audio passthrough",
						true,
						"AC-3 · E-AC-3 · DTS · TrueHD sent untouched to the receiver",
						CrackflixIcons.AudioLines,
					),
				),
			),
			SettingsGroup(
				"Network & cache",
				listOf(
					choice("buffer", "Buffer size", "Roughly 40 seconds at the current bitrate", "320 MB", "640 MB")
						.copy(icon = CrackflixIcons.Waves),
					UsageRow("cache", "Artwork cache", .61f, "1.2 GB / 2 GB", "Clear", CrackflixIcons.Image),
					choice("timeout", "Connection timeout", "Before the app falls back to the offline library", "30 s", "60 s")
						.copy(icon = CrackflixIcons.Timer),
				),
			),
		),
		end = listOf(
			SettingsGroup(
				"This device",
				listOf(
					FactsBlock(
						"device",
						listOf(
							SettingsFact("Device", "AT-4K PRO"),
							SettingsFact("System", "ANDROID TV 14"),
							SettingsFact("Display", "3840 × 2160 · 60 HZ"),
							SettingsFact("HDR", "HDR10 · HLG · DV"),
							SettingsFact("Memory", "1.4 / 4.0 GB"),
							SettingsFact("App", "2.4.1 (2411)"),
						),
					),
				),
			),
			SettingsGroup(
				"Diagnostics",
				listOf(
					ToggleRow("logging", "Debug logging", false),
					ToggleRow("crashes", "Send crash reports", true),
					ActionRow("reset", "Reset app data", isDestructive = true, confirmation = resetQuestion)
						.copy(icon = CrackflixIcons.RotateCcw),
				),
			),
		),
	)

	private val changes = listOf(
		SettingsChange(ChangeKind.New, "Seerr requests show live approval status on the detail page"),
		SettingsChange(ChangeKind.Performance, "Poster rows load about twice as fast on libraries over 5,000 items"),
		SettingsChange(ChangeKind.New, "AV1 hardware decoding on devices that report support", CrackflixIcons.Cpu),
		SettingsChange(ChangeKind.Fix, "Subtitle offset no longer resets between episodes in a binge"),
	)

	val available = UpdateStatus.Available("2.5.0", listOf("Stable channel", "4 Aug 2026", "38.6 MB", "Installed 2.4.1 (2411)"))

	fun update(status: UpdateStatus, changes: List<SettingsChange> = this.changes) = SettingsPane(
		header = UpdateBlock("update", status),
		groups = listOf(SettingsGroup("What's new in 2.5.0", listOf(ChangesBlock("changes", changes)))),
		end = listOf(
			SettingsGroup(
				"Update preferences",
				listOf(
					ToggleRow("automatic", "Install automatically", true, "Overnight, 03:00–05:00"),
					choice("channel", "Update channel", "Beta ships roughly monthly", "Stable", "Beta"),
					ActionRow("check", "Check for updates", "Last checked 14:32", null, "Check now", CrackflixIcons.RefreshCw),
				),
			),
			SettingsGroup(
				"Components",
				listOf(
					FactsBlock(
						"components",
						listOf(
							SettingsFact("Jellyfin server", "10.9.11", isGood = true),
							SettingsFact("Seerr", "2.1.4", isGood = true),
							SettingsFact("Player core", "1.4.1", isGood = true),
						),
					),
				),
			),
		),
		note = "Download resumes if the app closes",
	)

	/** The build people have now: it cannot update itself. */
	val manualUpdate = SettingsPane(
		header = UpdateBlock("update", UpdateStatus.Unavailable("2.4.1")),
		groups = listOf(
			facts("Components", "Jellyfin server" to "10.9.11", "Player core" to "1.4.1"),
		),
	)

	val subtitles = SettingsPane(
		header = SubtitlePreviewBlock("preview", SubtitleLook(size = 48, outline = Color.Black)),
		groups = listOf(
			SettingsGroup(
				"Style",
				listOf(
					SliderRow("size", "Text size", 3, 7, "100 %", "Larger is easier to read", startIcon = CrackflixIcons.Type),
					choice("color", "Text colour", null, "White", "Yellow"),
					choice("background", "Background", null, "None", "Half black", "Black"),
					ToggleRow("bold", "Bold text", false),
				),
			),
			SettingsGroup(
				"Language",
				listOf(
					ChoiceRow(
						id = "language",
						title = "Preferred language",
						options = Languages.map { SettingsOption(it, it) },
						selected = "Portuguese",
						canStep = false,
					),
					ToggleRow("forced", "Forced subtitles only", false, "Not available while subtitles are off", enabled = false),
				),
			),
		),
	)

	val server = SettingsPane(
		groups = listOf(
			facts("Connection", "Name" to "Living room server", "Address" to "https://media.example.com"),
			SettingsGroup(
				"Account",
				listOf(
					ActionRow("switch", "Switch server", "Your sign-in here is kept"),
					ActionRow(
						id = "sign-out",
						title = "Sign out",
						isDestructive = true,
						confirmation = SettingsConfirmation("Sign out?", "You can sign in again at any time.", "Sign out"),
					),
				),
			),
		),
	)

	/** Every section, with something to show in each. */
	fun state(
		vararg panes: Pair<SettingsSectionId, SettingsPane>,
		initial: SettingsSectionId = SettingsSectionId.Appearance,
	): SettingsState {
		val content = mapOf(
			SettingsSectionId.Appearance to appearance,
			SettingsSectionId.HomeScreen to SettingsPane(isLoading = true),
			SettingsSectionId.Subtitles to subtitles,
			SettingsSectionId.Server to server,
			SettingsSectionId.Advanced to advanced,
			SettingsSectionId.Update to update(available),
			SettingsSectionId.About to manualUpdate.copy(header = null),
		) + panes
		return SettingsState(
			sections = SettingsSectionId.entries.map { id ->
				SettingsSection(id, content[id] ?: SettingsPane(isLoading = true), badge = if (id == SettingsSectionId.Update) 1 else null)
			},
			initialSection = initial,
		)
	}

	fun facts(title: String, vararg facts: Pair<String, String>) =
		SettingsGroup(title, listOf(FactsBlock("facts-$title", facts.map { (label, value) -> SettingsFact(label, value) })))

	private fun choice(id: String, title: String, detail: String?, vararg options: String) =
		ChoiceRow(id, title, options.map { SettingsOption(it, it) }, selected = options.first(), detail = detail)
}
