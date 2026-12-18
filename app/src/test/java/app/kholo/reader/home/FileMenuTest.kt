package app.kholo.reader.home

import app.kholo.reader.core.lock.LOCK_AFTER_MS
import app.kholo.reader.core.lock.shouldLockAgain
import app.kholo.reader.recents.RecentFile
import app.kholo.reader.recents.renamedFileName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FileMenuTest {
    private fun file(name: String, size: Long, at: Long) = RecentFile("content://x/$name", name, size, "PDF", at)

    @Test
    fun sortsByNameAndSizeAndKeepsNewestAsGiven() {
        val files = listOf(file("b.pdf", 10, 3), file("A.pdf", 30, 2), file("c.pdf", 20, 1))
        assertEquals(files, sortedFiles(files, FileSort.Newest))
        assertEquals(listOf("A.pdf", "b.pdf", "c.pdf"), sortedFiles(files, FileSort.Name).map { it.name })
        assertEquals(listOf("A.pdf", "c.pdf", "b.pdf"), sortedFiles(files, FileSort.Size).map { it.name })
    }

    @Test
    fun renameKeepsTheExtensionAndCleansTheName() {
        assertEquals("Bill march.pdf", renamedFileName("scan.pdf", "Bill march"))
        assertEquals("Bill.pdf", renamedFileName("scan.pdf", "Bill.pdf"))
        assertEquals("a_b.docx", renamedFileName("old.docx", "a/b"))
        assertEquals("बिल.pdf", renamedFileName("x.pdf", "बिल"))
        // Folder ke bahar jaane wala naam bhi bas ek saaf naam ban jata hai.
        assertEquals("_.pdf", renamedFileName("x.pdf", "../.."))
        assertNull(renamedFileName("x.pdf", "   "))
    }

    @Test
    fun lockComesBackOnlyAfterBeingAwayLong() {
        assertFalse(shouldLockAgain(enabled = true, awayMs = 5_000))
        assertTrue(shouldLockAgain(enabled = true, awayMs = LOCK_AFTER_MS + 1))
        assertFalse(shouldLockAgain(enabled = false, awayMs = LOCK_AFTER_MS + 1))
    }
}
