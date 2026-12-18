package app.kholo.reader.tools

import app.kholo.reader.R
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDChoice
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDRadioButton
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Bahut bade form me bhi screen atke nahi. */
private const val MAX_FIELDS = 300

/** Tick wale dabbe ki value. Khali matlab tick nahi. */
internal const val CHECKED = "yes"

internal enum class FieldType { Text, Check, Choice }

internal data class FormField(
    val name: String,
    val label: String,
    val type: FieldType,
    val value: String,
    val options: List<String> = emptyList(),
    val multiline: Boolean = false,
    /** PIN code jaise dabbe me akshar ki had. 0 matlab koi had nahi. */
    val maxLength: Int = 0,
)

/** Form ke bharne laayak dabbe. Sign wale, button aur sirf-padhne wale dabbe nahi aate. */
internal fun PDDocument.formFields(): List<FormField> {
    val form = documentCatalog.acroForm ?: return emptyList()
    return form.fieldTree.mapNotNull { it.toFormField() }.distinctBy(FormField::name).take(MAX_FIELDS)
}

private fun PDField.toFormField(): FormField? {
    if (isReadOnly) return null
    val label = alternateFieldName?.takeIf(String::isNotBlank) ?: partialName ?: fullyQualifiedName
    return when (this) {
        is PDCheckBox -> FormField(fullyQualifiedName, label, FieldType.Check, if (isChecked) CHECKED else "")
        is PDRadioButton -> FormField(fullyQualifiedName, label, FieldType.Choice, value.orEmpty(), onValues.toList())
        is PDChoice -> FormField(
            fullyQualifiedName,
            label,
            FieldType.Choice,
            value.firstOrNull().orEmpty(),
            optionsExportValues,
        )
        is PDTextField -> FormField(
            fullyQualifiedName,
            label,
            FieldType.Text,
            value.orEmpty(),
            multiline = isMultiline,
            maxLength = maxLen.coerceAtLeast(0),
        )
        else -> null
    }
}

/**
 * Bhare hue jawab PDF me. [flatten] par jawab page ka hissa ban jaate hain aur dabbe chale jaate hain. Hindi jawab
 * PDF ke form font me nahi likhe ja sakte: woh value ki tarah rehte hain, aur PDF app unhe khud dikhata hai.
 */
internal class FillFormRunner(private val values: Map<String, String>, private val flatten: Boolean) : ToolRunner {
    override val suffix = "filled"

    override fun run(job: ToolJob, progress: ToolProgress): ToolOutput {
        val out = job.newFile()
        var note: Int? = null
        job.pdf.edit(job.source(), out) { doc ->
            val form = doc.documentCatalog.acroForm ?: return@edit
            var drawn = true
            values.entries.forEachIndexed { done, (name, value) ->
                progress(done, values.size)
                form.getField(name)?.let { drawn = form.fill(it, value) && drawn }
            }
            when {
                !flatten -> Unit
                drawn -> form.flattenAll()
                else -> note = R.string.form_not_flat
            }
        }
        return ToolOutput(out, note)
    }
}

/**
 * Value lagata hai. Form ka font akshar na likh paye to value seedhe rakhta hai aur false deta hai. Jis tick box ka
 * "on" roop hi PDF me nahi, use chhod dete hain: wahan tick lag hi nahi sakta.
 */
private fun PDAcroForm.fill(field: PDField, value: String): Boolean = try {
    when {
        field !is PDCheckBox -> field.setValue(value)
        value.isEmpty() -> field.unCheck()
        else -> field.check()
    }
    true
} catch (_: IllegalArgumentException) {
    keepRaw(field, value)
} catch (_: IOException) {
    keepRaw(field, value)
}

private fun PDAcroForm.keepRaw(field: PDField, value: String): Boolean {
    if (field is PDCheckBox) return true
    field.cosObject.setString(COSName.V, value)
    needAppearances = true
    return false
}

/** Bhara hua form pakka: dabbe hat jaate hain, jawab page par chhape rehte hain. */
internal object FlattenRunner : ToolRunner {
    override val suffix = "flat"

    override fun run(job: ToolJob, progress: ToolProgress): ToolOutput {
        val out = job.newFile()
        var empty = true
        job.pdf.edit(job.source(), out) { doc ->
            val form = doc.documentCatalog.acroForm ?: return@edit
            empty = form.fields.isEmpty()
            form.flattenAll()
        }
        return ToolOutput(out, if (empty) R.string.flatten_none else null)
    }
}

private fun PDAcroForm.flattenAll() = try {
    flatten()
} catch (_: IllegalArgumentException) {
    // Kisi Hindi jawab ka naya roop nahi ban sakta: jo roop PDF me pehle se hai wahi chhap do.
    flatten(fieldTree.toList(), false)
}

/** Form ke dabbe aur user ke likhe jawab. Field list aur Save button dono yahi dekhte hain. */
internal class FormDraft {
    private val _fields = MutableStateFlow<List<FormField>?>(null)
    val fields: StateFlow<List<FormField>?> = _fields.asStateFlow()
    private val _values = MutableStateFlow<Map<String, String>>(emptyMap())
    val values: StateFlow<Map<String, String>> = _values.asStateFlow()

    fun load(fields: List<FormField>?) {
        _fields.value = fields
        _values.value = emptyMap()
    }

    fun set(name: String, value: String) = _values.update { it + (name to value) }

    /** Sirf badle hue jawab: na chhue dabbe ka roop waisa hi rehta hai. */
    fun edits(): Map<String, String> {
        val original = _fields.value.orEmpty().associate { it.name to it.value }
        return _values.value.filter { (name, value) -> original[name] != value }
    }
}
