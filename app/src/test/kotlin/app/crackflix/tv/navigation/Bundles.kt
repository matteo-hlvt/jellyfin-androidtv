package app.crackflix.tv.navigation

import android.os.Bundle
import io.mockk.every
import io.mockk.mockkConstructor

/** Lets destinations put their arguments in a [Bundle], which has no implementation on the JVM. */
fun stubBundles() {
	mockkConstructor(Bundle::class)
	every { anyConstructed<Bundle>().putString(any(), any()) } returns Unit
	every { anyConstructed<Bundle>().putBoolean(any(), any()) } returns Unit
	every { anyConstructed<Bundle>().putInt(any(), any()) } returns Unit
}
