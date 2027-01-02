package app.crackflix.tv.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.ByteString.Companion.toByteString
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** What arrived is not what the server said it would send. */
class DamagedDownloadException : IOException("The download does not match its description")

/** Where newer versions are: the APK at [url], and its description at the same address with ".json" behind it. */
class UpdateServer(private val url: String, private val client: OkHttpClient = OkHttpClient()) {
	private val json = Json { ignoreUnknownKeys = true }

	/** @throws IOException when the server cannot be reached or its answer makes no sense. */
	suspend fun latest(): Release = withContext(Dispatchers.IO) {
		get("$url.json").use { response ->
			try {
				json.decodeFromString<Release>(response.peekBody(MaxDescription).string())
			} catch (error: SerializationException) {
				throw IOException("Not a description of a version", error)
			}
		}
	}

	/**
	 * Puts the APK of [release] in [target], which only exists once it is complete and has the right checksum.
	 *
	 * @throws DamagedDownloadException when it is something else.
	 */
	suspend fun download(release: Release, target: File, onProgress: (Long) -> Unit) = withContext(Dispatchers.IO) {
		val part = File(target.path + ".part")
		try {
			val digest = MessageDigest.getInstance("SHA-256")
			var received = 0L
			get(url).use { response ->
				part.outputStream().use { file ->
					val buffer = ByteArray(BufferSize)
					val input = response.body.byteStream()
					while (true) {
						ensureActive()
						val count = input.read(buffer)
						if (count < 0) break
						received += count
						if (received > release.size) throw DamagedDownloadException()
						digest.update(buffer, 0, count)
						file.write(buffer, 0, count)
						onProgress(received)
					}
				}
			}
			if (received != release.size || !digest.matches(release)) throw DamagedDownloadException()
			if (!part.renameTo(target)) throw IOException("Unable to keep the download")
		} finally {
			part.delete()
		}
	}

	private fun get(address: String): Response {
		val request = Request.Builder().url(address).cacheControl(CacheControl.FORCE_NETWORK).build()
		val response = client.newCall(request).execute()
		if (!response.isSuccessful) {
			response.close()
			throw IOException("The update server answered ${response.code}")
		}
		return response
	}

	private companion object {
		const val MaxDescription = 256L * 1024
	}
}

private const val BufferSize = 64 * 1024

/** Whether this file is the APK of [release]. Reads all of it. */
internal fun File.isApkOf(release: Release): Boolean {
	if (length() != release.size) return false
	val digest = MessageDigest.getInstance("SHA-256")
	inputStream().use { input ->
		val buffer = ByteArray(BufferSize)
		while (true) {
			val count = input.read(buffer)
			if (count < 0) break
			digest.update(buffer, 0, count)
		}
	}
	return digest.matches(release)
}

private fun MessageDigest.matches(release: Release) = digest().toByteString().hex().equals(release.sha256, ignoreCase = true)
