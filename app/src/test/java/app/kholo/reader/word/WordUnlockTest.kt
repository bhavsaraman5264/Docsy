package app.kholo.reader.word

import app.kholo.reader.convert.WordLocked
import app.kholo.reader.core.file.SafeZip
import java.io.File
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Asli password wali Office files (test resources) par. */
class WordUnlockTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun fixture(name: String): File {
        val stream = checkNotNull(WordUnlockTest::class.java.getResourceAsStream("/office/$name")) { name }
        return temp.newFile(name).apply { writeBytes(stream.use { it.readBytes() }) }
    }

    private fun newFile(suffix: String): File = File.createTempFile("unlock", suffix, temp.root)

    @Test
    fun rightPasswordGivesOpenDocx() {
        val unlocked = checkNotNull(unlockDocx(fixture("agile.docx"), "kholo123", ::newFile))
        SafeZip(unlocked).use { zip -> assertTrue(zip.text(DOCUMENT_XML)!!.contains("Agile encrypted Word body")) }
        // Nateeja ab doosre Word tools me bhi chalta hai.
        requireDocx(unlocked)
    }

    @Test
    fun wrongPasswordSaysSo() {
        assertThrows(WrongWordPassword::class.java) { unlockDocx(fixture("agile.docx"), "nope", ::newFile) }
    }

    @Test
    fun fileWithoutPasswordIsLeftAlone() {
        val plain = checkNotNull(unlockDocx(fixture("agile.docx"), "kholo123", ::newFile))
        assertNull(unlockDocx(plain, "anything", ::newFile))
    }

    @Test
    fun oldDocWithPasswordIsExplainedBeforeAskingTheRightPassword() {
        assertThrows(OldWordPassword::class.java) {
            unlockDocx(fixture("password_tika_binaryrc4.doc"), "wrong", ::newFile)
        }
    }

    @Test
    fun plainOldDocOrLockedExcelIsNotForThisTool() {
        assertThrows(NotDocx::class.java) { unlockDocx(fixture("simple.doc"), "x", ::newFile) }
        assertThrows(NotDocx::class.java) { unlockDocx(fixture("agile.xlsx"), "kholo123", ::newFile) }
    }

    @Test
    fun otherWordToolsAskToRemoveThePasswordFirst() {
        assertThrows(WordLocked::class.java) { requireDocx(fixture("agile.docx")) }
        assertThrows(NotDocx::class.java) { requireDocx(fixture("simple.doc")) }
    }
}
