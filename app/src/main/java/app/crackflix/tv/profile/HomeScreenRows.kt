package app.crackflix.tv.profile

import android.content.Context
import androidx.work.WorkManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.integration.LeanbackChannelWorker
import timber.log.Timber

/** The rows of this app on the home screen of the TV. They show what the profile that used the app last can go on with. */
internal class HomeScreenRows(private val context: Context, private val work: WorkManager, private val scope: CoroutineScope) {
	/** Takes the rows away together with their profile. The next profile that signs in brings its own. */
	fun clear() {
		if (!LeanbackChannelWorker.isAvailable(context)) return
		// An update for the same profile would bring them back
		work.cancelAllWorkByTag(LeanbackChannelWorker::class.java.name)
		scope.launch(Dispatchers.IO) {
			runCatching { LeanbackChannelWorker.clearChannels(context) }
				.onFailure { Timber.w(it, "Unable to clear the rows on the home screen") }
		}
	}
}
