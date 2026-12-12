package app.kholo.reader.viewer

import androidx.compose.runtime.Composable
import app.kholo.reader.core.AppError

/** Har reader ke common actions, PDF ke bhi. Menu inhi se banta hai, dekho [ReaderMenu]. */
class ReaderActions(
    val onBack: () -> Unit,
    /** WhatsApp jaisi app se khuli file ki apni copy, user ki chuni jagah par. */
    val onSave: () -> Unit,
    val onShare: () -> Unit,
    val onOpenElsewhere: () -> Unit,
    val onReport: () -> Unit,
    /** Non-PDF reader ko padhte waqt galti mile to yeh screen. */
    val failed: @Composable (AppError) -> Unit,
)

/** Viewer ke woh kaam jo Activity karti hai. Screen inme se [ReaderActions] banati hai. */
class ViewerHost(
    val onBack: () -> Unit,
    /** File ka dikhne wala naam, Save dialog me pehle se likha aane ke liye. */
    val onSave: (name: String?) -> Unit,
    val onShare: () -> Unit,
    val onOpenElsewhere: () -> Unit,
    val onPickAgain: () -> Unit,
    /** Kharab PDF ko Repair tool me kholna. */
    val onRepair: () -> Unit,
    /** Report ki category, jaise "open" ya "zoom". */
    val onReport: (category: String) -> Unit,
)
