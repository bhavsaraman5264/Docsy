package app.kholo.reader.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kholo.reader.R
import app.kholo.reader.ui.adaptive.WidthClass
import app.kholo.reader.ui.adaptive.rememberWindowInfo
import app.kholo.reader.ui.theme.Spacing
import app.kholo.reader.ui.theme.ToolTone
import app.kholo.reader.ui.theme.fileTypeColor

private val BADGE_SIZE = 40.dp
private val BADGE_ICON_SIZE = 22.dp
private val FLOW_ARROW_SIZE = 14.dp
private val PANEL_SHAPE = RoundedCornerShape(24.dp)
private val PILL_HEIGHT = 32.dp
private val TILE_GAP = 8.dp
private const val BADGE_TINT = 0.14f
private const val PANEL_TINT = 0.10f
private const val DARK_LUMINANCE = 0.5f
private const val CHIP_TEXT_SP = 11f
private const val TILE_LINES = 2

private const val COMPACT_COLUMNS = 4
private const val MEDIUM_COLUMNS = 6
private const val EXPANDED_COLUMNS = 8

/** Ek line me kitne tile. Band panel me bhi utne hi dikhte hain, baaki "Sab dekho" par. */
internal fun toolColumns(width: WidthClass): Int = when (width) {
    WidthClass.Compact -> COMPACT_COLUMNS
    WidthClass.Medium -> MEDIUM_COLUMNS
    WidthClass.Expanded -> EXPANDED_COLUMNS
}

/** Section ke tools, is phone par zyada chalne wale pehle. */
internal fun groupTools(group: ToolGroup, uses: Map<ToolKind, Int> = emptyMap()): List<ToolKind> =
    orderedByUse(ToolKind.entries.filter { it.group == group }, uses)

internal fun toolRows(group: ToolGroup, columns: Int, uses: Map<ToolKind, Int> = emptyMap()): List<List<ToolKind>> =
    groupTools(group, uses).chunked(columns)

/** Khule panel ke naam, taaki ghumane ya wapas aane par khule hi rahen. */
private val OpenGroupsSaver = Saver<MutableState<Set<ToolGroup>>, ArrayList<String>>(
    save = { state -> ArrayList(state.value.map { it.name }) },
    restore = { names -> mutableStateOf(names.mapNotNull { ToolGroup.entries.find { g -> g.name == it } }.toSet()) },
)

/**
 * Tools tab: upar search, phir har section ek rangeen panel. Band panel me sirf ek line ke tools, woh bhi is phone
 * par sabse zyada chalne wale pehle ([uses]). Tools kam hain, isliye lazy list nahi: scroll me koi tile dobara
 * nahi banta, sirf khiskta hai.
 */
@Composable
fun ToolGrid(onTool: (ToolKind) -> Unit, uses: Map<ToolKind, Int>) {
    val columns = toolColumns(rememberWindowInfo().widthClass)
    var query by rememberSaveable { mutableStateOf("") }
    var open by rememberSaveable(saver = OpenGroupsSaver) { mutableStateOf(emptySet()) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = Spacing.screenPadding, end = Spacing.screenPadding, top = Spacing.m, bottom = Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        ToolSearchField(query) { query = it }
        if (query.isBlank()) {
            ToolGroup.entries.forEach { group ->
                val expanded = group in open
                ToolPanel(
                    title = stringResource(group.title),
                    tone = group.tone.color(),
                    tools = groupTools(group, uses),
                    columns = columns,
                    expanded = expanded,
                    onToggle = { open = if (expanded) open - group else open + group },
                    onTool = onTool,
                )
            }
        } else {
            SearchResults(query, uses, columns, onTool)
        }
        PrivateNote()
    }
}

@Composable
private fun ToolSearchField(query: String, onQuery: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(stringResource(R.string.tools_search_hint), maxLines = 1) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQuery("") }) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.tools_search_clear))
                }
            }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        shape = MaterialTheme.shapes.large,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceBright,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceBright,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        ),
    )
}

/** Naam, matlab, section aur [keywords] me dhoondhta hai, taaki "chhota" likhne par Compress mile. */
@Composable
private fun SearchResults(query: String, uses: Map<ToolKind, Int>, columns: Int, onTool: (ToolKind) -> Unit) {
    val found = orderedByUse(
        ToolKind.entries.filter { tool ->
            val text = stringResource(tool.title) + " " + stringResource(tool.hint) + " " +
                stringResource(tool.group.title) + " " + tool.keywords()
            matchesTool(query, text)
        },
        uses,
    )
    if (found.isEmpty()) {
        Text(
            text = stringResource(R.string.tools_no_match),
            modifier = Modifier.padding(vertical = Spacing.l),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        ToolPanel(
            title = stringResource(R.string.tools_found, found.size),
            tone = MaterialTheme.colorScheme.onSurfaceVariant,
            tools = found,
            columns = columns,
            expanded = true,
            onToggle = null,
            onTool = onTool,
        )
    }
}

/** Ek section ka rangeen panel. [onToggle] null ho to "Sab dekho" nahi dikhta (search ke nateeje). */
@Composable
private fun ToolPanel(
    title: String,
    tone: Color,
    tools: List<ToolKind>,
    columns: Int,
    expanded: Boolean,
    onToggle: (() -> Unit)?,
    onTool: (ToolKind) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PANEL_SHAPE)
            .background(tone.copy(alpha = PANEL_TINT))
            .padding(Spacing.m),
        verticalArrangement = Arrangement.spacedBy(TILE_GAP),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = PILL_HEIGHT),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = tone,
            )
            if (onToggle != null && tools.size > columns) {
                Text(
                    text = if (expanded) {
                        stringResource(R.string.tools_show_less)
                    } else {
                        stringResource(R.string.tools_see_all, tools.size)
                    },
                    modifier = Modifier
                        .clip(MaterialTheme.shapes.large)
                        .background(MaterialTheme.colorScheme.surfaceBright)
                        .clickable(role = Role.Button, onClick = onToggle)
                        .padding(horizontal = Spacing.m, vertical = Spacing.xs),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        val shown = if (expanded) tools else tools.take(columns)
        shown.chunked(columns).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(TILE_GAP),
            ) {
                row.forEach { tool -> ToolTile(tool, tone, Modifier.weight(1f).fillMaxHeight(), onTool) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ToolTile(tool: ToolKind, tone: Color, modifier: Modifier, onTool: (ToolKind) -> Unit) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceBright)
            .clickable(role = Role.Button) { onTool(tool) }
            .padding(horizontal = Spacing.xs, vertical = Spacing.m),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        Box(
            modifier = Modifier
                .size(BADGE_SIZE)
                .background(tone.copy(alpha = BADGE_TINT), MaterialTheme.shapes.medium)
                .clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(tool.icon), null, Modifier.size(BADGE_ICON_SIZE), tint = tone)
        }
        Text(
            text = stringResource(tool.title),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = TILE_LINES,
            minLines = TILE_LINES,
        )
    }
}

@Composable
private fun PrivateNote() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.medium)
            .padding(horizontal = Spacing.m, vertical = Spacing.s),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(R.drawable.ic_lock),
            contentDescription = null,
            modifier = Modifier.size(FLOW_ARROW_SIZE + Spacing.xs),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.tools_private),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun isDark(): Boolean = MaterialTheme.colorScheme.background.luminance() < DARK_LUMINANCE

@Composable
internal fun ToolTone.color(): Color = if (isDark()) dark else light

/** Sirf sajawat hai: tool ka naam card me likha hai, isliye screen reader ise chhod deta hai. */
@Composable
internal fun ToolBadge(tool: ToolKind, modifier: Modifier = Modifier) {
    val flow = tool.flow
    if (flow != null) {
        Row(
            modifier = modifier.clearAndSetSemantics {},
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs / 2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TypeChip(flow.first)
            Icon(
                painterResource(R.drawable.ic_arrow_forward),
                contentDescription = null,
                modifier = Modifier.size(FLOW_ARROW_SIZE),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TypeChip(flow.second)
        }
    } else {
        val tone = tool.tone.color()
        Box(
            modifier = modifier
                .size(BADGE_SIZE)
                .background(tone.copy(alpha = BADGE_TINT), MaterialTheme.shapes.medium)
                .clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(tool.icon), null, Modifier.size(BADGE_ICON_SIZE), tint = tone)
        }
    }
}

/** Font setting badi ho to bhi yeh dabbe me hi rahe, isliye text phone ki font ke saath nahi badhta. */
@Composable
internal fun TypeChip(label: String, modifier: Modifier = Modifier) {
    val color = fileTypeColor(label, isDark())
    val fontScale = LocalDensity.current.fontScale
    Box(
        modifier = modifier
            .widthIn(min = BADGE_SIZE)
            .heightIn(min = BADGE_SIZE)
            .background(color.copy(alpha = BADGE_TINT), MaterialTheme.shapes.medium),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = color, fontSize = (CHIP_TEXT_SP / fontScale).sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}
