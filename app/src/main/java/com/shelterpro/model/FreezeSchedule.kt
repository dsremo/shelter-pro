package com.shelterpro.model

import org.json.JSONArray
import org.json.JSONObject

data class FreezeSchedule(
    val packageName: String,
    val startMinuteOfDay: Int,
    val endMinuteOfDay: Int,
    val days: Set<Int> = setOf(1, 2, 3, 4, 5, 6, 7),
    val enabled: Boolean = true,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("package", packageName)
        put("start", startMinuteOfDay)
        put("end", endMinuteOfDay)
        put("days", JSONArray(days.sorted()))
        put("enabled", enabled)
    }

    companion object {
        fun fromJson(jsonObject: JSONObject): FreezeSchedule {
            val dayArray = jsonObject.optJSONArray("days")
            val daySet = mutableSetOf<Int>()
            if (dayArray != null) {
                for (index in 0 until dayArray.length()) {
                    daySet.add(dayArray.getInt(index))
                }
            } else {
                daySet.addAll(setOf(1, 2, 3, 4, 5, 6, 7))
            }
            return FreezeSchedule(
                packageName = jsonObject.getString("package"),
                startMinuteOfDay = jsonObject.getInt("start"),
                endMinuteOfDay = jsonObject.getInt("end"),
                days = daySet,
                enabled = jsonObject.optBoolean("enabled", true),
            )
        }
    }
}

data class FreezePreset(
    val id: String,
    val name: String,
    val packages: Set<String>,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("packages", JSONArray(packages.toList()))
    }

    companion object {
        fun fromJson(jsonObject: JSONObject): FreezePreset {
            val packageArray = jsonObject.getJSONArray("packages")
            val packages = mutableSetOf<String>()
            for (index in 0 until packageArray.length()) {
                packages.add(packageArray.getString(index))
            }
            return FreezePreset(
                id = jsonObject.getString("id"),
                name = jsonObject.getString("name"),
                packages = packages,
            )
        }

        fun defaultPresets(): List<FreezePreset> = listOf(
            FreezePreset("work", "Work mode", emptySet()),
            FreezePreset("focus", "Focus mode", emptySet()),
            FreezePreset("sleep", "Sleep mode", emptySet()),
        )
    }
}

enum class NetworkPolicy(val label: String) {
    UNRESTRICTED("Unrestricted"),
    WIFI_ONLY("Wi-Fi only"),
    CELLULAR_ONLY("Cellular only"),
    BLOCKED("Blocked"),
    BYPASS_VPN("Bypass VPN"),
}

data class ActivityLogEntry(
    val timestamp: Long,
    val action: String,
    val packageName: String,
    val details: String = "",
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("ts", timestamp)
        put("action", action)
        put("package", packageName)
        put("details", details)
    }

    companion object {
        fun fromJson(jsonObject: JSONObject): ActivityLogEntry = ActivityLogEntry(
            timestamp = jsonObject.getLong("ts"),
            action = jsonObject.getString("action"),
            packageName = jsonObject.optString("package", ""),
            details = jsonObject.optString("details", ""),
        )
    }
}
