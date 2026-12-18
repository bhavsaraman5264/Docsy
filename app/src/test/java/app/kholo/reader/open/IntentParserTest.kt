package app.kholo.reader.open

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntentParserTest {
    private val own = "app.docvue.reader.files"

    @Test
    fun outsideAppsCanOnlySendOtherAppsContentLinks() {
        assertTrue(isAllowedSource("content", "com.whatsapp.provider.media", own, internal = false))
        assertFalse(isAllowedSource("file", null, own, internal = false))
        assertFalse(isAllowedSource("content", own, own, internal = false))
        assertFalse(isAllowedSource("http", "example.com", own, internal = false))
        assertFalse(isAllowedSource(null, null, own, internal = false))
    }

    @Test
    fun docvueItselfCanOpenItsOwnFilesAndScans() {
        assertTrue(isAllowedSource("content", own, own, internal = true))
        assertTrue(isAllowedSource("file", null, own, internal = true))
        assertFalse(isAllowedSource("http", "example.com", own, internal = true))
    }
}
