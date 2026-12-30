package io.github.nrshafi.kerf.tools.counter.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.plugin.ToolIds
import io.github.nrshafi.kerf.shell.KerfApplication
import io.github.nrshafi.kerf.shell.KerfIntentExtras
import io.github.nrshafi.kerf.shell.MainActivity
import io.github.nrshafi.kerf.tools.counter.domain.CounterItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object CounterWidgetUpdater {
    fun refreshAll(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, CounterAppWidgetProvider::class.java))
        if (ids.isEmpty()) return
        val appContainer = (context.applicationContext as? KerfApplication)?.appContainer ?: return
        CoroutineScope(SupervisorJob() + appContainer.dispatchers.io).launch {
            val payload = appContainer.counterRepository.readSnapshot()
            ids.forEach { id ->
                CounterAppWidgetProvider.updateSingleWidget(context, manager, id, payload.counters)
            }
        }
    }

    fun refreshOne(context: Context, appWidgetId: Int) {
        val manager = AppWidgetManager.getInstance(context)
        val appContainer = (context.applicationContext as? KerfApplication)?.appContainer ?: return
        CoroutineScope(SupervisorJob() + appContainer.dispatchers.io).launch {
            val payload = appContainer.counterRepository.readSnapshot()
            CounterAppWidgetProvider.updateSingleWidget(context, manager, appWidgetId, payload.counters)
        }
    }
}

class CounterAppWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_COUNTER_WIDGET_STEP) {
            val appWidgetId = intent.getIntExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID,
            )
            val sign = intent.getIntExtra(EXTRA_STEP_SIGN, 1)
            val appContainer = (context.applicationContext as? KerfApplication)?.appContainer
            if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID || appContainer == null) {
                return
            }
            val pendingResult = goAsync()
            CoroutineScope(SupervisorJob() + appContainer.dispatchers.io).launch {
                try {
                    val configuredId = CounterWidgetPrefs.getCounterId(context, appWidgetId)
                    val snapshot = appContainer.counterRepository.readSnapshot()
                    val targetId = configuredId
                        ?.takeIf { id -> snapshot.counters.any { it.id == id } }
                        ?: snapshot.counters.firstOrNull()?.id
                    if (targetId != null) {
                        appContainer.counterRepository.stepCounterFromWidget(targetId, sign)
                    }
                    val updated = appContainer.counterRepository.readSnapshot().counters
                    val manager = AppWidgetManager.getInstance(context)
                    updateSingleWidget(context, manager, appWidgetId, updated)
                } finally {
                    pendingResult.finish()
                }
            }
            return
        }
        super.onReceive(context, intent)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val appContainer = (context.applicationContext as? KerfApplication)?.appContainer ?: return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + appContainer.dispatchers.io).launch {
            try {
                appContainer.counterRepository.loadAndCheckResets()
                val counters = appContainer.counterRepository.readSnapshot().counters
                appWidgetIds.forEach { widgetId ->
                    updateSingleWidget(context, appWidgetManager, widgetId, counters)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { id ->
            CounterWidgetPrefs.removeWidget(context, id)
        }
        super.onDeleted(context, appWidgetIds)
    }

    companion object {
        const val ACTION_COUNTER_WIDGET_STEP = "io.github.nrshafi.kerf.ACTION_COUNTER_WIDGET_STEP"
        const val EXTRA_STEP_SIGN = "io.github.nrshafi.kerf.EXTRA_STEP_SIGN"

        fun updateSingleWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            counters: List<CounterItem>,
        ) {
            val boundId = CounterWidgetPrefs.getCounterId(context, appWidgetId)
            val counter = boundId?.let { id -> counters.firstOrNull { it.id == id } }
                ?: counters.firstOrNull()
            val views = RemoteViews(context.packageName, R.layout.widget_counter)
            if (counter != null) {
                views.setTextViewText(R.id.widget_counter_name, counter.name)
                views.setTextViewText(R.id.widget_counter_value, counter.value.toString())
                views.setViewVisibility(
                    R.id.widget_counter_lock,
                    if (counter.locked) View.VISIBLE else View.GONE,
                )
            } else {
                views.setTextViewText(
                    R.id.widget_counter_name,
                    context.getString(R.string.tool_counter_title),
                )
                views.setTextViewText(
                    R.id.widget_counter_value,
                    context.getString(R.string.widget_counter_placeholder_value),
                )
                views.setViewVisibility(R.id.widget_counter_lock, View.GONE)
            }

            val decIntent = Intent(context, CounterAppWidgetProvider::class.java).apply {
                action = ACTION_COUNTER_WIDGET_STEP
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                putExtra(EXTRA_STEP_SIGN, -1)
            }
            val incIntent = Intent(context, CounterAppWidgetProvider::class.java).apply {
                action = ACTION_COUNTER_WIDGET_STEP
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                putExtra(EXTRA_STEP_SIGN, 1)
            }
            val openIntent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(KerfIntentExtras.EXTRA_START_TOOL, ToolIds.COUNTER)
                if (counter != null) {
                    putExtra(KerfIntentExtras.EXTRA_COUNTER_ID, counter.id)
                }
            }

            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            views.setOnClickPendingIntent(
                R.id.widget_btn_decrement,
                PendingIntent.getBroadcast(context, appWidgetId * 10 + 1, decIntent, flags),
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_increment,
                PendingIntent.getBroadcast(context, appWidgetId * 10 + 2, incIntent, flags),
            )
            views.setOnClickPendingIntent(
                R.id.widget_center_open,
                PendingIntent.getActivity(context, appWidgetId * 10 + 3, openIntent, flags),
            )

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
