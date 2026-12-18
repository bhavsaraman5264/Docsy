package app.kholo.reader.table

import app.kholo.reader.convert.WordLocked
import app.kholo.reader.core.file.SafeZip
import app.kholo.reader.core.file.readUpTo
import app.kholo.reader.office.OfficeContent
import app.kholo.reader.office.OfficeFile
import app.kholo.reader.office.OleResult
import app.kholo.reader.office.UnsupportedOffice
import app.kholo.reader.table.csv.CsvIndexSource
import app.kholo.reader.table.csv.CsvSniffer
import app.kholo.reader.table.xls.XlsSource
import app.kholo.reader.table.xls.XlsWorkbook
import app.kholo.reader.table.xlsx.SharedStringsFile
import app.kholo.reader.table.xlsx.XlsxPackage
import app.kholo.reader.table.xlsx.XlsxSqliteSource
import app.kholo.reader.table.xlsx.XlsxStyles
import java.io.File
import kotlinx.coroutines.CoroutineScope

private const val SAMPLE_BYTES = 64 * 1024
private const val MAGIC_BYTES = 4
private const val ZIP_FIRST = 0x50.toByte()
private const val ZIP_SECOND = 0x4B.toByte()
private const val OLE_FIRST = 0xD0.toByte()
private const val OLE_SECOND = 0xCF.toByte()

/**
 * Excel (XLSX, XLS) ya CSV file ko [TableSource] banata hai, bina screen ke: tools isse padhte hain. Extension par
 * bharosa nahi, pehle bytes dekhte hain. Viewer ka [GridViewModel] apna alag rasta rakhta hai.
 */
internal object TableFiles {
    fun open(file: File, newFile: (String) -> File, scope: CoroutineScope): TableSource {
        val head = file.inputStream().use { it.readUpTo(MAGIC_BYTES) }
        return when {
            head.size >= 2 && head[0] == ZIP_FIRST && head[1] == ZIP_SECOND -> openXlsx(file, newFile, scope)
            head.size >= 2 && head[0] == OLE_FIRST && head[1] == OLE_SECOND -> openXls(file, newFile)
            else -> openCsv(file, newFile, scope)
        }
    }

    private fun openXlsx(file: File, newFile: (String) -> File, scope: CoroutineScope): TableSource {
        val zip = SafeZip(file)
        var opened = false
        try {
            val workbook = XlsxPackage.read(zip)
            val styles = XlsxStyles.read(zip)
            val strings = SharedStringsFile.read(zip, newFile(".bin"))
            return XlsxSqliteSource(zip, workbook, strings, styles, newFile(".db"), scope).also { opened = true }
        } finally {
            if (!opened) zip.close()
        }
    }

    /** [OfficeFile] di hui file mita deta hai, isliye copy dete hain. */
    private fun openXls(file: File, newFile: (String) -> File): TableSource {
        val copy = newFile(".xls")
        file.copyTo(copy, overwrite = true)
        return when (val result = OfficeFile(newFile).open(copy)) {
            is OleResult.Ready -> {
                val sheet = result.document.content as? OfficeContent.Sheet ?: throw UnsupportedOffice()
                XlsSource(XlsWorkbook(sheet.workbook))
            }
            is OleResult.Locked, OleResult.PasswordUnsupported -> {
                (result as? OleResult.Locked)?.lock?.close()
                throw WordLocked()
            }
        }
    }

    /** UTF-16 CSV ek baar UTF-8 me, taaki indexer ek hi tarah padhe. */
    private fun openCsv(file: File, newFile: (String) -> File, scope: CoroutineScope): TableSource {
        var format = CsvSniffer.sniff(file.inputStream().use { it.readUpTo(SAMPLE_BYTES) })
        var data = file
        if (format.utf16) {
            data = newFile(".csv")
            file.inputStream().use { stream ->
                stream.skip(format.start)
                stream.reader(format.charset).use { reader -> data.writer(Charsets.UTF_8).use { reader.copyTo(it) } }
            }
            format = CsvSniffer.sniff(data.inputStream().use { it.readUpTo(SAMPLE_BYTES) })
        }
        return CsvIndexSource(data, format, scope)
    }
}
