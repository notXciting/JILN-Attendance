package ph.jiln.attendance.data

import android.content.Context

/**
 * Local SharedPreferences mirror of the last [WidgetSnapshot] the app
 * computed. The home-screen widget and the reminder receiver read it without
 * opening the database, so both stay fast and simple. Local only — never
 * written to a backup.
 */
object WidgetState {
    private const val PREFS = "jiln_widget_state"
    private const val KEY = "snapshot"

    fun write(context: Context, snapshot: WidgetSnapshot) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, WidgetModel.toJson(snapshot))
            .apply()
    }

    fun read(context: Context): WidgetSnapshot? =
        WidgetModel.fromJson(
            context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY, null)
        )
}
