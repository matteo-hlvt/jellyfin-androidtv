package app.crackflix.tv.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A published version of the app, as the file beside the APK describes it. */
@Serializable
data class Release(
	val versionCode: Int,
	val versionName: String,
	@SerialName("package") val applicationId: String,
	/** Bytes of the APK. */
	val size: Long,
	/** Checksum of the APK in hexadecimal digits. */
	val sha256: String,
	/** The day it was published, such as "2026-12-31". */
	val published: String? = null,
	val changes: List<Change> = emptyList(),
) {
	/** @property kind "new", "performance" or "fix". */
	@Serializable
	data class Change(val text: String, val kind: String = "new")
}
