package app.kholo.reader.core.file

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileLimitsTest {
    @get:Rule
    val temp = TemporaryFolder()

    /** Kabhi khatam na hone wali stream, jaise `/dev/zero`. */
    private object Endless : InputStream() {
        override fun read(): Int = 0

        override fun read(b: ByteArray, off: Int, len: Int): Int = len
    }

    private object Sink : OutputStream() {
        override fun write(b: Int) = Unit

        override fun write(b: ByteArray, off: Int, len: Int) = Unit
    }

    @Test
    fun endlessStreamStopsAtTheLimit() {
        assertThrows(SafeZip.TooBig::class.java) { Endless.copyCapped(Sink, max = 1L shl 20) }
    }

    @Test
    fun smallStreamCopiesWhole() {
        val out = ByteArrayOutputStream()
        val copied = ByteArray(1000) { it.toByte() }.inputStream().copyCapped(out, max = 1000)
        assertEquals(1000L, copied)
        assertEquals(1000, out.size())
    }

    @Test
    fun spaceIsCheckedWhileCopyingABigStream() {
        var checks = 0
        assertThrows(TempFiles.OutOfSpace::class.java) {
            Endless.copyCapped(Sink, max = Long.MAX_VALUE) { if (++checks == 2) throw TempFiles.OutOfSpace() }
        }
        assertEquals(2, checks)
    }

    @Test
    fun oneHugeEntryInsideAZipIsRefused() {
        val file = File(temp.root, "bomb.docx")
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("word/document.xml"))
            val chunk = ByteArray(1 shl 20)
            repeat((MAX_ENTRY_BYTES shr 20) + 1) { zip.write(chunk) }
            zip.closeEntry()
        }
        SafeZip(file).use { zip -> assertThrows(SafeZip.TooBig::class.java) { zip.text("word/document.xml") } }
    }
}
