package com.shelterpro.model

data class AppInfo(
    val packageName: String,
    val label: String,
    val isFrozen: Boolean = false,
    val isSystem: Boolean = false,
    /** True = frozen via ADB (pm disable-user) and ADB not currently available to reverse it */
    val needsAdbToThaw: Boolean = false
)

/** Privacy-sensitive permissions that get denied when an app is sheltered. */
object DangerousPermissions {
    const val CAMERA = "android.permission.CAMERA"
    const val MICROPHONE = "android.permission.RECORD_AUDIO"
    const val LOCATION_FINE = "android.permission.ACCESS_FINE_LOCATION"
    const val LOCATION_COARSE = "android.permission.ACCESS_COARSE_LOCATION"
    const val CONTACTS_READ = "android.permission.READ_CONTACTS"
    const val CONTACTS_WRITE = "android.permission.WRITE_CONTACTS"
}
