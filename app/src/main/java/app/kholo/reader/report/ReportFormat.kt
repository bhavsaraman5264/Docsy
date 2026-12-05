package app.kholo.reader.report

import app.kholo.reader.core.log.LogEvent
import app.kholo.reader.core.log.LogLevel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Report email ki tareekh aur event lines, hamesha English me, phone ki bhasha kuch bhi ho. */
internal object ReportFormat {
    /** Email chhota rahe: aakhri itne hi events. */
    const val MAX_EVENTS = 30

    private val full = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm 'GMT'xxx", Locale.ENGLISH)
    private val clock = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ENGLISH)
    private const val LEVEL_WIDTH = 7
    private const val TAG_WIDTH = 8

    /** "5 Dec 2026, 10:15 GMT+05:30", phone ke time zone me. */
    fun time(millis: Long): String = full.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

    /** "10:14:02  Warning  zoom      page drawn late" */
    fun eventLine(event: LogEvent): String {
        val at = clock.format(Instant.ofEpochMilli(event.timeMillis).atZone(ZoneId.systemDefault()))
        val level = levelName(event.level).padEnd(LEVEL_WIDTH)
        val tag = event.tag.name.lowercase(Locale.ENGLISH).padEnd(TAG_WIDTH)
        return "$at  $level  $tag  ${event.message}"
    }

    private fun levelName(level: LogLevel): String = when (level) {
        LogLevel.D -> "Debug"
        LogLevel.I -> "Info"
        LogLevel.W -> "Warning"
        LogLevel.E -> "Error"
    }
}
