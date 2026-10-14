package com.shelterpro.util

import android.content.Context
import com.shelterpro.model.FreezePreset
import com.shelterpro.model.FreezeSchedule
import com.shelterpro.model.NetworkPolicy
import com.shelterpro.model.ShelterPrefs
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

object ConfigIO {

    private const val SCHEMA_VERSION = 1

    data class ExportPayload(
        val schedules: List<FreezeSchedule>,
        val presets: List<FreezePreset>,
        val networkPolicies: Map<String, NetworkPolicy>,
        val notificationSuppress: Set<String>,
        val vpnBypass: Set<String>,
        val exceptions: Set<String>,
        val recommendedProtected: Boolean,
        val showSystemApps: Boolean,
        val torRouting: Boolean,
        val activityLogEnabled: Boolean,
        val notificationListenerEnabled: Boolean,
        val suggestThresholdDays: Int,
    )

    suspend fun snapshot(context: Context): ExportPayload {
        val applicationContext = context.applicationContext
        val shelterPrefs = ShelterPrefs(applicationContext)
        return ExportPayload(
            schedules = SchedulesStore.loadSchedules(applicationContext),
            presets = SchedulesStore.loadPresets(applicationContext),
            networkPolicies = SchedulesStore.loadNetworkPolicies(applicationContext),
            notificationSuppress = shelterPrefs.notificationSuppressPackages.first(),
            vpnBypass = shelterPrefs.vpnBypassPackages.first(),
            exceptions = shelterPrefs.autoFreezeExceptions.first(),
            recommendedProtected = shelterPrefs.protectRecommendedApps.first(),
            showSystemApps = shelterPrefs.showSystemAppsInList.first(),
            torRouting = shelterPrefs.torRoutingEnabled.first(),
            activityLogEnabled = shelterPrefs.activityLogEnabled.first(),
            notificationListenerEnabled = shelterPrefs.notificationListenerEnabled.first(),
            suggestThresholdDays = shelterPrefs.suggestFreezeThresholdDays.first(),
        )
    }

    suspend fun exportJson(context: Context): String {
        val payload = snapshot(context)
        val root = JSONObject().apply {
            put("schema", SCHEMA_VERSION)
            put("exportedAt", System.currentTimeMillis())
            val scheduleArray = JSONArray()
            for (schedule in payload.schedules) scheduleArray.put(schedule.toJson())
            put("schedules", scheduleArray)
            val presetArray = JSONArray()
            for (preset in payload.presets) presetArray.put(preset.toJson())
            put("presets", presetArray)
            val networkObject = JSONObject()
            for ((packageName, networkPolicy) in payload.networkPolicies) {
                networkObject.put(packageName, networkPolicy.name)
            }
            put("networkPolicies", networkObject)
            put("notificationSuppress", JSONArray(payload.notificationSuppress.toList()))
            put("vpnBypass", JSONArray(payload.vpnBypass.toList()))
            put("exceptions", JSONArray(payload.exceptions.toList()))
            put("recommendedProtected", payload.recommendedProtected)
            put("showSystemApps", payload.showSystemApps)
            put("torRouting", payload.torRouting)
            put("activityLogEnabled", payload.activityLogEnabled)
            put("notificationListenerEnabled", payload.notificationListenerEnabled)
            put("suggestThresholdDays", payload.suggestThresholdDays)
        }
        return root.toString(2)
    }

    suspend fun importJson(context: Context, rawJson: String): Boolean {
        val applicationContext = context.applicationContext
        val root = runCatching { JSONObject(rawJson) }.getOrElse { return false }
        val shelterPrefs = ShelterPrefs(applicationContext)
        runCatching {
            val scheduleArray = root.optJSONArray("schedules") ?: JSONArray()
            val schedules = mutableListOf<FreezeSchedule>()
            for (index in 0 until scheduleArray.length()) {
                schedules.add(FreezeSchedule.fromJson(scheduleArray.getJSONObject(index)))
            }
            SchedulesStore.saveSchedules(applicationContext, schedules)

            val presetArray = root.optJSONArray("presets") ?: JSONArray()
            val presets = mutableListOf<FreezePreset>()
            for (index in 0 until presetArray.length()) {
                presets.add(FreezePreset.fromJson(presetArray.getJSONObject(index)))
            }
            if (presets.isNotEmpty()) SchedulesStore.savePresets(applicationContext, presets)

            val networkObject = root.optJSONObject("networkPolicies") ?: JSONObject()
            val networkMap = mutableMapOf<String, NetworkPolicy>()
            val networkKeys = networkObject.keys()
            while (networkKeys.hasNext()) {
                val packageName = networkKeys.next()
                runCatching { NetworkPolicy.valueOf(networkObject.getString(packageName)) }
                    .onSuccess { networkMap[packageName] = it }
            }
            SchedulesStore.saveNetworkPolicies(applicationContext, networkMap)

            shelterPrefs.setNotificationSuppressPackages(jsonArrayToStringSet(root.optJSONArray("notificationSuppress")))
            shelterPrefs.setVpnBypassPackages(jsonArrayToStringSet(root.optJSONArray("vpnBypass")))
            shelterPrefs.setAutoFreezeExceptions(jsonArrayToStringSet(root.optJSONArray("exceptions")))
            shelterPrefs.setProtectRecommendedApps(root.optBoolean("recommendedProtected", false))
            shelterPrefs.setShowSystemAppsInList(root.optBoolean("showSystemApps", false))
            shelterPrefs.setTorRoutingEnabled(root.optBoolean("torRouting", false))
            shelterPrefs.setActivityLogEnabled(root.optBoolean("activityLogEnabled", true))
            shelterPrefs.setNotificationListenerEnabled(root.optBoolean("notificationListenerEnabled", false))
            shelterPrefs.setSuggestFreezeThresholdDays(root.optInt("suggestThresholdDays", 14))
        }.onFailure { return false }
        return true
    }

    private fun jsonArrayToStringSet(jsonArray: JSONArray?): Set<String> {
        if (jsonArray == null) return emptySet()
        val output = mutableSetOf<String>()
        for (index in 0 until jsonArray.length()) {
            output.add(jsonArray.optString(index))
        }
        return output
    }
}
