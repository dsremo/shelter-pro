package com.shelterpro.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.shelterpro.admin.ShelterManager
import com.shelterpro.util.ActivityLog
import com.shelterpro.util.SchedulesStore
import kotlinx.coroutines.runBlocking

class PresetApplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != PresetWidgetProvider.ACTION_APPLY_PRESET) return
        val presetId = intent.getStringExtra(PresetWidgetProvider.EXTRA_PRESET_ID) ?: return
        val appContext = context.applicationContext
        Thread {
            runCatching {
                val presets = runBlocking { SchedulesStore.loadPresets(appContext) }
                val preset = presets.firstOrNull { it.id == presetId } ?: return@runCatching
                val shelterManager = ShelterManager(appContext)
                for (packageName in preset.packages) {
                    shelterManager.shelterApp(packageName)
                }
                ActivityLog.record(
                    appContext,
                    ActivityLog.Actions.PRESET_APPLY,
                    "",
                    "${preset.name} (widget)",
                )
                PresetWidgetProvider.refreshAllWidgets(appContext)
            }
        }.start()
    }
}
