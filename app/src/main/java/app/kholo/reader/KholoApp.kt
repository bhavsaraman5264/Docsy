package app.kholo.reader

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Process
import app.kholo.reader.core.AppContainer
import app.kholo.reader.core.log.AppLog
import app.kholo.reader.core.log.FrozenFrames
import app.kholo.reader.core.log.LogLevel
import app.kholo.reader.core.log.RingBufferTree
import app.kholo.reader.debug.DebugHooksImpl
import app.kholo.reader.report.CrashRecorder
import app.kholo.reader.report.ReportFormat

private const val REPORT_EVENT_CAPACITY = 200

class KholoApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // PDF viewer ki service (androidx.pdf) alag band process me chalti hai, jahan files aur SharedPreferences
        // mana hain. Wahan app ka kuch nahi chahiye, aur kuch chalaya to service hi gir jati hai.
        if (Process.isIsolated()) return
        // Bug report ke liye safe events. `d` isme nahi jata.
        val reportBuffer = RingBufferTree(REPORT_EVENT_CAPACITY, LogLevel.I)
        val hooks = DebugHooksImpl()
        AppLog.plant(reportBuffer, hooks.logTree)
        hooks.onAppCreate(this)
        val crashRecorder = CrashRecorder(this) {
            reportBuffer.snapshot().map(ReportFormat::eventLine)
        }.also { it.install() }
        container = AppContainer(this, reportBuffer, crashRecorder)
        // Pichhli baar band ho gaye viewer ki temp files na bachen.
        container.tempFiles.let { temp -> Thread { temp.clearAll() }.start() }
        // Koi bhi screen khule, Home ho ya WhatsApp se seedha PDF: din ki report ka mauka, aur pichhli baar
        // na ja payi bug report bhi ab chali jaye.
        registerActivityLifecycleCallbacks(
            AppScreens(
                onShown = {
                    container.usagePing.onAppShown()
                    container.reportSender.sendPending()
                },
                // Saari screens band: koi tool ya PDF beech me nahi, to downloaded update ab chupchaap lag sakta hai.
                onAllClosed = { container.appUpdater.onAllScreensClosed() },
            ),
        )
        registerActivityLifecycleCallbacks(container.appLock)
        // 700 ms se lamba atka frame report ke events me, taaki pata chale app kahan atki.
        registerActivityLifecycleCallbacks(FrozenFrames())
    }
}

/** "Koi screen dikhi" aur "app ki saari screens band ho gayin". Rotate hone par band hona nahi ginte. */
private class AppScreens(
    private val onShown: () -> Unit,
    private val onAllClosed: () -> Unit,
) : Application.ActivityLifecycleCallbacks {
    private var open = 0

    override fun onActivityStarted(activity: Activity) = onShown()

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        open++
    }

    override fun onActivityDestroyed(activity: Activity) {
        open--
        if (open == 0 && !activity.isChangingConfigurations) onAllClosed()
    }

    override fun onActivityResumed(activity: Activity) = Unit

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivityStopped(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
}
