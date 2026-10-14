package com.shelterpro.util

import android.content.Context
import com.shelterpro.model.FreezePreset
import com.shelterpro.model.FreezeSchedule
import com.shelterpro.model.NetworkPolicy
import com.shelterpro.model.ShelterPrefs
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

object SchedulesStore {

    suspend fun loadSchedules(context: Context): List<FreezeSchedule> {
        val rawJson = ShelterPrefs(context.applicationContext).freezeSchedulesJson.first()
        return parseSchedules(rawJson)
    }

    suspend fun saveSchedules(context: Context, schedules: List<FreezeSchedule>) {
        val jsonArray = JSONArray()
        for (schedule in schedules) {
            jsonArray.put(schedule.toJson())
        }
        ShelterPrefs(context.applicationContext).setFreezeSchedulesJson(jsonArray.toString())
    }

    fun parseSchedules(rawJson: String): List<FreezeSchedule> = runCatching {
        val jsonArray = JSONArray(rawJson)
        val output = mutableListOf<FreezeSchedule>()
        for (index in 0 until jsonArray.length()) {
            output.add(FreezeSchedule.fromJson(jsonArray.getJSONObject(index)))
        }
        output
    }.getOrElse { emptyList() }

    suspend fun loadPresets(context: Context): List<FreezePreset> {
        val rawJson = ShelterPrefs(context.applicationContext).freezePresetsJson.first()
        return parsePresets(rawJson).ifEmpty { FreezePreset.defaultPresets() }
    }

    suspend fun savePresets(context: Context, presets: List<FreezePreset>) {
        val jsonArray = JSONArray()
        for (preset in presets) {
            jsonArray.put(preset.toJson())
        }
        ShelterPrefs(context.applicationContext).setFreezePresetsJson(jsonArray.toString())
    }

    fun parsePresets(rawJson: String): List<FreezePreset> = runCatching {
        val jsonArray = JSONArray(rawJson)
        val output = mutableListOf<FreezePreset>()
        for (index in 0 until jsonArray.length()) {
            output.add(FreezePreset.fromJson(jsonArray.getJSONObject(index)))
        }
        output
    }.getOrElse { emptyList() }

    suspend fun loadNetworkPolicies(context: Context): Map<String, NetworkPolicy> {
        val rawJson = ShelterPrefs(context.applicationContext).networkPoliciesJson.first()
        return parseNetworkPolicies(rawJson)
    }

    suspend fun saveNetworkPolicies(context: Context, policies: Map<String, NetworkPolicy>) {
        val jsonObject = JSONObject()
        for ((packageName, networkPolicy) in policies) {
            jsonObject.put(packageName, networkPolicy.name)
        }
        ShelterPrefs(context.applicationContext).setNetworkPoliciesJson(jsonObject.toString())
    }

    fun parseNetworkPolicies(rawJson: String): Map<String, NetworkPolicy> = runCatching {
        val jsonObject = JSONObject(rawJson)
        val output = mutableMapOf<String, NetworkPolicy>()
        val keys = jsonObject.keys()
        while (keys.hasNext()) {
            val packageName = keys.next()
            val policyName = jsonObject.getString(packageName)
            val parsedPolicy = runCatching { NetworkPolicy.valueOf(policyName) }.getOrNull()
            if (parsedPolicy != null) output[packageName] = parsedPolicy
        }
        output
    }.getOrElse { emptyMap() }
}
