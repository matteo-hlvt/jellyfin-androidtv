package app.crackflix.tv.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.IOException

/** Puts a downloaded version in place of this one. */
interface UpdateInstaller {
	enum class Outcome { Installed, Cancelled, Refused }

	/** Android usually asks the user first, and ends the app when it is done, so this rarely returns [Outcome.Installed]. */
	suspend fun install(apk: File, release: Release): Outcome
}

/** Uses the installer of Android, which only accepts a version that is signed with the same key as this one. */
class AndroidUpdateInstaller(private val context: Context) : UpdateInstaller {
	override suspend fun install(apk: File, release: Release): UpdateInstaller.Outcome {
		val installer = context.packageManager.packageInstaller
		val outcome = CompletableDeferred<UpdateInstaller.Outcome>()
		val action = "${context.packageName}.UPDATE_STATUS"
		val receiver = object : BroadcastReceiver() {
			override fun onReceive(context: Context, intent: Intent) = onStatus(intent, outcome)
		}
		ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
		var session: Int? = null
		try {
			session = withContext(Dispatchers.IO) { installer.prepare(apk, release) }
			val status = Intent(action).setPackage(context.packageName)
			// Android adds the outcome to this intent, so it has to be mutable.
			val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
			installer.openSession(session).use { it.commit(PendingIntent.getBroadcast(context, session, status, flags).intentSender) }
			return outcome.await()
		} catch (error: IOException) {
			Timber.e(error, "Unable to hand the update over")
			return UpdateInstaller.Outcome.Refused
		} catch (error: SecurityException) {
			Timber.e(error, "Not allowed to install the update")
			return UpdateInstaller.Outcome.Refused
		} finally {
			context.unregisterReceiver(receiver)
			if (!outcome.isCompleted) session?.let { runCatching { installer.abandonSession(it) } }
		}
	}

	private fun PackageInstaller.prepare(apk: File, release: Release): Int {
		val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
			setAppPackageName(release.applicationId)
			setSize(apk.length())
			// From the second update on, Android 12 and newer do not have to ask.
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
				setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
			}
		}
		val id = createSession(params)
		try {
			openSession(id).use { session ->
				session.openWrite("app.apk", 0, apk.length()).use { output ->
					apk.inputStream().use { it.copyTo(output) }
					session.fsync(output)
				}
			}
		} catch (error: IOException) {
			abandonSession(id)
			throw error
		}
		return id
	}

	private fun onStatus(intent: Intent, outcome: CompletableDeferred<UpdateInstaller.Outcome>) {
		when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
			PackageInstaller.STATUS_PENDING_USER_ACTION -> {
				val question = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
				if (question == null) outcome.complete(UpdateInstaller.Outcome.Refused)
				else context.startActivity(question.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
			}

			PackageInstaller.STATUS_SUCCESS -> outcome.complete(UpdateInstaller.Outcome.Installed)
			PackageInstaller.STATUS_FAILURE_ABORTED -> outcome.complete(UpdateInstaller.Outcome.Cancelled)
			else -> {
				Timber.e("Android refused the update: %d, %s", status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
				outcome.complete(UpdateInstaller.Outcome.Refused)
			}
		}
	}
}
