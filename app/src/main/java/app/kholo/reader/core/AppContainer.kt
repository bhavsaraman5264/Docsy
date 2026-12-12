package app.kholo.reader.core

import android.content.ContentResolver
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.pdf.PdfSandboxHandle
import androidx.pdf.SandboxedPdfLoader
import app.kholo.reader.BuildConfig
import app.kholo.reader.core.file.TempFiles
import app.kholo.reader.core.file.UriReader
import app.kholo.reader.core.log.RingBufferTree
import app.kholo.reader.core.update.AppUpdater
import app.kholo.reader.core.usage.UsageCounter
import app.kholo.reader.core.usage.UsagePing
import app.kholo.reader.pdf.PdfOpener
import app.kholo.reader.pdf.ReadingStateStore
import app.kholo.reader.recents.RecentsRepository
import app.kholo.reader.report.BugReportBuilder
import app.kholo.reader.report.CrashRecorder
import app.kholo.reader.report.ExitReasons
import app.kholo.reader.report.ReportSender
import app.kholo.reader.settings.SettingsRepository
import app.kholo.reader.speech.ReadAloud
import app.kholo.reader.summary.DocSummarizer
import app.kholo.reader.tools.PdfTools
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob

private val Context.appStore: DataStore<Preferences> by preferencesDataStore(name = "kholo")

/** Manual DI: app ke saare shared objects yahin bante hain. Hilt ka startup kharcha nahi. */
class AppContainer(
    context: Context,
    val logBuffer: RingBufferTree,
    val crashRecorder: CrashRecorder,
    val dispatchers: AppDispatchers = AppDispatchers(),
) {
    internal val appContext: Context = context.applicationContext
    private val store = appContext.appStore
    private var pdfEngine: PdfSandboxHandle? = null
    val uriReader = UriReader(context)
    val tempFiles = TempFiles(context)
    val pdfTools = PdfTools(context, File(context.applicationContext.cacheDir, "open"))
    val contentResolver: ContentResolver = context.applicationContext.contentResolver
    val recents = RecentsRepository(store)
    val settings = SettingsRepository(store)
    val readingState = ReadingStateStore(store)
    val pdfOpener = PdfOpener(context)
    val bugReports = BugReportBuilder(context, logBuffer)

    /** Document bolkar sunana. Ek hi, taaki notification aur screen ek cheez dekhen. TTS pehli baar sunne par judta. */
    val readAloud = ReadAloud(context)

    /** Phone ke AI se saar. Ek hi, taaki "is phone par chalega?" ek baar hi poochha jaye. */
    val summarizer = DocSummarizer(appContext)

    /** Pichhli baar app atki ya memory se band hui: Android se puchh kar crash wali report me. */
    val exitReasons = ExitReasons(context, crashRecorder)

    /** Screen band hone ke baad bhi chhota background kaam poora ho, jaise tool ki ginti likhna. */
    private val appScope = CoroutineScope(SupervisorJob() + dispatchers.io)

    /** Docvue server ka pata. Khali ho to kuch nahi jata. */
    private val server = BuildConfig.SERVER_URL.trimEnd('/')
    val usage = UsageCounter(store, appScope)

    /** Debug build ginti nahi bhejta, taaki testing asli users me na jude. */
    val usagePing = UsagePing(appContext, usage, if (BuildConfig.DEBUG) "" else server, appScope)

    /** Bug report seedha server ko. Na jaye to `files/outbox` me rukti hai aur agli baar jati hai. */
    val reportSender = ReportSender(
        File(appContext.filesDir, "outbox"),
        if (server.isEmpty()) "" else "$server/report",
        appScope,
    )

    /**
     * Play par naya version: user se poochna aur app band hone par install. Play tabhi chhua jata hai jab Home
     * khule.
     */
    val appUpdater = AppUpdater(appContext)

    /**
     * Engine poore app ke liye ek baar chalu hota hai. Har screen ke band hone par connection band karne se
     * agla PDF spinner par atak jata tha.
     */
    fun warmPdfEngine() {
        if (pdfEngine == null) pdfEngine = SandboxedPdfLoader.startInitialization(appContext)
    }
}
