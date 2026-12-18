package app.kholo.reader

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntRect
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.kholo.reader.core.AppContainer
import app.kholo.reader.core.lock.LockedAppTheme
import app.kholo.reader.core.shareUri
import app.kholo.reader.home.HomeScreen
import app.kholo.reader.home.HomeViewModel
import app.kholo.reader.open.IntentParser
import app.kholo.reader.report.ReportScreen
import app.kholo.reader.settings.LanguageStore
import app.kholo.reader.settings.SettingsScreen
import app.kholo.reader.tools.ToolKind
import app.kholo.reader.tools.ToolsActivity
import app.kholo.reader.ui.adaptive.preferHighRefreshRate
import app.kholo.reader.ui.components.IntroPage
import app.kholo.reader.ui.components.SwipeBack
import kotlinx.coroutines.delay

private const val PDF_WARMUP_DELAY_MS = 500L
private const val UPDATE_CHECK_DELAY_MS = 2500L
private const val ROUTE_FADE_MS = 180
private const val INTRO_MS = 900L
private const val INTRO_FADE_MS = 250
private const val ROUTE_HOME = "home"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_REPORT = "report"
private const val EXTRA_REPORT_CATEGORY = "report_category"
internal val OPEN_TYPES = arrayOf(
    "application/pdf",
    "text/plain",
    "text/csv",
    "text/comma-separated-values",
    "application/csv",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.ms-excel.sheet.macroEnabled.12",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "application/msword",
    "application/vnd.ms-excel",
    "application/vnd.ms-powerpoint",
)

class MainActivity : ComponentActivity() {
    private val container: AppContainer get() = (application as KholoApp).container

    /** Launch screen ke logo ki jagah, taaki intro page ka logo theek wahin bane. */
    private var splashIcon by mutableStateOf<IntRect?>(null)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LanguageStore.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        preferHighRefreshRate()
        handOverSplash()
        // PDF engine alag process me chalta hai. Screen dikhne ke baad warm karo, taaki app ka start dhima na ho.
        window.decorView.postDelayed(container::warmPdfEngine, PDF_WARMUP_DELAY_MS)
        val startCategory = intent.getStringExtra(EXTRA_REPORT_CATEGORY)
        // Widget ya app shortcut se: seedha tool, ya file chunne wala picker (neeche, picker banne ke baad).
        val quick = if (savedInstanceState == null) intent.getStringExtra(EXTRA_QUICK) else null
        ToolKind.entries.find { it.name == quick }?.let { startActivity(ToolsActivity.intent(this, it)) }
        // Naya version Play par ho to poochna. Intro ke baad, aur sirf app khulne par, rotate par nahi.
        if (savedInstanceState == null && startCategory == null) {
            window.decorView.postDelayed({ container.appUpdater.check(this) }, UPDATE_CHECK_DELAY_MS)
        }
        setContent {
            LockedAppTheme(container) {
                val firstRoute = if (startCategory != null) ROUTE_REPORT else ROUTE_HOME
                var route by rememberSaveable { mutableStateOf(firstRoute) }
                var category by rememberSaveable { mutableStateOf(startCategory ?: "other") }
                val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    uri?.let(::openPicked)
                }
                LaunchedEffect(Unit) { if (quick == QUICK_OPEN) picker.launch(OPEN_TYPES) }
                // Feedback Settings se khule to wapas Settings par, Home se khule to Home par.
                var reportBack by rememberSaveable { mutableStateOf(ROUTE_HOME) }
                val back: () -> Unit = {
                    when {
                        startCategory != null -> finish()
                        route == ROUTE_REPORT -> route = reportBack
                        else -> route = ROUTE_HOME
                    }
                }
                BackHandler(enabled = route != ROUTE_HOME, onBack = back)
                // Sirf app khulne par. Rotate ya Settings se lautne par dobara nahi.
                var intro by rememberSaveable { mutableStateOf(startCategory == null) }
                LaunchedEffect(Unit) {
                    delay(INTRO_MS)
                    intro = false
                }
                Box(Modifier.fillMaxSize()) {
                    AnimatedContent(
                        targetState = route,
                        transitionSpec = { fadeIn(tween(ROUTE_FADE_MS)) togetherWith fadeOut(tween(ROUTE_FADE_MS)) },
                        label = "route",
                    ) { shown ->
                        when (shown) {
                            ROUTE_SETTINGS -> SwipeBack(onBack = { route = ROUTE_HOME }) {
                                SettingsScreen(
                                    settings = container.settings,
                                    usage = container.usage,
                                    lock = container.appLock,
                                    onBack = { route = ROUTE_HOME },
                                    onFeedback = {
                                        category = it
                                        reportBack = ROUTE_SETTINGS
                                        route = ROUTE_REPORT
                                    },
                                )
                            }

                            ROUTE_REPORT -> ReportScreen(
                                container = container,
                                category = category,
                                onBack = back,
                            )

                            else -> {
                                val homeViewModel: HomeViewModel = viewModel(
                                    factory = viewModelFactory { initializer { HomeViewModel(container) } },
                                )
                                HomeScreen(
                                    viewModel = homeViewModel,
                                    onPickFile = { picker.launch(OPEN_TYPES) },
                                    onOpen = { open(Uri.parse(it.uri)) },
                                    onShare = { shareUri(Uri.parse(it.uri)) },
                                    onSettings = { route = ROUTE_SETTINGS },
                                    onReport = {
                                        category = "feedback"
                                        reportBack = ROUTE_HOME
                                        route = ROUTE_REPORT
                                    },
                                    onTool = { startActivity(ToolsActivity.intent(this@MainActivity, it)) },
                                    onCrashReport = {
                                        category = "crash"
                                        reportBack = ROUTE_HOME
                                        route = ROUTE_REPORT
                                    },
                                )
                            }
                        }
                    }
                    AnimatedVisibility(
                        visible = intro,
                        enter = EnterTransition.None,
                        exit = fadeOut(tween(INTRO_FADE_MS)),
                    ) {
                        IntroPage(splashIcon)
                    }
                }
            }
        }
    }

    /**
     * Android 12 se launch screen apna logo khud banati hai. Uski jagah padh kar intro page ko dete hain, aur jab
     * intro usi jagah logo bana leta hai tab launch screen hatate hain. Dono ek jaise hain, isliye badlav dikhta nahi.
     */
    private fun handOverSplash() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        splashScreen.setOnExitAnimationListener { splash ->
            splashIcon = splash.iconView?.takeIf { it.width > 0 }?.let { icon ->
                val spot = IntArray(2).also(icon::getLocationInWindow)
                IntRect(spot[0], spot[1], spot[0] + icon.width, spot[1] + icon.height)
            }
            // Ek frame Compose ke naye logo ke liye, ek uske screen par aane ke liye. Phir launch screen hatao.
            val root = window.decorView
            root.postOnAnimation { root.postOnAnimation { splash.remove() } }
        }
    }

    private fun openPicked(uri: Uri) {
        container.uriReader.keepAccess(uri)
        open(uri)
    }

    /**
     * Viewer isi app ka hai, isliye URI grant ki zaroorat nahi. Grant flag lagane par expire hua
     * WhatsApp URI yahin crash karta tha. Ab viewer khud saaf message dikhata hai.
     */
    private fun open(uri: Uri) {
        startActivity(IntentParser.internalView(this, uri))
    }

    companion object {
        /** Widget aur shortcut: [ToolKind] ka naam, ya [QUICK_OPEN]. Shortcuts XML me bhi yahi naam hai. */
        const val EXTRA_QUICK = "quick"
        const val QUICK_OPEN = "open"

        fun reportIntent(context: Context, category: String): Intent =
            Intent(context, MainActivity::class.java).putExtra(EXTRA_REPORT_CATEGORY, category)

        fun quickIntent(context: Context, quick: String): Intent =
            Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra(EXTRA_QUICK, quick)
    }
}
