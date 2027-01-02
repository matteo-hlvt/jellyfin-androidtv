import com.android.build.api.variant.ResValue

plugins {
	alias(libs.plugins.aboutlibraries)
	alias(libs.plugins.android.application)
	alias(libs.plugins.kotlin.compose)
	alias(libs.plugins.kotlin.serialization)
}

android {
	namespace = "org.jellyfin.androidtv"
	compileSdk = libs.versions.android.compileSdk.get().toInt()

	defaultConfig {
		minSdk = libs.versions.android.minSdk.get().toInt()
		targetSdk = libs.versions.android.targetSdk.get().toInt()

		// Release version
		applicationId = "app.crackflix.tv"
		versionName = project.getVersionName()
		versionCode = getVersionCode(versionName!!)

		// Crackflix: values of one installation, kept out of the repository. See crackflix/README.md.
		fun deploymentField(name: String, property: String) {
			val value = getProperty(property).orEmpty().trim()
			require(value.none { it == '"' || it == '\\' || it == '\n' }) { "$property contains characters that are not allowed" }
			buildConfigField("String", name, "\"$value\"")
		}
		deploymentField("CRACKFLIX_SERVER_URL", "crackflix.server.url")
		deploymentField("CRACKFLIX_SIGN_IN_URL", "crackflix.signin.url")
		deploymentField("CRACKFLIX_UPDATE_URL", "crackflix.update.url")
		deploymentField("CRACKFLIX_SEERR_URL", "crackflix.seerr.url")
		deploymentField("CRACKFLIX_SEERR_SERVER_ID", "crackflix.seerr.server.id")
		deploymentField("CRACKFLIX_SEERR_DEMO", "crackflix.seerr.demo")
		deploymentField("CRACKFLIX_BYLINE", "crackflix.byline")

		val hasIntro = file("src/main/res/raw/crackflix_intro.mp4").isFile
		buildConfigField("int", "CRACKFLIX_INTRO", if (hasIntro) "R.raw.crackflix_intro" else "0")
	}

	buildFeatures {
		buildConfig = true
		viewBinding = true
		compose = true
		resValues = true
	}

	compileOptions {
		isCoreLibraryDesugaringEnabled = true
	}

	signingConfigs {
		val keystoreFile = getProperty("keystore.file")
		val keystorePassword = getProperty("keystore.password")
		val signingKeyAlias = getProperty("signing.key.alias")
		val signingKeyPassword = getProperty("signing.key.password")

		if (keystoreFile != null && keystorePassword != null && signingKeyAlias != null && signingKeyPassword != null) {
			create("release") {
				storeFile = file(keystoreFile)
				storePassword = keystorePassword
				keyAlias = signingKeyAlias
				keyPassword = signingKeyPassword
			}
		}
	}

	dependenciesInfo {
		includeInBundle = false
		includeInApk = false
	}

	buildTypes {
		release {
			isMinifyEnabled = true
			isShrinkResources = true
			proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")

			// Set flavored application name
			resValue("string", "app_name", "@string/app_name_release")

			buildConfigField("boolean", "DEVELOPMENT", "false")

			signingConfig = signingConfigs.findByName("release")
		}

		debug {
			// Use different application id to run release and debug at the same time
			applicationIdSuffix = ".debug"

			// Crackflix: Android starts a debuggable app two seconds later, and never compiles it. See crackflix/README.md.
			isDebuggable = getProperty("crackflix.debuggable").toBoolean()

			// Set flavored application name
			resValue("string", "app_name", "@string/app_name_debug")

			buildConfigField("boolean", "DEVELOPMENT", (defaultConfig.versionCode!! < 100).toString())
		}
	}

	lint {
		lintConfig = file("$rootDir/android-lint.xml")
		abortOnError = false
		checkDependencies = true
	}

	testOptions.unitTests {
		// Crackflix: tests that start the app need its resources, and memory for the screens they draw.
		isIncludeAndroidResources = true
		all {
			it.useJUnitPlatform()
			it.maxHeapSize = "2g"
			it.maxParallelForks = (Runtime.getRuntime().availableProcessors() / 4).coerceIn(1, 3)
		}
	}
}

// Keep searchable.xml in sync with the manifest providers, including variant suffixes.
androidComponents.onVariants { variant ->
	fun stringResource(name: String, value: (String) -> String) {
		variant.resValues.put(
			variant.makeResValueKey("string", name),
			variant.applicationId.map { ResValue(value(it)) },
		)
	}

	stringResource("app_id") { it }
	stringResource("app_search_suggest_authority") { "$it.content" }
	stringResource("app_search_suggest_intent_data") { "content://$it.content/intent" }
}

// Crackflix: the banner carries the byline of the installation, so the build draws it
val launcherArtwork = tasks.register<LauncherArtworkTask>("launcherArtwork") {
	byline = getProperty("crackflix.byline").orEmpty()
	wordmark = file("$rootDir/crackflix/ui/src/main/res/drawable-nodpi/crackflix_wordmark.png")
	bylineFont = file("$rootDir/crackflix/ui/src/main/res/font/jetbrains_mono_regular.ttf")
	nameFont = file("$rootDir/crackflix/ui/src/main/res/font/jetbrains_mono_bold.ttf")
}
androidComponents.onVariants { variant ->
	variant.sources.res?.addGeneratedSourceDirectory(launcherArtwork, LauncherArtworkTask::outputDirectory)
}

base.archivesName.set("crackflix-tv-v${project.getVersionName()}")

tasks.register("versionTxt") {
	val path = layout.buildDirectory.asFile.get().resolve("version.txt")

	doLast {
		val versionString = "v${android.defaultConfig.versionName}=${android.defaultConfig.versionCode}"
		logger.info("Writing [$versionString] to $path")
		path.writeText("$versionString\n")
	}
}

// Crackflix: adds fonts and icons, which have no Maven coordinates, to the list of licences
aboutLibraries.collect.configPath = file("$rootDir/crackflix/licenses")

dependencies {
	// Crackflix
	implementation(projects.crackflix.ui)
	implementation(projects.crackflix.seerr)
	debugImplementation(testFixtures(projects.crackflix.seerr))

	// Jellyfin
	implementation(projects.design)
	implementation(projects.playback.core)
	implementation(projects.playback.jellyfin)
	implementation(projects.playback.media3.exoplayer)
	implementation(projects.playback.media3.session)
	implementation(projects.preference)
	implementation(libs.jellyfin.sdk) {
		// Change version if desired
		val sdkVersion = findProperty("sdk.version")?.toString()
		when (sdkVersion) {
			"local" -> version { strictly("latest-SNAPSHOT") }
			"snapshot" -> version { strictly("master-SNAPSHOT") }
			"unstable-snapshot" -> version { strictly("openapi-unstable-SNAPSHOT") }
		}
	}

	// Kotlin
	implementation(libs.kotlinx.coroutines)
	implementation(libs.kotlinx.serialization.json)

	// Android(x)
	implementation(libs.androidx.core)
	implementation(libs.androidx.activity)
	implementation(libs.androidx.activity.compose)
	implementation(libs.androidx.fragment)
	implementation(libs.androidx.fragment.compose)
	implementation(libs.androidx.leanback.core)
	implementation(libs.androidx.leanback.preference)
	implementation(libs.androidx.navigation3.ui)
	implementation(libs.androidx.preference)
	implementation(libs.androidx.appcompat)
	implementation(libs.androidx.tvprovider)
	implementation(libs.androidx.constraintlayout)
	implementation(libs.androidx.recyclerview)
	implementation(libs.androidx.work.runtime)
	implementation(libs.bundles.androidx.lifecycle)
	implementation(libs.androidx.window)
	implementation(libs.androidx.cardview)
	implementation(libs.androidx.startup)
	implementation(libs.bundles.androidx.compose)
	implementation(libs.accompanist.permissions)

	// Dependency Injection
	implementation(libs.bundles.koin)

	// Media players
	implementation(libs.androidx.media3.exoplayer)
	implementation(libs.androidx.media3.datasource.okhttp)
	implementation(libs.androidx.media3.exoplayer.hls)
	implementation(libs.androidx.media3.ui)
	implementation(libs.jellyfin.androidx.media3.ffmpeg.decoder)
	implementation(libs.libass.media3)

	// Markdown
	implementation(libs.bundles.markwon)

	// Image utility
	implementation(libs.bundles.coil)

	// Crash Reporting
	implementation(libs.bundles.acra)

	// Licenses
	implementation(libs.aboutlibraries)

	// Logging
	implementation(libs.timber)
	implementation(libs.slf4j.timber)

	// Compatibility (desugaring)
	coreLibraryDesugaring(libs.android.desugar)

	// Testing
	testImplementation(libs.kotest.runner.junit5)
	testImplementation(libs.kotest.assertions)
	testImplementation(libs.kotlinx.coroutines.test)
	testImplementation(libs.mockk)

	// Crackflix: starts the whole app on the JVM, against a fake server
	testImplementation(libs.androidx.compose.ui.test.junit4)
	testImplementation(libs.junit4)
	testImplementation(libs.okhttp.mockwebserver)
	testImplementation(libs.robolectric)
	testRuntimeOnly(libs.junit.vintage.engine)
}
