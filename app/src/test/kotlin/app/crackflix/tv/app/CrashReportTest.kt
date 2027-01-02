package app.crackflix.tv.app

import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.acra.ACRA
import org.acra.builder.ReportBuilder
import org.acra.config.CoreConfiguration
import org.acra.data.CrashReportDataFactory
import org.jellyfin.androidtv.telemetry.TelemetryService
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashReportTest : AppTest() {
	/** The settings the app gave to its crash reporter. */
	private val configuration: CoreConfiguration
		get() {
			fun Any.read(field: String) = javaClass.getDeclaredField(field).apply { isAccessible = true }.get(this)!!
			return ACRA.errorReporter.read("reportExecutor").read("config") as CoreConfiguration
		}

	@Test
	fun aCrashReportKeepsTheAddressesOfTheInstallationToItself() {
		val report = CrashReportDataFactory(application, configuration).createCrashData(ReportBuilder().exception(IllegalStateException("Broken")))
		val sent = MockWebServer().use { server ->
			server.enqueue(MockResponse())
			server.start()
			TelemetryService.AcraReportSender(server.url("/").toString(), "token", includeLogs = true).send(application, report)
			server.takeRequest().body!!.utf8()
		}
		assertTrue(sent, "Broken" in sent)
		assertTrue(sent, application.packageName in sent)
		assertFalse(sent, "CRACKFLIX_" in sent)
	}
}
