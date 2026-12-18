package app.kholo.reader.tools

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Ginti ki had, taaki number kabhi overflow na ho. */
internal const val MAX_TOOL_USES = 9_999

private fun useKey(kind: ToolKind) = intPreferencesKey("tool_use_${kind.name}")

/**
 * Is phone par kaunsa tool kitni baar poora chala, taaki Tools tab har section me zyada chalne wale tool pehle
 * dikhaye. Sirf phone me rehta hai, server ko kabhi nahi jata. Bhejne wali ginti
 * ([app.kholo.reader.core.usage.UsageCounter]) alag hai aur bhejte hi ghat jati hai.
 */
class ToolUse(private val store: DataStore<Preferences>, private val scope: CoroutineScope) {
    val counts: Flow<Map<ToolKind, Int>> = store.data
        .map { prefs -> ToolKind.entries.mapNotNull { kind -> prefs[useKey(kind)]?.let { kind to it } }.toMap() }
        .distinctUntilChanged()

    /** Tool ka kaam poora hone par. Background me likhta hai, kaam ki screen ko nahi rokta. */
    fun record(kind: ToolKind) {
        scope.launch {
            store.edit { prefs ->
                val key = useKey(kind)
                prefs[key] = ((prefs[key] ?: 0) + 1).coerceAtMost(MAX_TOOL_USES)
            }
        }
    }
}

/** Zyada chalne wala pehle. Barabar ginti par wahi order jo [ToolKind] me hai (sort stable hai). */
internal fun orderedByUse(tools: List<ToolKind>, uses: Map<ToolKind, Int>): List<ToolKind> =
    if (uses.isEmpty()) tools else tools.sortedByDescending { uses[it] ?: 0 }
