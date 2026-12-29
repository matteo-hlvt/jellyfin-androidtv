plugins {
	kotlin("jvm")
}

kotlin {
	jvmToolchain(libs.versions.java.jdk.get().toInt())
}
