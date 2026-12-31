package app.crackflix.tv.text

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes

/** Text resources for classes that have no Context, such as view models. */
interface Strings {
	operator fun get(@StringRes id: Int, vararg args: Any): String

	/** Text that depends on [count], which is also its first argument. */
	fun quantity(@PluralsRes id: Int, count: Int): String
}

class AndroidStrings(private val context: Context) : Strings {
	override fun get(id: Int, vararg args: Any): String = if (args.isEmpty()) context.getString(id) else context.getString(id, *args)

	override fun quantity(id: Int, count: Int): String = context.resources.getQuantityString(id, count, count)
}
