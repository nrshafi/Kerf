package io.github.nrshafi.kerf.tools.counter.widget

import android.content.Context
import androidx.core.content.edit

object CounterWidgetPrefs {
    private const val PREFS_NAME = "kerf_counter_widgets"
    private const val KEY_PREFIX = "widget_counter_"

    fun getCounterId(context: Context, appWidgetId: Int): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString("$KEY_PREFIX$appWidgetId", null)?.takeIf { it.isNotBlank() }
    }

    fun setCounterId(context: Context, appWidgetId: Int, counterId: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit { putString("$KEY_PREFIX$appWidgetId", counterId) }
    }

    fun removeWidget(context: Context, appWidgetId: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit { remove("$KEY_PREFIX$appWidgetId") }
    }
}
