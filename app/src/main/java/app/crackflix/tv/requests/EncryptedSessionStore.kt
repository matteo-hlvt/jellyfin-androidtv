package app.crackflix.tv.requests

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import app.crackflix.tv.seerr.Secret
import app.crackflix.tv.seerr.SessionKey
import app.crackflix.tv.seerr.SessionStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.UnrecoverableKeyException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keeps the sessions of the request server in [folder], one encrypted file per profile. A file is bound to its profile: under the name
 * of another one it cannot be read. Whatever goes wrong here ends in an exception, which the client takes for "nothing stored".
 *
 * @param signedIn whose sessions may be here. Any other is deleted before the next one of these is read, so it does not matter in which
 * part of the app a profile was signed out or removed.
 * @param secretKey encrypts all files. When it gets lost, the profiles have to connect again and nothing else happens.
 */
internal class EncryptedSessionStore(
	private val folder: File,
	private val signedIn: () -> Collection<SessionKey>,
	private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
	private val secretKey: () -> SecretKey = ::televisionKey,
) : SessionStore {
	override suspend fun load(key: SessionKey): Secret? = withContext(dispatcher) {
		// The session of a profile that was just removed is only read to end it on the server. More of them may be waiting for that.
		if (key in signedIn()) forgetOthers()
		val file = fileOf(key)
		if (!file.exists()) return@withContext null
		val content = file.readBytes()
		if (content.size <= IvSize) return@withContext null
		val cipher = Cipher.getInstance(Transformation)
		cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TagBits, content, 0, IvSize))
		cipher.updateAAD(key.storageName.encodeToByteArray())
		Secret(cipher.doFinal(content, IvSize, content.size - IvSize).decodeToString())
	}

	override suspend fun save(key: SessionKey, session: Secret) = withContext(dispatcher) {
		val cipher = Cipher.getInstance(Transformation)
		cipher.init(Cipher.ENCRYPT_MODE, secretKey())
		cipher.updateAAD(key.storageName.encodeToByteArray())
		val content = cipher.iv + cipher.doFinal(session.reveal().encodeToByteArray())
		folder.mkdirs()
		// Written aside first, so that a loss of power leaves the old session or none.
		val draft = File(folder, "${fileOf(key).name}.new")
		draft.writeBytes(content)
		if (!draft.renameTo(fileOf(key))) throw IOException("Unable to replace a session")
	}

	override suspend fun remove(key: SessionKey): Unit = withContext(dispatcher) {
		fileOf(key).delete()
	}

	private fun forgetOthers() {
		val known = signedIn().map { fileOf(it).name }.toSet()
		folder.listFiles()?.filter { it.name !in known }?.forEach { it.delete() }
	}

	/** File names say nothing about profiles or servers. */
	private fun fileOf(key: SessionKey): File {
		val digest = MessageDigest.getInstance("SHA-256").digest(key.storageName.encodeToByteArray())
		return File(folder, digest.joinToString("") { "%02x".format(it) })
	}

	private companion object {
		const val Transformation = "AES/GCM/NoPadding"
		const val IvSize = 12
		const val TagBits = 128
	}
}

private const val KeyName = "crackflix-requests"
private const val KeyStoreName = "AndroidKeyStore"
private const val KeyBits = 256

/** A key that never leaves this television. It is made on first use, and again when the television can no longer read it. */
@Synchronized
private fun televisionKey(): SecretKey {
	val store = KeyStore.getInstance(KeyStoreName).apply { load(null) }
	val existing = try {
		store.getKey(KeyName, null) as? SecretKey
	} catch (_: UnrecoverableKeyException) {
		null
	}
	if (existing != null) return existing

	val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KeyStoreName)
	generator.init(
		KeyGenParameterSpec.Builder(KeyName, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
			.setBlockModes(KeyProperties.BLOCK_MODE_GCM)
			.setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
			.setKeySize(KeyBits)
			.build(),
	)
	return generator.generateKey()
}
