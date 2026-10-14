package com.shelterpro.util

import android.content.Context
import com.shelterpro.model.ActivityLogEntry
import com.shelterpro.model.ShelterPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

object ActivityLog {

    private const val MAX_ENTRIES = 500

    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun record(context: Context, action: String, packageName: String, details: String = "") {
        backgroundScope.launch {
            runCatching { recordInternal(context.applicationContext, action, packageName, details) }
        }
    }

    suspend fun load(context: Context): List<ActivityLogEntry> {
        val shelterPrefs = ShelterPrefs(context.applicationContext)
        val rawJson = runCatching { shelterPrefs.activityLogJson.first() }.getOrElse { "[]" }
        return parseJson(rawJson)
    }

    suspend fun clear(context: Context) {
        ShelterPrefs(context.applicationContext).setActivityLogJson("[]")
    }

    private suspend fun recordInternal(
        context: Context,
        action: String,
        packageName: String,
        details: String,
    ) {
        val shelterPrefs = ShelterPrefs(context)
        val isEnabled = runCatching { shelterPrefs.activityLogEnabled.first() }.getOrElse { true }
        if (!isEnabled) return
        val existing = parseJson(runCatching { shelterPrefs.activityLogJson.first() }.getOrElse { "[]" })
        val entry = ActivityLogEntry(System.currentTimeMillis(), action, packageName, details)
        val merged = (listOf(entry) + existing).take(MAX_ENTRIES)
        shelterPrefs.setActivityLogJson(serializeJson(merged))
    }

    fun parseJson(rawJson: String): List<ActivityLogEntry> = runCatching {
        val jsonArray = JSONArray(rawJson)
        val output = mutableListOf<ActivityLogEntry>()
        for (index in 0 until jsonArray.length()) {
            output.add(ActivityLogEntry.fromJson(jsonArray.getJSONObject(index)))
        }
        output
    }.getOrElse { emptyList() }

    fun serializeJson(entries: List<ActivityLogEntry>): String {
        val jsonArray = JSONArray()
        for (entry in entries) {
            jsonArray.put(entry.toJson())
        }
        return jsonArray.toString()
    }

    object Actions {
        const val FREEZE = "FREEZE"
        const val THAW = "THAW"
        const val BULK_FREEZE = "BULK_FREEZE"
        const val BULK_THAW = "BULK_THAW"
        const val PRESET_APPLY = "PRESET_APPLY"
        const val SCHEDULE_FREEZE = "SCHEDULE_FREEZE"
        const val SCHEDULE_THAW = "SCHEDULE_THAW"
        const val CONFIG_EXPORT = "CONFIG_EXPORT"
        const val CONFIG_IMPORT = "CONFIG_IMPORT"
        const val NOTIFICATION_SUPPRESS = "NOTIFICATION_SUPPRESS"
        const val PERMISSION_REVOKE = "PERMISSION_REVOKE"
    }
}
