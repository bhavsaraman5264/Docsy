package app.kholo.reader.core.update

import android.app.Activity
import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import java.util.concurrent.TimeUnit

private const val PREFS = "app_update"
private const val KEY_CODE = "asked_code"
private const val KEY_AT = "asked_at"
private val ASK_AGAIN_AFTER_MS = TimeUnit.DAYS.toMillis(3)

/**
 * Play Store par naya version aaye to Play ka apna chhota "Update?" dialog dikhata hai. Download peeche hota hai,
 * aur jab user app poori band kare tab chupchaap install hota hai, taaki koi kaam beech me na kate. Purana version
 * chalate users isi se naye version par aate hain.
 *
 * Sirf Play se install hui app par chalta hai. adb ya APK wali build par Play kuch nahi batata, to kuch nahi hota.
 */
class AppUpdater(context: Context) {
    private val appContext = context.applicationContext
    private val manager: AppUpdateManager by lazy { AppUpdateManagerFactory.create(appContext) }
    private val prefs by lazy { appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }

    @Volatile
    private var downloaded = false
    private var listening = false
    private val onState = InstallStateUpdatedListener { state ->
        if (state.installStatus() == InstallStatus.DOWNLOADED) downloaded = true
    }

    /** Home khulne par. Ek hi naye version ke liye 3 din me ek baar se zyada nahi poochte. */
    fun check(activity: Activity) {
        if (!listening) {
            manager.registerListener(onState)
            listening = true
        }
        val request = manager.appUpdateInfo
        // Play na ho ya app Play se na aayi ho: chup raho, app waise hi chale.
        request.addOnFailureListener { }
        request.addOnSuccessListener { info ->
            when {
                info.installStatus() == InstallStatus.DOWNLOADED -> {
                    // Pichhli baar download hua par install nahi. User abhi bhi Home par hai (koi PDF ya tool nahi
                    // khula), to ab laga do; warna app band hone par lagega.
                    downloaded = true
                    if (activity.isOnScreen()) manager.completeUpdate()
                }

                info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE &&
                    info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) &&
                    shouldAsk(info.availableVersionCode()) &&
                    activity.isOnScreen() -> {
                    remember(info.availableVersionCode())
                    manager.startUpdateFlow(info, activity, AppUpdateOptions.defaultOptions(AppUpdateType.FLEXIBLE))
                }

                else -> Unit
            }
        }
    }

    /** App ki saari screens band ho gayin. Download ho chuka hai to ab install, user ko kuch dikhe bina. */
    fun onAllScreensClosed() {
        if (downloaded) manager.completeUpdate()
    }

    private fun Activity.isOnScreen(): Boolean =
        (this as? LifecycleOwner)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) == true

    private fun shouldAsk(code: Int): Boolean =
        prefs.getInt(KEY_CODE, -1) != code ||
            System.currentTimeMillis() - prefs.getLong(KEY_AT, 0L) > ASK_AGAIN_AFTER_MS

    private fun remember(code: Int) {
        prefs.edit().putInt(KEY_CODE, code).putLong(KEY_AT, System.currentTimeMillis()).apply()
    }
}
