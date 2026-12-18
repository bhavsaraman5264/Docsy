package app.kholo.reader.tools

private val CAMEL = Regex("(?<=[a-z])(?=[A-Z])")
private val SPACES = Regex("\\s+")

/**
 * Tool ke naam ke alawa woh shabd jo log asal me likhte hain: Hinglish ("chhota", "jodo") aur English. Hindi UI
 * me bhi English se dhoondh sakein, isliye English naam hamesha jude rehte hain.
 */
internal fun ToolKind.keywords(): String = name.replace(CAMEL, " ") + " " + when (this) {
    ToolKind.Compress, ToolKind.CompressWord -> "chhota size kam small reduce kb mb"
    ToolKind.ShrinkPhoto -> "chhota size kam kb exam ssc neet ibps sign photo"
    ToolKind.Merge, ToolKind.MergeWord -> "jodo join combine ek"
    ToolKind.Split -> "todo alag cut parts"
    ToolKind.Extract -> "page nikalo select pages"
    ToolKind.Lock -> "password protect tala"
    ToolKind.Unlock, ToolKind.UnlockWord -> "password hatao remove open"
    ToolKind.Organize -> "order rotate delete ghumao pages"
    ToolKind.Watermark -> "stamp mohar"
    ToolKind.RemoveWatermark -> "stamp hatao clean"
    ToolKind.PageNumbers -> "number ginti"
    ToolKind.Repair -> "fix kharab broken theek"
    ToolKind.Sign -> "sign signature hastakshar dastakhat e-sign"
    ToolKind.FillForm -> "form bharo fill likho application"
    ToolKind.EditPdf -> "edit text likho photo image whiteout safed add"
    ToolKind.HideDetails -> "aadhaar mask chhupao hide black redact private number"
    ToolKind.Flatten -> "form pakka lock flat"
    ToolKind.Text -> "ocr copy likha text nikalo"
    ToolKind.Scan, ToolKind.CleanScan -> "camera photo kagaz paper"
    ToolKind.IdCard -> "aadhaar pan card"
    ToolKind.Photos, ToolKind.PdfToImages, ToolKind.WordToImages -> "jpg image photo"
    ToolKind.ScanToWord -> "photo ocr camera"
    ToolKind.ReplaceWord -> "badlo find change"
    ToolKind.CleanWord -> "saaf comments track"
    else -> moreKeywords()
}

/** Excel, PowerPoint aur baad me jude tools ke shabd, alag taaki upar ki list ek nazar me padhi jaye. */
private fun ToolKind.moreKeywords(): String = when (this) {
    ToolKind.ExcelToPdf, ToolKind.PdfToExcel -> "excel xls xlsx csv sheet table statement"
    ToolKind.PptToPdf, ToolKind.PdfToPpt -> "powerpoint ppt pptx slides presentation"
    ToolKind.PageSize -> "a4 letter crop kaato kinare margin size resize"
    ToolKind.Compare -> "compare farq difference milao diff"
    ToolKind.ImageTools -> "resize crop png jpg convert photo size chhota kaato"
    ToolKind.QrScan -> "qr barcode scan upi code"
    else -> ""
}

/** Har shabd kahin bhi mile to match. Khali search par sab tools. */
internal fun matchesTool(query: String, text: String): Boolean {
    val words = query.trim().lowercase().split(SPACES).filter { it.isNotEmpty() }
    val haystack = text.lowercase()
    return words.all { it in haystack }
}
