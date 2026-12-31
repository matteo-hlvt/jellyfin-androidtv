package app.crackflix.tv.requests

import app.crackflix.tv.id
import app.crackflix.tv.seerr.ProfileKey
import app.crackflix.tv.seerr.Secret
import app.crackflix.tv.seerr.SeerrOrigin
import app.crackflix.tv.seerr.SessionKey
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.security.GeneralSecurityException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class EncryptedSessionStoreTests : FunSpec({
	val origin = SeerrOrigin.parse("https://requests.example.com")!!
	fun keyOf(user: Int) = SessionKey(ProfileKey.of(id(1).toString(), id(user).toString())!!, origin)
	val anna = keyOf(11)
	val bram = keyOf(12)
	val session = Secret("connect.sid=s%3Aanna")

	fun newKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
	fun store(folder: File, key: SecretKey = newKey(), signedIn: List<SessionKey> = listOf(anna, bram)) =
		EncryptedSessionStore(folder, { signedIn }, Dispatchers.Unconfined) { key }

	test("gives back what was stored for a profile, and nothing for another") {
		val store = store(File(tempdir(), "new"))
		store.load(anna) shouldBe null
		store.save(anna, session)
		store.load(anna) shouldBe session
		store.load(bram) shouldBe null
	}

	test("replaces and removes a session") {
		val folder = tempdir()
		val store = store(folder)
		store.save(anna, session)
		store.save(anna, Secret("second"))
		store.load(anna) shouldBe Secret("second")
		folder.listFiles()!!.toList().shouldHaveSize(1)

		store.remove(anna)
		store.load(anna) shouldBe null
		store.remove(anna)
	}

	test("neither the content nor the name of a file tells anything") {
		val folder = tempdir()
		store(folder).save(anna, session)
		val file = folder.listFiles()!!.single()
		file.readText(Charsets.ISO_8859_1) shouldNotContain "connect.sid"
		file.name shouldNotContain id(11).toString().takeLast(4)
		file.name shouldNotContain "example"
	}

	test("the session of one profile cannot be used under the name of another") {
		val folder = tempdir()
		val store = store(folder)
		store.save(anna, session)
		val fileOfAnna = folder.listFiles()!!.single()
		store.save(bram, Secret("bram"))
		val fileOfBram = folder.listFiles()!!.first { it.name != fileOfAnna.name }
		fileOfAnna.copyTo(fileOfBram, overwrite = true)
		shouldThrow<GeneralSecurityException> { store.load(bram) }
	}

	test("a lost key and a damaged file do not give a session") {
		val folder = tempdir()
		store(folder).save(anna, session)
		shouldThrow<GeneralSecurityException> { store(folder).load(anna) }
		folder.listFiles()!!.single().writeBytes(byteArrayOf(1, 2, 3))
		store(folder).load(anna) shouldBe null
	}

	test("sessions of profiles that are no longer signed in are deleted") {
		val folder = tempdir()
		val key = newKey()
		store(folder, key).run {
			save(anna, session)
			save(bram, Secret("bram"))
		}
		store(folder, key, signedIn = listOf(bram)).load(bram) shouldBe Secret("bram")
		folder.listFiles()!!.toList().shouldHaveSize(1)
	}

	test("profiles that were just removed can still end their sessions on the server, one after the other") {
		val folder = tempdir()
		val key = newKey()
		store(folder, key).run {
			save(anna, session)
			save(bram, Secret("bram"))
		}
		store(folder, key, signedIn = emptyList()).run {
			load(anna) shouldBe session
			load(bram) shouldBe Secret("bram")
			remove(anna)
			remove(bram)
		}
		folder.listFiles()!!.toList().shouldBeEmpty()
	}
})
