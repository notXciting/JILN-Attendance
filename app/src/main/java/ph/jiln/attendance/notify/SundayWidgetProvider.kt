package ph.jiln.attendance.notify

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import ph.jiln.attendance.MainActivity
import ph.jiln.attendance.R
import ph.jiln.attendance.data.ShortcutRoutes
import ph.jiln.attendance.data.WidgetModel
import ph.jiln.attendance.data.WidgetState

/**
 * Home-screen widget (5.2): this service's attendance count and the next
 * gathering, read from the local snapshot the app stores in [WidgetState].
 * It never opens the database and never touches the network. Tapping opens
 * the app straight on the Attendance tab through the launcher shortcut URI.
 */
class SundayWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (id in appWidgetIds) updateOne(context, appWidgetManager, id)
    }

    companion object {
        /** Re-renders every placed widget after the app refreshes the snapshot. */
        fun refresh(context: Context) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app) ?: return
            val ids = runCatching {
                manager.getAppWidgetIds(ComponentName(app, SundayWidgetProvider::class.java))
            }.getOrDefault(IntArray(0))
            for (id in ids) updateOne(app, manager, id)
        }

        internal fun updateOne(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val snapshot = WidgetState.read(context)
            val views = RemoteViews(context.packageName, R.layout.widget_sunday)
            views.setTextViewText(
                R.id.widget_heading,
                snapshot?.heading ?: WidgetModel.DEFAULT_HEADING
            )
            views.setTextViewText(
                R.id.widget_title,
                snapshot?.serviceTitle?.takeIf { it.isNotBlank() } ?: "No service yet"
            )
            views.setTextViewText(
                R.id.widget_count,
                snapshot?.countLabel ?: "Open the app to begin"
            )
            views.setTextViewText(
                R.id.widget_rate,
                if (snapshot?.recorded == true && snapshot.total > 0) {
                    "${snapshot.ratePercent}% of members"
                } else {
                    ""
                }
            )
            views.setTextViewText(R.id.widget_next, snapshot?.nextLabel ?: "")
            views.setOnClickPendingIntent(R.id.widget_root, openAttendance(context))
            runCatching { manager.updateAppWidget(widgetId, views) }
        }

        private fun openAttendance(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                data = android.net.Uri.parse(ShortcutRoutes.DATA_TAKE_ATTENDANCE)
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            return PendingIntent.getActivity(
                context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
