package app.kholo.reader.core.usage

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import app.kholo.reader.tools.ToolKind
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Memory me DataStore. Asli file wala DataStore Windows JVM par doosri baar likhte waqt rename par girta hai
 * (Windows maujooda file ke upar rename nahi karta). Android par yeh dikkat nahi, isliye test me yahi kaafi hai.
 */
private class MemoryStore : DataStore<Preferences> {
    private val state = MutableStateFlow(emptyPreferences())
    private val lock = Mutex()
    override val data: Flow<Preferences> = state

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
        lock.withLock { transform(state.value).also { state.value = it } }
}

/** Server tak sirf tay chabiyan jayen, aur koi file ka naam ya ID kabhi na jaye. */
class UsageReportTest {
    private val day = LocalDate.of(2026, 11, 28)

    @Test
    fun reportCarriesOnlyFixedKeys() {
        val report = UsageReport(
            day = "2026-11-28",
            version = "0.1.0",
            language = "hi",
            firstThisMonth = true,
            firstThisWeek = false,
            tools = mapOf(ToolKind.Compress to 3, ToolKind.Merge to 1),
        )
        val json = JSONObject(report.toJson())

        assertEquals(setOf("d", "v", "l", "m", "w", "t"), json.keys().asSequence().toSet())
        assertEquals("2026-11-28", json.getString("d"))
        assertEquals("0.1.0", json.getString("v"))
        assertEquals("hi", json.getString("l"))
        assertTrue(json.getBoolean("m"))
        assertFalse(json.getBoolean("w"))
        val tools = json.getJSONObject("t")
        assertEquals(setOf("Compress", "Merge"), tools.keys().asSequence().toSet())
        assertEquals(3, tools.getInt("Compress"))
    }

    @Test
    fun strangeTextNeverLeaks() {
        val report = UsageReport("2026-11-28", "0.1.0\",\"name\":\"bill.pdf", "ta", false, true, emptyMap())
        val json = JSONObject(report.toJson())

        assertEquals(setOf("d", "v", "l", "m", "w", "t"), json.keys().asSequence().toSet())
        assertFalse(json.getString("v").contains('"'))
        assertEquals("en", json.getString("l"))
    }

    @Test
    fun biggestReportFitsServerLimit() {
        val all = ToolKind.entries.associateWith { MAX_TOOL_COUNT + 50 }
        val json = UsageReport("2026-11-28", "10.20.30-beta", "en", true, true, all).toJson()

        assertTrue("size ${json.length}", json.toByteArray().size < 1024)
        assertEquals(MAX_TOOL_COUNT, JSONObject(json).getJSONObject("t").getInt("Compress"))
    }

    @Test
    fun countsGoOnceAndLeftoverWaits() = runTest {
        val counter = UsageCounter(MemoryStore(), backgroundScope)
        counter.add(ToolKind.Compress)
        counter.add(ToolKind.Compress)
        counter.add(ToolKind.Scan)

        val first = counter.reportFor(day, "0.1.0", "en")
        assertNotNull(first)
        assertEquals(mapOf(ToolKind.Compress to 2, ToolKind.Scan to 1), first!!.tools)
        assertTrue(first.firstThisMonth)
        assertTrue(first.firstThisWeek)

        // Bhejte waqt ek aur tool chala: woh agli report me jaye.
        counter.add(ToolKind.Compress)
        counter.markSent(first)
        assertNull("same day sends once", counter.reportFor(day, "0.1.0", "en"))

        val next = counter.reportFor(day.plusDays(1), "0.1.0", "en")
        assertEquals(mapOf(ToolKind.Compress to 1), next!!.tools)
        assertFalse("same month", next.firstThisMonth)
        assertFalse("Sunday is the same week", next.firstThisWeek)

        counter.markSent(next)
        val monday = counter.reportFor(LocalDate.of(2026, 11, 30), "0.1.0", "en")!!
        assertTrue("Monday starts a new week", monday.firstThisWeek)
        assertFalse(monday.firstThisMonth)
        assertTrue("new month", counter.reportFor(LocalDate.of(2026, 12, 1), "0.1.0", "en")!!.firstThisMonth)
    }

    @Test
    fun switchedOffSendsNothingAndForgets() = runTest {
        val counter = UsageCounter(MemoryStore(), backgroundScope)
        counter.add(ToolKind.Merge)
        counter.setSharing(false)
        counter.add(ToolKind.Merge)

        assertNull(counter.reportFor(day, "0.1.0", "en"))

        counter.setSharing(true)
        assertEquals(emptyMap<ToolKind, Int>(), counter.reportFor(day, "0.1.0", "en")!!.tools)
    }
}
