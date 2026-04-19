package com.shelterpro.model

data class AppInfo(
    val packageName: String,
    val label: String,
    val isFrozen: Boolean = false,
    val isSystem: Boolean = false,
    /** True = this entry lives in the work (shelter) profile */
    val isInWorkProfile: Boolean = false,
    val grantedDangerousPermissions: List<String> = emptyList()
) {
    val displayPermissionCount: String
        get() = if (grantedDangerousPermissions.isEmpty()) "No permissions" else
            "${grantedDangerousPermissions.size} permissions"
}

/** The privacy-sensitive permission groups we surface in the UI. */
object DangerousPermissions {
    val INTERNET = "android.permission.INTERNET"
    val CAMERA = "android.permission.CAMERA"
    val MICROPHONE = "android.permission.RECORD_AUDIO"
    val LOCATION_FINE = "android.permission.ACCESS_FINE_LOCATION"
    val LOCATION_COARSE = "android.permission.ACCESS_COARSE_LOCATION"
    val CONTACTS_READ = "android.permission.READ_CONTACTS"
    val CONTACTS_WRITE = "android.permission.WRITE_CONTACTS"
    val PHONE_READ = "android.permission.READ_CALL_LOG"
    val SMS_READ = "android.permission.READ_SMS"
    val STORAGE_READ = "android.permission.READ_EXTERNAL_STORAGE"
    val CALENDAR_READ = "android.permission.READ_CALENDAR"
    val BODY_SENSORS = "android.permission.BODY_SENSORS"

    /** Human-readable labels shown in the privacy panel. */
    val labelMap = mapOf(
        CAMERA to "Camera",
        MICROPHONE to "Microphone",
        LOCATION_FINE to "Precise Location",
        LOCATION_COARSE to "Approximate Location",
        CONTACTS_READ to "Read Contacts",
        CONTACTS_WRITE to "Write Contacts",
        PHONE_READ to "Call Logs",
        SMS_READ to "SMS / Messages",
        STORAGE_READ to "Storage",
        CALENDAR_READ to "Calendar",
        BODY_SENSORS to "Body Sensors"
    )

    fun label(permission: String): String = labelMap[permission] ?: permission.substringAfterLast('.')
}
