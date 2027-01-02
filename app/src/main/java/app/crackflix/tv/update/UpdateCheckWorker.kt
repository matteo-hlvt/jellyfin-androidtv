package app.crackflix.tv.update

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.hours

internal val CheckInterval = 6.hours

/** WorkManager can start the process without a page or a signed-in profile. Installation stays in the UI. */
class UpdateCheckWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters), KoinComponent {
	override suspend fun doWork(): Result {
		get<UpdateRepository>().checkOnSchedule()
		return Result.success()
	}

	companion object {
		internal const val Name = "crackflix-update-check"

		fun schedule(work: WorkManager, enabled: Boolean) {
			if (!enabled) {
				work.cancelUniqueWork(Name)
				return
			}
			// The foreground check covers startup. Reopening the app must not restart this timer.
			val interval = CheckInterval.inWholeMilliseconds
			val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(interval, TimeUnit.MILLISECONDS)
				.setInitialDelay(interval, TimeUnit.MILLISECONDS)
				.setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
				.build()
			work.enqueueUniquePeriodicWork(Name, ExistingPeriodicWorkPolicy.KEEP, request)
		}
	}
}
