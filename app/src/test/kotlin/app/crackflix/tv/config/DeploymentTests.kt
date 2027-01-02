package app.crackflix.tv.config

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.util.UUID

class DeploymentTests : FunSpec({
	fun of(
		jellyfin: String = "",
		signIn: String = "",
		update: String = "",
		seerr: String = "",
		server: String = "",
		byline: String = "",
	) = Deployment.of(jellyfin, signIn, update, seerr, server, byline)

	test("nothing is configured by default") {
		of() shouldBe Deployment()
	}

	test("the sign-in address is kept exactly as configured") {
		val url = "https://sign-in.example.org/tv?lang=en#code"
		of(signIn = url).signInUrl shouldBe url
		of(signIn = "https://tv.example.org/#code={code}").signInUrl shouldBe "https://tv.example.org/#code={code}"
	}

	test("addresses that are not secure or not complete are dropped") {
		listOf(
			"http://example.org",
			"example.org",
			"https://",
			"https:///path",
			"ftp://example.org",
			"https://exa mple.org",
			"javascript:alert(1)",
		).forEach {
			of(signIn = it).signInUrl shouldBe null
			of(seerr = it).seerrUrl shouldBe null
			of(update = it).updateUrl shouldBe null
		}
	}

	test("the media server may be on the local network without encryption") {
		of(jellyfin = "http://192.0.2.10:8096").serverUrl shouldBe "http://192.0.2.10:8096"
		of(jellyfin = "https://media.example.org/jellyfin").serverUrl shouldBe "https://media.example.org/jellyfin"
		listOf("192.0.2.10", "ftp://192.0.2.10", "http://").forEach { of(jellyfin = it).serverUrl shouldBe null }
	}

	test("spaces around the line below the logo do not count") {
		of(byline = " by example.org ").byline shouldBe "by example.org"
		of(byline = "  ").byline shouldBe null
	}

	test("the server id may be written with or without hyphens") {
		val id = UUID.fromString("0a1b2c3d-4e5f-6071-8293-a4b5c6d7e8f9")
		of(server = "0a1b2c3d-4e5f-6071-8293-a4b5c6d7e8f9").seerrServerId shouldBe id
		of(server = "0A1B2C3D4E5F60718293A4B5C6D7E8F9").seerrServerId shouldBe id
		of(server = "not an id").seerrServerId shouldBe null
	}
})
