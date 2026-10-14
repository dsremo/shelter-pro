package com.shelterpro.feature

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.shelterpro.admin.ShelterManager
import com.shelterpro.adb.AdbClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val Context.round3DataStore by preferencesDataStore("shelter_round3")

object Round3Prefs {

    val FREEZE_ON_FIRST_LAUNCH = booleanPreferencesKey("freeze_on_first_launch")
    val FREEZE_ON_FIRST_LAUNCH_PACKAGES = stringSetPreferencesKey("freeze_on_first_launch_packages")
    val SLEEP_MODE_ENABLED = booleanPreferencesKey("sleep_mode_enabled")
    val SLEEP_MODE_START_HOUR = intPreferencesKey("sleep_mode_start_hour")
    val SLEEP_MODE_END_HOUR = intPreferencesKey("sleep_mode_end_hour")
    val SLEEP_MODE_PACKAGES = stringSetPreferencesKey("sleep_mode_packages")
    val FOCUS_SESSION_END_MS = longPreferencesKey("focus_session_end_ms")
    val FOCUS_SESSION_PACKAGES = stringSetPreferencesKey("focus_session_packages")
    val FREEZE_COUNT_TODAY = intPreferencesKey("freeze_count_today")
    val FREEZE_COUNT_DAY_KEY = stringPreferencesKey("freeze_count_day_key")
    val BEDTIME_INTEGRATION = booleanPreferencesKey("bedtime_integration")
    val BEDTIME_PACKAGES = stringSetPreferencesKey("bedtime_packages")
    val STARTUP_GATEWAY_ENABLED = booleanPreferencesKey("startup_gateway_enabled")
    val STARTUP_GATEWAY_PACKAGES = stringSetPreferencesKey("startup_gateway_packages")
    val AUTO_CLEAR_CACHE_ON_FREEZE = booleanPreferencesKey("auto_clear_cache_on_freeze")

    fun freezeOnFirstLaunchFlow(context: Context): Flow<Boolean> =
        context.round3DataStore.data.map { it[FREEZE_ON_FIRST_LAUNCH] ?: false }

    fun freezeOnFirstLaunchPackagesFlow(context: Context): Flow<Set<String>> =
        context.round3DataStore.data.map { it[FREEZE_ON_FIRST_LAUNCH_PACKAGES] ?: emptySet() }

    fun sleepModeEnabledFlow(context: Context): Flow<Boolean> =
        context.round3DataStore.data.map { it[SLEEP_MODE_ENABLED] ?: false }

    fun sleepModeStartHourFlow(context: Context): Flow<Int> =
        context.round3DataStore.data.map { it[SLEEP_MODE_START_HOUR] ?: 23 }

    fun sleepModeEndHourFlow(context: Context): Flow<Int> =
        context.round3DataStore.data.map { it[SLEEP_MODE_END_HOUR] ?: 6 }

    fun sleepModePackagesFlow(context: Context): Flow<Set<String>> =
        context.round3DataStore.data.map { it[SLEEP_MODE_PACKAGES] ?: emptySet() }

    fun focusSessionEndFlow(context: Context): Flow<Long> =
        context.round3DataStore.data.map { it[FOCUS_SESSION_END_MS] ?: 0L }

    fun focusSessionPackagesFlow(context: Context): Flow<Set<String>> =
        context.round3DataStore.data.map { it[FOCUS_SESSION_PACKAGES] ?: emptySet() }

    fun freezeCountTodayFlow(context: Context): Flow<Int> =
        context.round3DataStore.data.map { prefs ->
            val storedDayKey = prefs[FREEZE_COUNT_DAY_KEY] ?: ""
            if (storedDayKey == todayKey()) prefs[FREEZE_COUNT_TODAY] ?: 0 else 0
        }

    fun bedtimeIntegrationFlow(context: Context): Flow<Boolean> =
        context.round3DataStore.data.map { it[BEDTIME_INTEGRATION] ?: false }

    fun bedtimePackagesFlow(context: Context): Flow<Set<String>> =
        context.round3DataStore.data.map { it[BEDTIME_PACKAGES] ?: emptySet() }

    fun startupGatewayEnabledFlow(context: Context): Flow<Boolean> =
        context.round3DataStore.data.map { it[STARTUP_GATEWAY_ENABLED] ?: false }

    fun startupGatewayPackagesFlow(context: Context): Flow<Set<String>> =
        context.round3DataStore.data.map { it[STARTUP_GATEWAY_PACKAGES] ?: emptySet() }

    fun autoClearCacheOnFreezeFlow(context: Context): Flow<Boolean> =
        context.round3DataStore.data.map { it[AUTO_CLEAR_CACHE_ON_FREEZE] ?: false }

    suspend fun setFreezeOnFirstLaunch(context: Context, enabled: Boolean) {
        context.round3DataStore.edit { it[FREEZE_ON_FIRST_LAUNCH] = enabled }
    }

    suspend fun setFreezeOnFirstLaunchPackages(context: Context, packages: Set<String>) {
        context.round3DataStore.edit { it[FREEZE_ON_FIRST_LAUNCH_PACKAGES] = packages }
    }

    suspend fun setSleepMode(context: Context, enabled: Boolean, startHour: Int, endHour: Int) {
        context.round3DataStore.edit {
            it[SLEEP_MODE_ENABLED] = enabled
            it[SLEEP_MODE_START_HOUR] = startHour
            it[SLEEP_MODE_END_HOUR] = endHour
        }
    }

    suspend fun setSleepModePackages(context: Context, packages: Set<String>) {
        context.round3DataStore.edit { it[SLEEP_MODE_PACKAGES] = packages }
    }

    suspend fun setFocusSession(context: Context, endMs: Long, packages: Set<String>) {
        context.round3DataStore.edit {
            it[FOCUS_SESSION_END_MS] = endMs
            it[FOCUS_SESSION_PACKAGES] = packages
        }
    }

    suspend fun setBedtimeIntegration(context: Context, enabled: Boolean) {
        context.round3DataStore.edit { it[BEDTIME_INTEGRATION] = enabled }
    }

    suspend fun setBedtimePackages(context: Context, packages: Set<String>) {
        context.round3DataStore.edit { it[BEDTIME_PACKAGES] = packages }
    }

    suspend fun setStartupGatewayEnabled(context: Context, enabled: Boolean) {
        context.round3DataStore.edit { it[STARTUP_GATEWAY_ENABLED] = enabled }
    }

    suspend fun setStartupGatewayPackages(context: Context, packages: Set<String>) {
        context.round3DataStore.edit { it[STARTUP_GATEWAY_PACKAGES] = packages }
    }

    suspend fun setAutoClearCacheOnFreeze(context: Context, enabled: Boolean) {
        context.round3DataStore.edit { it[AUTO_CLEAR_CACHE_ON_FREEZE] = enabled }
    }

    suspend fun incrementFreezeCount(context: Context) {
        context.round3DataStore.edit { prefs ->
            val currentDayKey = todayKey()
            val storedDayKey = prefs[FREEZE_COUNT_DAY_KEY] ?: ""
            val currentCount = if (storedDayKey == currentDayKey) prefs[FREEZE_COUNT_TODAY] ?: 0 else 0
            prefs[FREEZE_COUNT_TODAY] = currentCount + 1
            prefs[FREEZE_COUNT_DAY_KEY] = currentDayKey
        }
    }

    private fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
}

object CacheCleaner {

    fun clearCache(context: Context, packageName: String): Boolean {
        val adbClient = AdbClient(context)
        if (!adbClient.isPortOpen) return false
        return runCatching {
            val result = adbClient.runShell("pm clear --cache-only $packageName 2>&1 || pm trim-caches 256M")
            Log.i("CacheCleaner", "trim-caches for $packageName: $result")
            true
        }.getOrElse {
            Log.e("CacheCleaner", "trim-caches failed for $packageName: $it")
            false
        }
    }
}

class NewPackageInterceptReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_PACKAGE_ADDED) return
        val installedPackage = intent.data?.schemeSpecificPart ?: return
        val replacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
        if (replacing) return
        val scope = CoroutineScope(Dispatchers.IO)
        scope.launch {
            val freezeOnFirstLaunchEnabled = Round3Prefs.freezeOnFirstLaunchFlow(context).first()
            if (!freezeOnFirstLaunchEnabled) return@launch
            val targetPackages = Round3Prefs.freezeOnFirstLaunchPackagesFlow(context).first()
            val shouldFreezeAll = targetPackages.isEmpty()
            if (shouldFreezeAll || installedPackage in targetPackages) {
                val shelterManager = ShelterManager(context)
                val ok = shelterManager.shelterApp(installedPackage)
                if (ok) {
                    Round3Prefs.incrementFreezeCount(context)
                    Log.i("NewPackageIntercept", "Auto-froze freshly installed $installedPackage")
                }
            }
        }
    }
}

object SleepModeScheduler {

    private const val ACTION_SLEEP_START = "com.shelterpro.action.SLEEP_MODE_START"
    private const val ACTION_SLEEP_END = "com.shelterpro.action.SLEEP_MODE_END"
    private const val REQUEST_CODE_START = 9101
    private const val REQUEST_CODE_END = 9102

    fun reschedule(context: Context, enabled: Boolean, startHour: Int, endHour: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        cancelAlarm(context, alarmManager, ACTION_SLEEP_START, REQUEST_CODE_START)
        cancelAlarm(context, alarmManager, ACTION_SLEEP_END, REQUEST_CODE_END)
        if (!enabled) return
        val startTriggerMs = nextOccurrenceMs(startHour)
        val endTriggerMs = nextOccurrenceMs(endHour)
        scheduleAlarm(context, alarmManager, ACTION_SLEEP_START, REQUEST_CODE_START, startTriggerMs)
        scheduleAlarm(context, alarmManager, ACTION_SLEEP_END, REQUEST_CODE_END, endTriggerMs)
    }

    private fun nextOccurrenceMs(hour: Int): Long {
        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (calendar.timeInMillis <= System.currentTimeMillis()) {
            calendar.add(Calendar.DAY_OF_YEAR, 1)
        }
        return calendar.timeInMillis
    }

    private fun scheduleAlarm(
        context: Context,
        alarmManager: AlarmManager,
        action: String,
        requestCode: Int,
        triggerMs: Long,
    ) {
        val intent = Intent(action).setPackage(context.packageName)
        val pendingIntent = PendingIntent.getBroadcast(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerMs, pendingIntent)
            } else {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pendingIntent)
            }
        }
    }

    private fun cancelAlarm(
        context: Context,
        alarmManager: AlarmManager,
        action: String,
        requestCode: Int,
    ) {
        val intent = Intent(action).setPackage(context.packageName)
        val pendingIntent = PendingIntent.getBroadcast(
            context, requestCode, intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (pendingIntent != null) alarmManager.cancel(pendingIntent)
    }

    const val ACTION_START_PUBLIC = ACTION_SLEEP_START
    const val ACTION_END_PUBLIC = ACTION_SLEEP_END
}

class SleepModeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val scope = CoroutineScope(Dispatchers.IO)
        scope.launch {
            val isEnabled = Round3Prefs.sleepModeEnabledFlow(context).first()
            if (!isEnabled) return@launch
            val targetPackages = Round3Prefs.sleepModePackagesFlow(context).first()
            val shelterManager = ShelterManager(context)
            when (intent.action) {
                SleepModeScheduler.ACTION_START_PUBLIC -> {
                    targetPackages.forEach { pkg ->
                        if (shelterManager.shelterApp(pkg)) Round3Prefs.incrementFreezeCount(context)
                    }
                }
                SleepModeScheduler.ACTION_END_PUBLIC -> {
                    targetPackages.forEach { pkg -> shelterManager.unshelterApp(pkg) }
                }
            }
            val startHour = Round3Prefs.sleepModeStartHourFlow(context).first()
            val endHour = Round3Prefs.sleepModeEndHourFlow(context).first()
            SleepModeScheduler.reschedule(context, true, startHour, endHour)
        }
    }
}

object FocusSession {

    private const val ACTION_FOCUS_END = "com.shelterpro.action.FOCUS_END"
    private const val REQUEST_CODE_FOCUS_END = 9201

    fun start(context: Context, durationMinutes: Int, packages: Set<String>) {
        val endMs = System.currentTimeMillis() + durationMinutes * 60_000L
        runBlocking { Round3Prefs.setFocusSession(context, endMs, packages) }
        val shelterManager = ShelterManager(context)
        packages.forEach { pkg ->
            if (shelterManager.shelterApp(pkg)) {
                runBlocking { Round3Prefs.incrementFreezeCount(context) }
            }
        }
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(ACTION_FOCUS_END).setPackage(context.packageName)
        val pendingIntent = PendingIntent.getBroadcast(
            context, REQUEST_CODE_FOCUS_END, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                alarmManager.set(AlarmManager.RTC_WAKEUP, endMs, pendingIntent)
            } else {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endMs, pendingIntent)
            }
        }
    }

    fun cancel(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(ACTION_FOCUS_END).setPackage(context.packageName)
        val pendingIntent = PendingIntent.getBroadcast(
            context, REQUEST_CODE_FOCUS_END, intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (pendingIntent != null) alarmManager.cancel(pendingIntent)
        runBlocking {
            val previouslyFrozen = Round3Prefs.focusSessionPackagesFlow(context).first()
            val shelterManager = ShelterManager(context)
            previouslyFrozen.forEach { pkg -> shelterManager.unshelterApp(pkg) }
            Round3Prefs.setFocusSession(context, 0L, emptySet())
        }
    }

    const val ACTION_END_PUBLIC = ACTION_FOCUS_END
}

class FocusSessionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != FocusSession.ACTION_END_PUBLIC) return
        FocusSession.cancel(context)
    }
}

class BedtimeBroadcastReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val scope = CoroutineScope(Dispatchers.IO)
        scope.launch {
            val isEnabled = Round3Prefs.bedtimeIntegrationFlow(context).first()
            if (!isEnabled) return@launch
            val targetPackages = Round3Prefs.bedtimePackagesFlow(context).first()
            val shelterManager = ShelterManager(context)
            val action = intent.action ?: return@launch
            val isStart = action.contains("BEDTIME_START", ignoreCase = true) ||
                action.contains("WIND_DOWN", ignoreCase = true) ||
                action.contains("ENTER", ignoreCase = true)
            val isEnd = action.contains("BEDTIME_END", ignoreCase = true) ||
                action.contains("EXIT", ignoreCase = true)
            if (isStart) {
                targetPackages.forEach { pkg ->
                    if (shelterManager.shelterApp(pkg)) Round3Prefs.incrementFreezeCount(context)
                }
            } else if (isEnd) {
                targetPackages.forEach { pkg -> shelterManager.unshelterApp(pkg) }
            }
        }
    }
}

object PrivacyReport {

    data class PrivacyEntry(
        val packageName: String,
        val label: String,
        val dangerousPermissions: List<String>,
    )

    private val OVERREACH_THRESHOLD = 6

    fun build(context: Context): List<PrivacyEntry> {
        val packageManager = context.packageManager
        val installedApps = runCatching {
            packageManager.getInstalledApplications(PackageManager.GET_META_DATA)
        }.getOrElse { return emptyList() }
        val result = mutableListOf<PrivacyEntry>()
        for (applicationInfo in installedApps) {
            val packageInfo = runCatching {
                packageManager.getPackageInfo(applicationInfo.packageName, PackageManager.GET_PERMISSIONS)
            }.getOrNull() ?: continue
            val requestedPermissions = packageInfo.requestedPermissions ?: continue
            val dangerous = requestedPermissions.filter { isDangerousPermission(it) }
            if (dangerous.isEmpty()) continue
            val label = runCatching {
                packageManager.getApplicationLabel(applicationInfo).toString()
            }.getOrElse { applicationInfo.packageName }
            result.add(PrivacyEntry(applicationInfo.packageName, label, dangerous))
        }
        return result.sortedByDescending { it.dangerousPermissions.size }
    }

    fun isOverreach(entry: PrivacyEntry): Boolean =
        entry.dangerousPermissions.size >= OVERREACH_THRESHOLD

    private val DANGEROUS_PERMISSION_PREFIXES = listOf(
        "android.permission.CAMERA",
        "android.permission.RECORD_AUDIO",
        "android.permission.ACCESS_FINE_LOCATION",
        "android.permission.ACCESS_COARSE_LOCATION",
        "android.permission.ACCESS_BACKGROUND_LOCATION",
        "android.permission.READ_CONTACTS",
        "android.permission.WRITE_CONTACTS",
        "android.permission.READ_SMS",
        "android.permission.SEND_SMS",
        "android.permission.RECEIVE_SMS",
        "android.permission.READ_CALL_LOG",
        "android.permission.WRITE_CALL_LOG",
        "android.permission.READ_PHONE_STATE",
        "android.permission.CALL_PHONE",
        "android.permission.READ_EXTERNAL_STORAGE",
        "android.permission.WRITE_EXTERNAL_STORAGE",
        "android.permission.READ_MEDIA_IMAGES",
        "android.permission.READ_MEDIA_VIDEO",
        "android.permission.READ_MEDIA_AUDIO",
        "android.permission.BODY_SENSORS",
        "android.permission.ACCESS_MEDIA_LOCATION",
        "android.permission.READ_CALENDAR",
        "android.permission.WRITE_CALENDAR",
    )

    private fun isDangerousPermission(permission: String): Boolean =
        DANGEROUS_PERMISSION_PREFIXES.any { permission == it }
}

object StartupGateway {

    fun shouldIntercept(context: Context, packageName: String): Boolean {
        return runBlocking {
            val isGatewayEnabled = Round3Prefs.startupGatewayEnabledFlow(context).first()
            if (!isGatewayEnabled) return@runBlocking false
            val gatedPackages = Round3Prefs.startupGatewayPackagesFlow(context).first()
            packageName in gatedPackages
        }
    }
}
