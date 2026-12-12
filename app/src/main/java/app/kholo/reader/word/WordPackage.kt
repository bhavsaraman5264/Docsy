package app.kholo.reader.word

import app.kholo.reader.convert.WordLocked
import app.kholo.reader.core.file.COPY_BUFFER
import app.kholo.reader.core.file.SafeZip
import app.kholo.reader.core.file.readUpTo
import app.kholo.reader.office.OleFile
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/*
 * DOCX ek ZIP hai jisme XML aur tasveerein hain. Word ke tools isi ZIP ko padh kar nayi ZIP likhte hain:
 * koi library nahi, aur bada document bhi ek-ek hissa karke chalta hai.
 */

internal const val DOCUMENT_XML = "word/document.xml"
internal const val DOCUMENT_RELS = "word/_rels/document.xml.rels"
internal const val CONTENT_TYPES = "[Content_Types].xml"
internal const val ROOT_RELS = "_rels/.rels"

internal const val ENCRYPTION_INFO = "EncryptionInfo"
private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B)

/** Purani .doc file. Yeh tools sirf .docx par chalte hain; .doc ke liye Word to PDF hai. */
class NotDocx : IOException()

/**
 * File .docx hai? Extension par bharosa nahi: pehle bytes aur andar ka `word/document.xml` dekhte hain.
 * Password wali .docx ZIP nahi, OLE hoti hai: uske liye "pehle password hatao" wala sandesh.
 */
internal fun requireDocx(file: File) {
    if (!isZip(file)) {
        val locked = runCatching { OleFile(file).use { it.has(ENCRYPTION_INFO) } }.getOrDefault(false)
        throw if (locked) WordLocked() else NotDocx()
    }
    SafeZip(file).use { if (!it.exists(DOCUMENT_XML)) throw NotDocx() }
}

internal fun isZip(file: File): Boolean =
    file.inputStream().use { it.readUpTo(ZIP_MAGIC.size) }.contentEquals(ZIP_MAGIC)

/** Docx ke andar ki ek file ka kya karna hai. */
internal sealed interface PartChange {
    data object Keep : PartChange

    data object Drop : PartChange

    class Replace(val bytes: ByteArray) : PartChange
}

/**
 * [source] ki har file [change] se guzarti hai aur [out] me nayi ZIP banti hai. [extra] aakhir me judti hain.
 * [level] Deflater ka: chhota karne wale tool me sabse zyada, baaki me normal (tez).
 */
internal fun rewriteDocx(
    source: File,
    out: File,
    level: Int = Deflater.DEFAULT_COMPRESSION,
    extra: Map<String, ByteArray> = emptyMap(),
    change: (name: String, zip: SafeZip) -> PartChange,
) {
    SafeZip(source).use { zip ->
        ZipOutputStream(BufferedOutputStream(out.outputStream(), COPY_BUFFER)).use { output ->
            output.setLevel(level)
            for (name in zip.names()) {
                when (val decided = change(name, zip)) {
                    PartChange.Drop -> Unit
                    PartChange.Keep -> {
                        output.putNextEntry(ZipEntry(name))
                        zip.open(name)?.use { it.copyTo(output, COPY_BUFFER) }
                        output.closeEntry()
                    }
                    is PartChange.Replace -> output.put(name, decided.bytes)
                }
            }
            extra.forEach { (name, bytes) -> output.put(name, bytes) }
        }
    }
}

private fun ZipOutputStream.put(name: String, bytes: ByteArray) {
    putNextEntry(ZipEntry(name))
    write(bytes)
    closeEntry()
}

internal fun String.utf8(): ByteArray = toByteArray(Charsets.UTF_8)
