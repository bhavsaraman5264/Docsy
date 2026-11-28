package app.kholo.reader.core.usage

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.kholo.reader.tools.ToolKind
import java.time.DayOfWeek
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val SHARE_KEY = booleanPreferencesKey("usage_share")
private val SENT_DAY_KEY = stringPreferencesKey("usage_sent_day")
private val SENT_MONTH_KEY = stringPreferencesKey("usage_sent_month")
private val SENT_WEEK_KEY = stringPreferencesKey("usage_sent_week")

/** Hafte bhar offline rahe to bhi ginti had me rahe. Server bhi isse badi ginti nahi maanta. */
internal const val MAX_TOOL_COUNT = 999

private fun toolKey(kind: ToolKind) = intPreferencesKey("usage_tool_${kind.name}")

private fun monthOf(day: String) = day.take("yyyy-MM".length)

/** Hafta somvar se shuru. Server bhi yahi somvar ki tareekh nikalta hai. */
private fun weekOf(day: String) = LocalDate.parse(day).with(DayOfWeek.MONDAY).toString()

/**
 * Sirf ginti, phone me hi: kaunsa tool kitni baar chala, aur aaj ki report gayi ya nahi.
 * File ka naam, phone ki ID ya samay kuch nahi rakhta. Settings me band karte hi bachi ginti mit jati hai.
 */
class UsageCounter(private val store: DataStore<Preferences>, private val scope: CoroutineScope) {
    /** Default chalu. User Settings me band kar sakta hai. */
    val sharing: Flow<Boolean> = store.data.map { it[SHARE_KEY] ?: true }

    suspend fun setSharing(on: Boolean) {
        store.edit { prefs ->
            prefs[SHARE_KEY] = on
            if (!on) ToolKind.entries.forEach { prefs.remove(toolKey(it)) }
        }
    }

    /** Tool ka kaam poora hone par. Background me likhta hai, kaam ki screen ko nahi rokta. */
    fun count(kind: ToolKind) {
        scope.launch { add(kind) }
    }

    internal suspend fun add(kind: ToolKind) {
        store.edit { prefs ->
            if (prefs[SHARE_KEY] == false) return@edit
            val key = toolKey(kind)
            prefs[key] = ((prefs[key] ?: 0) + 1).coerceAtMost(MAX_TOOL_COUNT)
        }
    }

    /** Aaj ki report. Null jab user ne band kiya ho ya aaj ki report pahunch chuki ho. */
    suspend fun reportFor(today: LocalDate, version: String, language: String): UsageReport? {
        val prefs = store.data.first()
        if (prefs[SHARE_KEY] == false) return null
        val day = today.toString()
        if (prefs[SENT_DAY_KEY] == day) return null
        val tools = ToolKind.entries.mapNotNull { kind ->
            prefs[toolKey(kind)]?.takeIf { it > 0 }?.let { kind to it }
        }.toMap()
        return UsageReport(
            day = day,
            version = version,
            language = language,
            firstThisMonth = prefs[SENT_MONTH_KEY] != monthOf(day),
            firstThisWeek = prefs[SENT_WEEK_KEY] != weekOf(day),
            tools = tools,
        )
    }

    /** Report pahunch gayi. Bhejte waqt jo tool chala, uski ginti bachi rehti hai aur agli baar jati hai. */
    suspend fun markSent(report: UsageReport) {
        store.edit { prefs ->
            prefs[SENT_DAY_KEY] = report.day
            prefs[SENT_MONTH_KEY] = monthOf(report.day)
            prefs[SENT_WEEK_KEY] = weekOf(report.day)
            report.tools.forEach { (kind, sent) ->
                val key = toolKey(kind)
                val left = (prefs[key] ?: 0) - sent
                if (left > 0) prefs[key] = left else prefs.remove(key)
            }
        }
    }
}
