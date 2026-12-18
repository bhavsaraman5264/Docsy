package app.kholo.reader.core.lock

import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val PREFS = "app_lock"
private const val KEY_ON = "on"

/** Itni der bahar rehne ke baad wapas aane par phir se fingerprint ya PIN. File picker jaisi chhoti der me nahi. */
internal const val LOCK_AFTER_MS = 60_000L

/**
 * App lock: chalu ho to Docvue khulte hi (Home, tool ya WhatsApp se aayi PDF) phone ka fingerprint ya PIN.
 * Setting SharedPreferences me, taaki pehle frame se hi pata ho ki chhupana hai. Koi password app me nahi rakhte:
 * pehchan phone ka apna lock karta hai.
 */
class AppLock(context: Context) : Application.ActivityLifecycleCallbacks {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val keyguard = context.getSystemService(KeyguardManager::class.java)
    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ON, false))
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()
    private val _locked = MutableStateFlow(_enabled.value)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()
    private var started = 0
    private var hiddenAt = 0L

    /** Phone par screen lock laga ho tabhi lock ho sakta hai, warna user bahar hi atak jata. */
    val canLock: Boolean get() = keyguard?.isDeviceSecure == true

    fun setEnabled(on: Boolean) {
        prefs.edit { putBoolean(KEY_ON, on) }
        _enabled.value = on
        if (!on) _locked.value = false
    }

    fun unlock() {
        _locked.value = false
    }

    override fun onActivityStarted(activity: Activity) {
        val away = SystemClock.elapsedRealtime() - hiddenAt
        if (started++ == 0 && hiddenAt > 0L && shouldLockAgain(_enabled.value, away)) _locked.value = true
    }

    override fun onActivityStopped(activity: Activity) {
        if (--started == 0) hiddenAt = SystemClock.elapsedRealtime()
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

    override fun onActivityResumed(activity: Activity) = Unit

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    override fun onActivityDestroyed(activity: Activity) = Unit
}

internal fun shouldLockAgain(enabled: Boolean, awayMs: Long): Boolean = enabled && awayMs > LOCK_AFTER_MS
