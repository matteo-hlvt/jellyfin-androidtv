plugins {
	kotlin("jvm")
	alias(libs.plugins.kotlin.serialization)
	`java-test-fixtures`
}

kotlin {
	jvmToolchain(libs.versions.java.jdk.get().toInt())
}

dependencies {
	// Kotlin
	api(libs.kotlinx.coroutines.core)
	implementation(libs.kotlinx.serialization.json)

	// Networking
	api(libs.okhttp)

	// Fake server, also usable by debug builds of the app
	testFixturesApi(libs.okhttp)
	testFixturesImplementation(libs.kotlinx.coroutines.core)
	testFixturesImplementation(libs.kotlinx.serialization.json)

	// Testing
	testImplementation(libs.kotest.runner.junit5)
	testImplementation(libs.kotest.assertions)
	testImplementation(libs.kotlinx.coroutines.test)
	testImplementation(libs.okhttp.mockwebserver)
}

tasks.test {
	useJUnitPlatform()
}
