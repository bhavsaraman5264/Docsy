package app.kholo.reader.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Company ke rang: naam me "oz." aur beech wali patti. Halke background par gehra orange, taaki padha jaye. */
private val ORANGE = Color(0xFFF0A868)
private val ORANGE_DEEP = Color(0xFFB8652B)
private const val LIGHT_INK = 0.5f
private val PEACH = Color(0xFFE9B48A)

private val BAR_WIDTH = 5.dp
private val BAR_GAP = 2.dp

/** Patti aur naam ke beech: kam, taaki dono ek hi nishan lagen. */
private val NAME_GAP = 3.dp
private val BAR_HEIGHTS = listOf(18.dp, 12.dp, 5.dp)
private val NAME_SIZE = 15.sp
private val NAME_SPACING = (-0.3).sp

/**
 * Code-oz ka nishan: teen badhti patti (aage badhna) aur "codeoz.". Draw kiya hai, photo nahi, isliye har size par
 * saaf. [ink] pehli patti aur "code" ka rang: andhere background par halka.
 */
@Composable
fun CodeOzMark(ink: Color, modifier: Modifier = Modifier) {
    val accent = if (ink.luminance() > LIGHT_INK) ORANGE else ORANGE_DEEP
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(NAME_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(BAR_GAP), verticalAlignment = Alignment.Bottom) {
            listOf(ink, accent, PEACH).zip(BAR_HEIGHTS).forEach { (color, height) ->
                Box(Modifier.size(BAR_WIDTH, height).background(color, RoundedCornerShape(BAR_WIDTH / 2)))
            }
        }
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = ink)) { append("code") }
                withStyle(SpanStyle(color = accent)) { append("oz.") }
            },
            style = TextStyle(fontSize = NAME_SIZE, fontWeight = FontWeight.ExtraBold, letterSpacing = NAME_SPACING),
        )
    }
}
