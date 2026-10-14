package com.shelterpro.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.shelterpro.R
import com.shelterpro.model.FreezePreset
import com.shelterpro.util.SchedulesStore
import kotlinx.coroutines.runBlocking

class PresetWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId)
        }
    }


    companion object {
        const val ACTION_APPLY_PRESET = "com.shelterpro.widget.APPLY_PRESET"
        const val EXTRA_PRESET_ID = "preset_id"

        fun refreshAllWidgets(context: Context) {
            val widgetManager = AppWidgetManager.getInstance(context)
            val componentName = ComponentName(context, PresetWidgetProvider::class.java)
            val widgetIds = widgetManager.getAppWidgetIds(componentName)
            for (widgetId in widgetIds) updateWidget(context, widgetManager, widgetId)
        }

        private fun updateWidget(
            context: Context,
            widgetManager: AppWidgetManager,
            widgetId: Int,
        ) {
            val remoteViews = RemoteViews(context.packageName, R.layout.widget_presets)
            val presets = runBlocking { SchedulesStore.loadPresets(context) }
            applyPresetSlot(context, remoteViews, presets.getOrNull(0),
                R.id.preset_button_one, slot = 0)
            applyPresetSlot(context, remoteViews, presets.getOrNull(1),
                R.id.preset_button_two, slot = 1)
            applyPresetSlot(context, remoteViews, presets.getOrNull(2),
                R.id.preset_button_three, slot = 2)
            widgetManager.updateAppWidget(widgetId, remoteViews)
        }

        private fun applyPresetSlot(
            context: Context,
            remoteViews: RemoteViews,
            preset: FreezePreset?,
            viewId: Int,
            slot: Int,
        ) {
            if (preset == null) {
                remoteViews.setTextViewText(viewId, "—")
                remoteViews.setOnClickPendingIntent(viewId, noopPendingIntent(context, slot))
                return
            }
            remoteViews.setTextViewText(viewId, "${preset.name}\n${preset.packages.size} apps")
            val intent = Intent(context, PresetApplyReceiver::class.java).apply {
                action = ACTION_APPLY_PRESET
                putExtra(EXTRA_PRESET_ID, preset.id)
                setPackage(context.packageName)
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context, slot, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            remoteViews.setOnClickPendingIntent(viewId, pendingIntent)
        }

        private fun noopPendingIntent(context: Context, slot: Int): PendingIntent {
            val intent = Intent(context, PresetWidgetProvider::class.java).apply {
                action = "noop"
            }
            return PendingIntent.getBroadcast(
                context, 100 + slot, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
