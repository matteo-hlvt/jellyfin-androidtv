plugins {
	alias(libs.plugins.android.library)
	alias(libs.plugins.kotlin.compose)
}

android {
	namespace = "app.crackflix.tv.ui"
	compileSdk = libs.versions.android.compileSdk.get().toInt()

	defaultConfig {
		minSdk = libs.versions.android.minSdk.get().toInt()
	}

	buildFeatures {
		compose = true
	}

	compileOptions {
		isCoreLibraryDesugaringEnabled = true
	}

	lint {
		lintConfig = file("$rootDir/android-lint.xml")
		abortOnError = false
	}

	testOptions.unitTests {
		isIncludeAndroidResources = true
		// Every test class renders full screens. Run several at once, but leave memory for the build itself.
		all { test ->
			test.maxParallelForks = (Runtime.getRuntime().availableProcessors() / 4).coerceIn(1, 3)
			test.maxHeapSize = "1200m"
		}
	}
}

dependencies {
	// Android(x)
	implementation(libs.androidx.activity.compose)
	implementation(libs.androidx.compose.foundation)

	// Image utility
	api(libs.coil.compose)
	implementation(libs.coil.network.okhttp)

	// QR codes
	implementation(libs.zxing.core)

	// Compatibility (desugaring)
	coreLibraryDesugaring(libs.android.desugar)

	// Testing
	testImplementation(libs.androidx.compose.ui.test.junit4)
	testImplementation(libs.junit4)
	testImplementation(libs.robolectric)
	debugImplementation(libs.androidx.compose.ui.test.manifest)
}
