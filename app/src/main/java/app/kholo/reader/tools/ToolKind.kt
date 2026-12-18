package app.kholo.reader.tools

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import app.kholo.reader.R
import app.kholo.reader.ui.theme.ToolTone

private const val DOC_MIME = "application/msword"

/** Kuch file managers Word file ko sirf "binary" batate hain. Asli pehchan file ke bytes se hoti hai. */
private const val ANY_BINARY_MIME = "application/octet-stream"

enum class ToolInputType(val suffix: String, val label: String, val mimes: Array<String>) {
    Pdf(".pdf", "PDF", arrayOf(PDF_MIME)),
    Word(".docx", "DOC", arrayOf(DOCX_MIME, DOC_MIME, ANY_BINARY_MIME)),
    Text(".txt", "TXT", arrayOf("text/plain")),
    Image(".jpg", "JPG", arrayOf("image/*")),
    Sheet(".xlsx", "XLS", arrayOf(XLSX_MIME, "application/vnd.ms-excel", "text/csv", "text/*", ANY_BINARY_MIME)),
    Slides(".pptx", "PPT", arrayOf(PPTX_MIME, "application/vnd.ms-powerpoint", ANY_BINARY_MIME)),
}

/** [tone] us section ke panel aur icons ka rang, taaki rang dekh kar hi section pehchana jaye. */
enum class ToolGroup(@param:StringRes val title: Int, val tone: ToolTone) {
    Pdf(R.string.tools_group_pdf, ToolTone.Red),
    Convert(R.string.tools_group_convert, ToolTone.Teal),
    Word(R.string.tools_group_word, ToolTone.Blue),
    Photo(R.string.tools_group_photo, ToolTone.Green),
}

/** Yahan ka order hi Tools tab ka order hai. Row ka akela aakhri tool poori chaudai leta hai. */
enum class ToolKind(
    @param:StringRes val title: Int,
    @param:StringRes val hint: Int,
    @param:DrawableRes val icon: Int,
    val group: ToolGroup,
    val input: ToolInputType = ToolInputType.Pdf,
) {
    Compress(R.string.tool_compress, R.string.tool_compress_hint, R.drawable.ic_compress, ToolGroup.Pdf),
    Merge(R.string.tool_merge, R.string.tool_merge_hint, R.drawable.ic_merge, ToolGroup.Pdf),
    Split(R.string.tool_split, R.string.tool_split_hint, R.drawable.ic_cut, ToolGroup.Pdf),
    Extract(R.string.tool_extract, R.string.tool_extract_hint, R.drawable.ic_extract, ToolGroup.Pdf),
    Lock(R.string.tool_lock, R.string.tool_lock_hint, R.drawable.ic_lock, ToolGroup.Pdf),
    Unlock(R.string.tool_unlock, R.string.tool_unlock_hint, R.drawable.ic_lock_open, ToolGroup.Pdf),
    Sign(R.string.tool_sign, R.string.tool_sign_hint, R.drawable.ic_sign, ToolGroup.Pdf),
    FillForm(R.string.tool_fill_form, R.string.tool_fill_form_hint, R.drawable.ic_form, ToolGroup.Pdf),
    EditPdf(R.string.tool_edit_pdf, R.string.tool_edit_pdf_hint, R.drawable.ic_edit, ToolGroup.Pdf),
    HideDetails(R.string.tool_hide, R.string.tool_hide_hint, R.drawable.ic_hide, ToolGroup.Pdf),
    Organize(R.string.tool_organize, R.string.tool_organize_hint, R.drawable.ic_swap, ToolGroup.Pdf),
    Watermark(R.string.tool_watermark, R.string.tool_watermark_hint, R.drawable.ic_watermark, ToolGroup.Pdf),
    RemoveWatermark(
        R.string.tool_remove_watermark,
        R.string.tool_remove_watermark_hint,
        R.drawable.ic_watermark,
        ToolGroup.Pdf,
    ),
    PageNumbers(R.string.tool_page_numbers, R.string.tool_page_numbers_hint, R.drawable.ic_numbers, ToolGroup.Pdf),
    Repair(R.string.tool_repair, R.string.tool_repair_hint, R.drawable.ic_check, ToolGroup.Pdf),
    Flatten(R.string.tool_flatten, R.string.tool_flatten_hint, R.drawable.ic_layers, ToolGroup.Pdf),
    PageSize(R.string.tool_page_size, R.string.tool_page_size_hint, R.drawable.ic_crop, ToolGroup.Pdf),
    Compare(R.string.tool_compare, R.string.tool_compare_hint, R.drawable.ic_compare, ToolGroup.Pdf),
    PdfToWord(R.string.tool_pdf_to_word, R.string.tool_pdf_to_word_hint, R.drawable.ic_description, ToolGroup.Convert),
    WordToPdf(
        R.string.tool_word_to_pdf,
        R.string.tool_word_to_pdf_hint,
        R.drawable.ic_description,
        ToolGroup.Convert,
        ToolInputType.Word,
    ),
    TextToPdf(
        R.string.tool_text_to_pdf,
        R.string.tool_text_to_pdf_hint,
        R.drawable.ic_description,
        ToolGroup.Convert,
        ToolInputType.Text,
    ),
    Text(R.string.tool_text, R.string.tool_text_hint, R.drawable.ic_description, ToolGroup.Convert),
    ExcelToPdf(
        R.string.tool_excel_to_pdf,
        R.string.tool_excel_to_pdf_hint,
        R.drawable.ic_table,
        ToolGroup.Convert,
        ToolInputType.Sheet,
    ),
    PdfToExcel(R.string.tool_pdf_to_excel, R.string.tool_pdf_to_excel_hint, R.drawable.ic_table, ToolGroup.Convert),
    PptToPdf(
        R.string.tool_ppt_to_pdf,
        R.string.tool_ppt_to_pdf_hint,
        R.drawable.ic_slides,
        ToolGroup.Convert,
        ToolInputType.Slides,
    ),
    PdfToPpt(R.string.tool_pdf_to_ppt, R.string.tool_pdf_to_ppt_hint, R.drawable.ic_slides, ToolGroup.Convert),
    ScanToWord(
        R.string.tool_scan_to_word,
        R.string.tool_scan_to_word_hint,
        R.drawable.ic_camera,
        ToolGroup.Word,
        ToolInputType.Image,
    ),
    CompressWord(R.string.tool_compress_word, R.string.tool_compress_word_hint, R.drawable.ic_compress),
    MergeWord(R.string.tool_merge_word, R.string.tool_merge_word_hint, R.drawable.ic_merge),
    WordToImages(R.string.tool_word_to_jpg, R.string.tool_word_to_jpg_hint, R.drawable.ic_image),
    ReplaceWord(R.string.tool_replace_word, R.string.tool_replace_word_hint, R.drawable.ic_search),
    UnlockWord(R.string.tool_unlock_word, R.string.tool_unlock_word_hint, R.drawable.ic_lock_open),
    CleanWord(R.string.tool_clean_word, R.string.tool_clean_word_hint, R.drawable.ic_clean),
    Scan(R.string.tool_scan, R.string.tool_scan_hint, R.drawable.ic_camera, ToolGroup.Photo, ToolInputType.Image),
    CleanScan(
        R.string.tool_clean_scan,
        R.string.tool_clean_scan_hint,
        R.drawable.ic_clean,
        ToolGroup.Photo,
    ),
    IdCard(
        R.string.tool_id_card,
        R.string.tool_id_card_hint,
        R.drawable.ic_id_card,
        ToolGroup.Photo,
        ToolInputType.Image,
    ),
    Photos(
        R.string.tool_photos,
        R.string.tool_photos_hint,
        R.drawable.ic_image,
        ToolGroup.Photo,
        ToolInputType.Image,
    ),
    PdfToImages(R.string.tool_pdf_to_jpg, R.string.tool_pdf_to_jpg_hint, R.drawable.ic_image, ToolGroup.Photo),
    ShrinkPhoto(
        R.string.tool_shrink_photo,
        R.string.tool_shrink_photo_hint,
        R.drawable.ic_compress,
        ToolGroup.Photo,
        ToolInputType.Image,
    ),
    ImageTools(
        R.string.tool_image_tools,
        R.string.tool_image_tools_hint,
        R.drawable.ic_crop,
        ToolGroup.Photo,
        ToolInputType.Image,
    ),
    QrScan(R.string.tool_qr, R.string.tool_qr_hint, R.drawable.ic_qr, ToolGroup.Photo, ToolInputType.Image),
    ;

    /** Word file lene wala Word tool. */
    constructor(@StringRes title: Int, @StringRes hint: Int, @DrawableRes icon: Int) :
        this(title, hint, icon, ToolGroup.Word, ToolInputType.Word)

    val multipleInputs: Boolean
        get() = this == Photos ||
            this == Scan ||
            this == Merge ||
            this == IdCard ||
            this == ScanToWord ||
            this == MergeWord ||
            this == Compare ||
            this == ImageTools

    /** Kai file chun kar jodne wale tools: file picker ek saath kai file deta hai. */
    val joinsFiles: Boolean get() = this == Merge || this == MergeWord || this == Compare

    /** ID card ke do hi hisse hain. Photos me bhi had hai, taaki 500 photo ek saath memory me na aayen. */
    val maxInputs: Int
        get() = when (this) {
            IdCard, Compare -> ID_CARD_SIDES
            Photos, Scan, ScanToWord, ImageTools -> MAX_PHOTOS
            else -> Int.MAX_VALUE
        }

    /** Camera ya scanner ki photo ka naam temp file ka hota hai, woh user ko nahi dikhana. */
    val fixedName: String?
        get() = when (this) {
            Scan -> "scan"
            IdCard -> "id-card"
            ScanToWord -> "scan-text"
            else -> null
        }

    /** Photo se bani PDF ka naam pehli photo ka text padh kar, jaise "Aadhaar card". Dekho [docName]. */
    val namesFromText: Boolean get() = this == Scan || this == IdCard || this == Photos

    /** Google ka scanner kinare kaat kar page seedha karta hai. In tools me photo usi se aati hai, mile to. */
    val usesScanner: Boolean get() = this == Scan || this == IdCard || this == ScanToWord

    /**
     * File chunte hi page gin lo, taaki password ya kharab file ka pata kaam dabane se pehle chale. Unlock ko password
     * chahiye, aur Repair ki file to kharab hi hai: unme ginti kaam ke waqt hoti hai.
     */
    val countsPagesFirst: Boolean get() = input == ToolInputType.Pdf && this != Unlock && this != Repair

    /** Page par text, photo, sign ya dabba lagane wale tools: inme file ki jagah page ka editor dikhta hai. */
    val editsPage: Boolean get() = this == Sign || this == EditPdf || this == HideDetails

    /** Sirf chhota karne wale tools me "pehle aur baad ka size" ka matlab hai. Baaki me file hi doosri hai. */
    val comparesSize: Boolean get() = this == Compress || this == ShrinkPhoto || this == CompressWord

    /** Badalne wale tools ka badge batata hai kya kismein badlega. Baaki ka badge icon hai. */
    val flow: Pair<String, String>?
        get() = when (this) {
            PdfToWord -> "PDF" to "DOC"
            WordToPdf -> "DOC" to "PDF"
            TextToPdf -> "TXT" to "PDF"
            Text -> "PDF" to "TXT"
            Photos -> "JPG" to "PDF"
            PdfToImages -> "PDF" to "JPG"
            ScanToWord -> "JPG" to "DOC"
            WordToImages -> "DOC" to "JPG"
            ExcelToPdf -> "XLS" to "PDF"
            PdfToExcel -> "PDF" to "XLS"
            PptToPdf -> "PPT" to "PDF"
            PdfToPpt -> "PDF" to "PPT"
            else -> null
        }

    val tone: ToolTone
        get() = when (this) {
            Compress, Extract, CompressWord -> ToolTone.Orange
            Merge, MergeWord -> ToolTone.Blue
            Organize, CleanWord, Sign, EditPdf -> ToolTone.Plum
            Lock, HideDetails -> ToolTone.Red
            Unlock, Scan, CleanScan, Repair, ScanToWord, UnlockWord -> ToolTone.Green
            Watermark, RemoveWatermark, PageNumbers, Compare -> ToolTone.Blue
            PageSize, ImageTools -> ToolTone.Orange
            QrScan -> ToolTone.Plum
            IdCard -> ToolTone.Plum
            else -> ToolTone.Teal
        }
}

/** [after] page ke baad kaatne par bane do hisse, 0-based. Koi page chhootta nahi. Galat jagah par null. */
internal fun splitParts(pageCount: Int, after: Int): List<IntRange>? =
    if (after in 1 until pageCount) listOf(0 until after, after until pageCount) else null

/** Kitne percent chhoti hui. Farq na ho ya file badi ho gayi ho to null, tab kuch dikhana nahi. */
internal fun sizeSavedPercent(before: Long, after: Long): Int? {
    if (before <= 0L || after >= before) return null
    return ((before - after) * PERCENT / before).toInt().takeIf { it > 0 }
}

private const val PERCENT = 100

/** Photo picker ek baar me isse zyada nahi deta. */
internal const val MAX_PHOTOS = 50
private const val BYTES_100_KB = 100L * 1024
private const val BYTES_200_KB = 200L * 1024
private const val BYTES_500_KB = 500L * 1024
private const val BYTES_1_MB = 1024L * 1024

enum class CompressTarget(val bytes: Long, @param:StringRes val label: Int) {
    Smallest(0L, R.string.compress_smallest),
    Kb100(BYTES_100_KB, R.string.compress_100),
    Kb200(BYTES_200_KB, R.string.compress_200),
    Kb500(BYTES_500_KB, R.string.compress_500),
    Mb1(BYTES_1_MB, R.string.compress_1000),
}
