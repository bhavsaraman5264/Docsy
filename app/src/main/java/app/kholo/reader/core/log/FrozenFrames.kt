package app.kholo.reader.core.log

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.view.FrameMetrics
import android.view.Window

private const val FROZEN_MS = 700L
private const val NANOS_IN_MS = 1_000_000L

/**
 * Har khuli screen ke frame dekhta hai. Jo frame 700 ms se zyada atka (Android vitals ka "frozen frame"), woh report
 * ke events me likha jata hai. Isse problem report me dikhta hai ki app kahan aur kitni der atki, bhale user ne
 * kuch na likha ho. Polling nahi hai: Android har frame ke baad khud batata hai, aur jaanch alag thread par hoti hai.
 */
class FrozenFrames : Application.ActivityLifecycleCallbacks {
    private val handler by lazy { Handler(HandlerThread("frozen-frames").apply { start() }.looper) }
    private val listeners = HashMap<Activity, Window.OnFrameMetricsAvailableListener>()

    override fun onActivityStarted(activity: Activity) {
        val screen = activity.javaClass.simpleName
        val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
            // Screen ka pehla frame layout banata hai, woh lamba hona normal hai.
            if (metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L) return@OnFrameMetricsAvailableListener
            val millis = metrics.getMetric(FrameMetrics.TOTAL_DURATION) / NANOS_IN_MS
            if (millis >= FROZEN_MS) AppLog.w(LogTag.PERF) { "screen froze $millis ms on $screen" }
        }
        activity.window.addOnFrameMetricsAvailableListener(listener, handler)
        listeners[activity] = listener
    }

    override fun onActivityStopped(activity: Activity) {
        val listener = listeners.remove(activity) ?: return
        try {
            activity.window.removeOnFrameMetricsAvailableListener(listener)
        } catch (_: IllegalArgumentException) {
            // Window pehle hi chhod chuki thi.
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

    override fun onActivityResumed(activity: Activity) = Unit

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    override fun onActivityDestroyed(activity: Activity) = Unit
}
