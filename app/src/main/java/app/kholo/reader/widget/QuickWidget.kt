package app.kholo.reader.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import app.kholo.reader.MainActivity
import app.kholo.reader.R

/**
 * Home screen widget: file kholo, scan, compress, merge. Har button MainActivity ko [MainActivity.EXTRA_QUICK] ke
 * saath kholta hai, wahi jo app shortcut karte hain. Purane RemoteViews se, taaki koi nayi library na lage.
 */
class QuickWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = RemoteViews(context.packageName, R.layout.widget_quick)
        BUTTONS.forEachIndexed { index, (id, quick) ->
            views.setOnClickPendingIntent(id, quickIntent(context, index, quick))
        }
        manager.updateAppWidget(ids, views)
    }

    private fun quickIntent(context: Context, request: Int, quick: String): PendingIntent {
        val open = MainActivity.quickIntent(context, quick)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return PendingIntent.getActivity(
            context,
            request,
            open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private companion object {
        val BUTTONS = listOf(
            R.id.widget_open to MainActivity.QUICK_OPEN,
            R.id.widget_scan to "Scan",
            R.id.widget_compress to "Compress",
            R.id.widget_merge to "Merge",
        )
    }
}
