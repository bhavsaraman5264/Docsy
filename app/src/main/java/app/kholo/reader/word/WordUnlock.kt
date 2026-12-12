package app.kholo.reader.word

import app.kholo.reader.core.file.SafeZip
import app.kholo.reader.office.OfficeContent
import app.kholo.reader.office.OfficeFile
import app.kholo.reader.office.OleFile
import app.kholo.reader.office.OleResult
import java.io.File
import java.io.IOException

/** Password galat. */
class WrongWordPassword : IOException()

/** Purani .doc ka password: use khol to sakte hain, par bina password ki .doc likhna hum nahi karte. */
class OldWordPassword : IOException()

/**
 * Password wali .docx kholkar bina password ki .docx. Nateeja: nayi file, ya null jab file par password tha hi nahi.
 * Purani .doc ka password ho to password poochhne se pehle hi saaf sandesh. [newFile] ki temp files bulane wala mitata.
 */
internal fun unlockDocx(source: File, password: String, newFile: (String) -> File): File? {
    if (isZip(source)) {
        requireDocx(source)
        return null
    }
    return lockedWord(source, newFile).lock.use { lock -> wordFrom(lock.unlock(password)?.content) }
}

/** Naye zamane ki password wali Office file ka taala. Purani .doc ya koi aur file ho to saaf galti. */
private fun lockedWord(source: File, newFile: (String) -> File): OleResult.Locked {
    val modern = try {
        OleFile(source).use { it.has(ENCRYPTION_INFO) }
    } catch (_: IOException) {
        null
    }
    if (modern != true) throw if (modern == false && isLockedLegacy(source, newFile)) OldWordPassword() else NotDocx()
    return OfficeFile(newFile).open(copyOf(source, newFile)) as? OleResult.Locked ?: throw NotDocx()
}

/** Khuli hui file Word ki hi ho. Password wali Excel ya PowerPoint: yeh tool sirf Word ka hai. */
private fun wordFrom(content: OfficeContent?): File {
    content ?: throw WrongWordPassword()
    val unlocked = (content as? OfficeContent.Package)?.file
    if (unlocked == null || !SafeZip(unlocked).use { it.exists(DOCUMENT_XML) }) {
        unlocked?.delete()
        throw NotDocx()
    }
    return unlocked
}

/** Purani .doc jispar password hai? (Bina password ki .doc ke liye "Word to PDF" wala sandesh.) */
private fun isLockedLegacy(source: File, newFile: (String) -> File): Boolean =
    when (val opened = OfficeFile(newFile).open(copyOf(source, newFile))) {
        is OleResult.Ready -> false
        is OleResult.Locked -> true.also { opened.lock.close() }
        OleResult.PasswordUnsupported -> true
    }

/** OfficeFile di hui file khud mita deta hai, isliye copy. */
private fun copyOf(source: File, newFile: (String) -> File): File =
    newFile(".doc").also { source.copyTo(it, overwrite = true) }
