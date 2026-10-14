package com.shelterpro.feature

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.shelterpro.admin.ShelterManager
import com.shelterpro.util.UsageStatsHelper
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

private val Context.round4DataStore by preferencesDataStore("shelter_round4")

object Round4Prefs {

    val FOCUS_TIMER_DEFAULT_MINUTES = intPreferencesKey("focus_timer_default_minutes")
    val TIME_OF_DAY_CAPS_JSON = stringPreferencesKey("time_of_day_caps_json")
    val LAUNCH_CONFIRM_PACKAGES = stringSetPreferencesKey("launch_confirm_packages")
    val BEDTIME_AUTOMATIC_ENABLED = booleanPreferencesKey("bedtime_automatic_enabled")
    val BEDTIME_AUTOMATIC_PACKAGES = stringSetPreferencesKey("bedtime_automatic_packages")
    val BEDTIME_START_HOUR = intPreferencesKey("bedtime_start_hour")
    val BEDTIME_END_HOUR = intPreferencesKey("bedtime_end_hour")
    val WEEKLY_REPORT_ENABLED = booleanPreferencesKey("weekly_report_enabled")
    val LAST_WEEKLY_REPORT_MS = longPreferencesKey("last_weekly_report_ms")
    val STATS_HISTORY_JSON = stringPreferencesKey("stats_history_json")
    val SSO_BACKUP_ENABLED = booleanPreferencesKey("sso_backup_enabled")

    fun focusTimerDefaultMinutesFlow(context: Context): Flow<Int> =
        context.round4DataStore.data.map { preferences -> preferences[FOCUS_TIMER_DEFAULT_MINUTES] ?: 25 }

    fun timeOfDayCapsJsonFlow(context: Context): Flow<String> =
        context.round4DataStore.data.map { preferences -> preferences[TIME_OF_DAY_CAPS_JSON] ?: "{}" }

    fun launchConfirmPackagesFlow(context: Context): Flow<Set<String>> =
        context.round4DataStore.data.map { preferences -> preferences[LAUNCH_CONFIRM_PACKAGES] ?: emptySet() }

    fun bedtimeAutomaticEnabledFlow(context: Context): Flow<Boolean> =
        context.round4DataStore.data.map { preferences -> preferences[BEDTIME_AUTOMATIC_ENABLED] ?: false }

    fun bedtimeAutomaticPackagesFlow(context: Context): Flow<Set<String>> =
        context.round4DataStore.data.map { preferences -> preferences[BEDTIME_AUTOMATIC_PACKAGES] ?: emptySet() }

    fun bedtimeStartHourFlow(context: Context): Flow<Int> =
        context.round4DataStore.data.map { preferences -> preferences[BEDTIME_START_HOUR] ?: 22 }

    fun bedtimeEndHourFlow(context: Context): Flow<Int> =
        context.round4DataStore.data.map { preferences -> preferences[BEDTIME_END_HOUR] ?: 6 }

    fun weeklyReportEnabledFlow(context: Context): Flow<Boolean> =
        context.round4DataStore.data.map { preferences -> preferences[WEEKLY_REPORT_ENABLED] ?: true }

    fun lastWeeklyReportMsFlow(context: Context): Flow<Long> =
        context.round4DataStore.data.map { preferences -> preferences[LAST_WEEKLY_REPORT_MS] ?: 0L }

    fun statsHistoryJsonFlow(context: Context): Flow<String> =
        context.round4DataStore.data.map { preferences -> preferences[STATS_HISTORY_JSON] ?: "[]" }

    fun ssoBackupEnabledFlow(context: Context): Flow<Boolean> =
        context.round4DataStore.data.map { preferences -> preferences[SSO_BACKUP_ENABLED] ?: false }

    suspend fun setFocusTimerDefaultMinutes(context: Context, minutes: Int) {
        context.round4DataStore.edit { editor -> editor[FOCUS_TIMER_DEFAULT_MINUTES] = minutes }
    }

    suspend fun setTimeOfDayCapsJson(context: Context, jsonText: String) {
        context.round4DataStore.edit { editor -> editor[TIME_OF_DAY_CAPS_JSON] = jsonText }
    }

    suspend fun setLaunchConfirmPackages(context: Context, packageSet: Set<String>) {
        context.round4DataStore.edit { editor -> editor[LAUNCH_CONFIRM_PACKAGES] = packageSet }
    }

    suspend fun setBedtimeAutomaticEnabled(context: Context, enabled: Boolean) {
        context.round4DataStore.edit { editor -> editor[BEDTIME_AUTOMATIC_ENABLED] = enabled }
    }

    suspend fun setBedtimeAutomaticPackages(context: Context, packageSet: Set<String>) {
        context.round4DataStore.edit { editor -> editor[BEDTIME_AUTOMATIC_PACKAGES] = packageSet }
    }

    suspend fun setBedtimeHours(context: Context, startHour: Int, endHour: Int) {
        context.round4DataStore.edit { editor ->
            editor[BEDTIME_START_HOUR] = startHour
            editor[BEDTIME_END_HOUR] = endHour
        }
    }

    suspend fun setWeeklyReportEnabled(context: Context, enabled: Boolean) {
        context.round4DataStore.edit { editor -> editor[WEEKLY_REPORT_ENABLED] = enabled }
    }

    suspend fun setLastWeeklyReportMs(context: Context, timestampMs: Long) {
        context.round4DataStore.edit { editor -> editor[LAST_WEEKLY_REPORT_MS] = timestampMs }
    }

    suspend fun setStatsHistoryJson(context: Context, jsonText: String) {
        context.round4DataStore.edit { editor -> editor[STATS_HISTORY_JSON] = jsonText }
    }

    suspend fun setSsoBackupEnabled(context: Context, enabled: Boolean) {
        context.round4DataStore.edit { editor -> editor[SSO_BACKUP_ENABLED] = enabled }
    }
}

data class FocusModeRequest(val durationMinutes: Int, val targetPackages: Set<String>)

object FocusModeTimer {

    fun start(context: Context, focusRequest: FocusModeRequest) {
        FocusSession.start(context, focusRequest.durationMinutes, focusRequest.targetPackages)
        runBlocking { Round4Prefs.setFocusTimerDefaultMinutes(context, focusRequest.durationMinutes) }
    }

    fun stop(context: Context) {
        FocusSession.cancel(context)
    }

    fun describeRemainingMinutes(endMs: Long): Int {
        val deltaMs = endMs - System.currentTimeMillis()
        if (deltaMs <= 0) return 0
        return ((deltaMs + 59_999L) / 60_000L).toInt()
    }
}

data class TimeOfDayCap(val packageName: String, val dailyMinutes: Int)

object TimeOfDayCaps {

    fun parseFromJson(jsonText: String): List<TimeOfDayCap> {
        val rootObject = runCatching { JSONObject(jsonText) }.getOrElse { return emptyList() }
        val results = mutableListOf<TimeOfDayCap>()
        val keyIterator = rootObject.keys()
        while (keyIterator.hasNext()) {
            val packageName = keyIterator.next()
            val minutesValue = rootObject.optInt(packageName, -1)
            if (minutesValue >= 0) results.add(TimeOfDayCap(packageName, minutesValue))
        }
        return results.sortedBy { capEntry -> capEntry.packageName }
    }

    fun serializeToJson(capList: List<TimeOfDayCap>): String {
        val rootObject = JSONObject()
        for (capEntry in capList) {
            rootObject.put(capEntry.packageName, capEntry.dailyMinutes)
        }
        return rootObject.toString()
    }

    suspend fun loadCurrentCaps(context: Context): List<TimeOfDayCap> {
        val jsonText = Round4Prefs.timeOfDayCapsJsonFlow(context).first()
        return parseFromJson(jsonText)
    }

    suspend fun saveCaps(context: Context, capList: List<TimeOfDayCap>) {
        Round4Prefs.setTimeOfDayCapsJson(context, serializeToJson(capList))
    }

    fun computeOverCapPackages(capList: List<TimeOfDayCap>, todayUsageMap: Map<String, UsageStatsHelper.UsageInfo>): List<String> {
        val results = mutableListOf<String>()
        for (capEntry in capList) {
            if (capEntry.dailyMinutes <= 0) continue
            val usedMs = todayUsageMap[capEntry.packageName]?.foregroundTimeMs ?: 0L
            val usedMinutes = usedMs / 60_000L
            if (usedMinutes >= capEntry.dailyMinutes) {
                results.add(capEntry.packageName)
            }
        }
        return results
    }

    fun enforce(context: Context) {
        val applicationContext = context.applicationContext
        val capList = runBlocking { loadCurrentCaps(applicationContext) }
        if (capList.isEmpty()) return
        val usageMap = UsageStatsHelper.queryTodayUsage(applicationContext)
        val overCapPackages = computeOverCapPackages(capList, usageMap)
        if (overCapPackages.isEmpty()) return
        val shelterManager = ShelterManager(applicationContext)
        for (packageName in overCapPackages) {
            shelterManager.shelterApp(packageName)
        }
    }
}

class TimeOfDayCapsAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_TIME_CAPS_CHECK) return
        val backgroundScope = CoroutineScope(Dispatchers.IO)
        backgroundScope.launch {
            runCatching { TimeOfDayCaps.enforce(context) }
                .onFailure { Log.e("TimeOfDayCapsAlarm", "enforce failed: $it") }
            scheduleNextCheck(context)
        }
    }

    companion object {
        const val ACTION_TIME_CAPS_CHECK = "com.shelterpro.action.TIME_CAPS_CHECK"
        private const val REQUEST_CODE = 9301
        private const val INTERVAL_MS = 15L * 60L * 1000L

        fun scheduleNextCheck(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val nextTriggerMs = System.currentTimeMillis() + INTERVAL_MS
            val intent = Intent(ACTION_TIME_CAPS_CHECK).setPackage(context.packageName)
            val pendingIntent = PendingIntent.getBroadcast(
                context, REQUEST_CODE, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            runCatching {
                alarmManager.set(AlarmManager.RTC_WAKEUP, nextTriggerMs, pendingIntent)
            }
        }

        fun cancel(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(ACTION_TIME_CAPS_CHECK).setPackage(context.packageName)
            val pendingIntent = PendingIntent.getBroadcast(
                context, REQUEST_CODE, intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pendingIntent != null) alarmManager.cancel(pendingIntent)
        }
    }
}

object LaunchConfirmationGate {

    suspend fun shouldRequireConfirmation(context: Context, packageName: String): Boolean {
        val packageSet = Round4Prefs.launchConfirmPackagesFlow(context).first()
        return packageName in packageSet
    }

    suspend fun togglePackage(context: Context, packageName: String, enabled: Boolean) {
        val current = Round4Prefs.launchConfirmPackagesFlow(context).first().toMutableSet()
        if (enabled) current.add(packageName) else current.remove(packageName)
        Round4Prefs.setLaunchConfirmPackages(context, current)
    }
}

object BedtimeAutomaticMode {

    private const val ENTERTAINMENT_HINT_PACKAGES = "com.google.android.youtube,com.instagram.android,com.zhiliaoapp.musically,com.facebook.katana,com.snapchat.android,com.netflix.mediaclient,com.spotify.music,com.reddit.frontpage"

    private const val ACTION_BEDTIME_FREEZE = "com.shelterpro.action.BEDTIME_AUTO_FREEZE"
    private const val ACTION_BEDTIME_THAW = "com.shelterpro.action.BEDTIME_AUTO_THAW"
    private const val REQUEST_CODE_FREEZE = 9311
    private const val REQUEST_CODE_THAW = 9312

    fun defaultEntertainmentSuggestionList(): List<String> = ENTERTAINMENT_HINT_PACKAGES.split(",")

    fun reschedule(context: Context) {
        val applicationContext = context.applicationContext
        val backgroundScope = CoroutineScope(Dispatchers.IO)
        backgroundScope.launch {
            val isEnabled = Round4Prefs.bedtimeAutomaticEnabledFlow(applicationContext).first()
            val startHour = Round4Prefs.bedtimeStartHourFlow(applicationContext).first()
            val endHour = Round4Prefs.bedtimeEndHourFlow(applicationContext).first()
            val alarmManager = applicationContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val freezeIntent = PendingIntent.getBroadcast(
                applicationContext, REQUEST_CODE_FREEZE,
                Intent(ACTION_BEDTIME_FREEZE).setPackage(applicationContext.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val thawIntent = PendingIntent.getBroadcast(
                applicationContext, REQUEST_CODE_THAW,
                Intent(ACTION_BEDTIME_THAW).setPackage(applicationContext.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            alarmManager.cancel(freezeIntent)
            alarmManager.cancel(thawIntent)
            if (!isEnabled) return@launch
            val nextStartMs = nextOccurrenceOfHour(startHour)
            val nextEndMs = nextOccurrenceOfHour(endHour)
            runCatching {
                alarmManager.set(AlarmManager.RTC_WAKEUP, nextStartMs, freezeIntent)
                alarmManager.set(AlarmManager.RTC_WAKEUP, nextEndMs, thawIntent)
            }
        }
    }

    private fun nextOccurrenceOfHour(targetHour: Int): Long {
        val calendar = Calendar.getInstance()
        calendar.set(Calendar.HOUR_OF_DAY, targetHour)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        if (calendar.timeInMillis <= System.currentTimeMillis()) {
            calendar.add(Calendar.DAY_OF_MONTH, 1)
        }
        return calendar.timeInMillis
    }

    const val ACTION_FREEZE_PUBLIC = ACTION_BEDTIME_FREEZE
    const val ACTION_THAW_PUBLIC = ACTION_BEDTIME_THAW
}

class BedtimeAutomaticReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val applicationContext = context.applicationContext
        val backgroundScope = CoroutineScope(Dispatchers.IO)
        backgroundScope.launch {
            val targetPackages = Round4Prefs.bedtimeAutomaticPackagesFlow(applicationContext).first()
            if (targetPackages.isEmpty()) {
                BedtimeAutomaticMode.reschedule(applicationContext)
                return@launch
            }
            val shelterManager = ShelterManager(applicationContext)
            when (intent.action) {
                BedtimeAutomaticMode.ACTION_FREEZE_PUBLIC -> {
                    for (packageName in targetPackages) {
                        shelterManager.shelterApp(packageName)
                    }
                }
                BedtimeAutomaticMode.ACTION_THAW_PUBLIC -> {
                    shelterManager.unshelterBatch(targetPackages)
                }
            }
            BedtimeAutomaticMode.reschedule(applicationContext)
        }
    }
}

object OneTapUnfreezeAll {

    fun execute(context: Context): Int {
        val shelterManager = ShelterManager(context)
        val frozenList = shelterManager.getShelteredApps()
        if (frozenList.isEmpty()) return 0
        shelterManager.unshelterBatch(frozenList)
        return frozenList.size
    }
}

data class StatisticsDataPoint(val dayKey: String, val freezeCount: Int, val foregroundMinutes: Long)

object StatisticsAggregator {

    private fun dayKey(timestampMs: Long): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(timestampMs))

    fun loadHistory(jsonText: String): List<StatisticsDataPoint> {
        val rootArray = runCatching { JSONArray(jsonText) }.getOrElse { return emptyList() }
        val results = mutableListOf<StatisticsDataPoint>()
        for (entryIndex in 0 until rootArray.length()) {
            val entryObject = rootArray.optJSONObject(entryIndex) ?: continue
            results.add(
                StatisticsDataPoint(
                    dayKey = entryObject.optString("day"),
                    freezeCount = entryObject.optInt("freezes"),
                    foregroundMinutes = entryObject.optLong("fgMinutes")
                )
            )
        }
        return results
    }

    fun serializeHistory(historyList: List<StatisticsDataPoint>): String {
        val rootArray = JSONArray()
        for (entry in historyList) {
            val entryObject = JSONObject()
            entryObject.put("day", entry.dayKey)
            entryObject.put("freezes", entry.freezeCount)
            entryObject.put("fgMinutes", entry.foregroundMinutes)
            rootArray.put(entryObject)
        }
        return rootArray.toString()
    }

    suspend fun recordTodayDataPoint(context: Context, todayUsageMs: Long, freezesToday: Int) {
        val existingHistory = loadHistory(Round4Prefs.statsHistoryJsonFlow(context).first())
        val todayKey = dayKey(System.currentTimeMillis())
        val withoutToday = existingHistory.filter { entry -> entry.dayKey != todayKey }
        val totalMinutes = todayUsageMs / 60_000L
        val updatedHistory = (withoutToday + StatisticsDataPoint(todayKey, freezesToday, totalMinutes))
            .takeLast(60)
        Round4Prefs.setStatsHistoryJson(context, serializeHistory(updatedHistory))
    }

    fun buildBarChartBuckets(historyList: List<StatisticsDataPoint>, bucketCount: Int = 7): List<Pair<String, Int>> {
        return historyList.takeLast(bucketCount).map { entry -> entry.dayKey to entry.freezeCount }
    }
}

object WeeklyReportNotifier {

    private const val CHANNEL_ID = "shelterpro.weekly.report"
    private const val NOTIFICATION_ID = 9401
    private const val WEEK_MS = 7L * 24L * 60L * 60L * 1000L

    fun maybeFireWeeklyReport(context: Context) {
        val applicationContext = context.applicationContext
        val backgroundScope = CoroutineScope(Dispatchers.IO)
        backgroundScope.launch {
            val isEnabled = Round4Prefs.weeklyReportEnabledFlow(applicationContext).first()
            if (!isEnabled) return@launch
            val lastReportMs = Round4Prefs.lastWeeklyReportMsFlow(applicationContext).first()
            val nowMs = System.currentTimeMillis()
            if (nowMs - lastReportMs < WEEK_MS) return@launch
            val isSunday = Calendar.getInstance().get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY
            if (!isSunday) return@launch
            postReport(applicationContext)
            Round4Prefs.setLastWeeklyReportMs(applicationContext, nowMs)
        }
    }

    fun forcePostReport(context: Context) {
        postReport(context.applicationContext)
    }

    private fun postReport(context: Context) {
        val historyList = StatisticsAggregator.loadHistory(
            runBlocking { Round4Prefs.statsHistoryJsonFlow(context).first() }
        )
        val lastSeven = historyList.takeLast(7)
        val totalForegroundMinutes = lastSeven.sumOf { entry -> entry.foregroundMinutes }
        val savedHours = (totalForegroundMinutes / 60L).coerceAtLeast(0)
        val totalFreezes = lastSeven.sumOf { entry -> entry.freezeCount }
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureChannel(notificationManager)
        val notificationBuilder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_recent_history)
            .setContentTitle("Weekly screen-time report")
            .setContentText("You froze $totalFreezes apps and saved roughly $savedHours hours this week.")
            .setStyle(NotificationCompat.BigTextStyle().bigText(
                "ShelterPro weekly summary:\n" +
                "- $totalFreezes app freezes\n" +
                "- ~${totalForegroundMinutes} minutes of monitored foreground time\n" +
                "- ~${savedHours}h of avoided distractions"
            ))
            .setAutoCancel(true)
        notificationManager.notify(NOTIFICATION_ID, notificationBuilder.build())
    }

    private fun ensureChannel(notificationManager: NotificationManager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val existingChannel = notificationManager.getNotificationChannel(CHANNEL_ID)
        if (existingChannel != null) return
        val newChannel = NotificationChannel(
            CHANNEL_ID,
            "Weekly screen-time report",
            NotificationManager.IMPORTANCE_LOW
        ).apply { description = "Sunday recap of your shelter activity" }
        notificationManager.createNotificationChannel(newChannel)
    }
}

object Round4SsoBackup {

    private const val CLOUD_PATH = "v1/round4-config.json"

    fun isAvailable(context: Context): Boolean = runCatching {
        com.shelterpro.dsremo.DsremoCloudCommon.isSignedIn(context)
    }.getOrElse { false }

    suspend fun buildBackupJson(context: Context): String {
        val rootObject = JSONObject()
        rootObject.put("focusTimerDefaultMinutes", Round4Prefs.focusTimerDefaultMinutesFlow(context).first())
        rootObject.put("timeOfDayCaps", JSONObject(Round4Prefs.timeOfDayCapsJsonFlow(context).first()))
        rootObject.put("launchConfirmPackages", JSONArray(Round4Prefs.launchConfirmPackagesFlow(context).first().toList()))
        rootObject.put("bedtimeEnabled", Round4Prefs.bedtimeAutomaticEnabledFlow(context).first())
        rootObject.put("bedtimePackages", JSONArray(Round4Prefs.bedtimeAutomaticPackagesFlow(context).first().toList()))
        rootObject.put("bedtimeStartHour", Round4Prefs.bedtimeStartHourFlow(context).first())
        rootObject.put("bedtimeEndHour", Round4Prefs.bedtimeEndHourFlow(context).first())
        rootObject.put("weeklyReportEnabled", Round4Prefs.weeklyReportEnabledFlow(context).first())
        rootObject.put("statsHistory", JSONArray(Round4Prefs.statsHistoryJsonFlow(context).first()))
        rootObject.put("exportedAt", System.currentTimeMillis())
        return rootObject.toString()
    }

    fun uploadHeadless(context: Context): String {
        if (!isAvailable(context)) return "{\"ok\":false,\"reason\":\"not_signed_in\"}"
        return runCatching {
            val payloadText = runBlocking { buildBackupJson(context) }
            val payloadBytes = payloadText.toByteArray(Charsets.UTF_8)
            val result = com.dsremo.sso.DsremoSso.putData(
                context.applicationContext, CLOUD_PATH, payloadBytes, "application/json"
            )
            "{\"ok\":${result.isOk()},\"code\":${result.code},\"bytes\":${payloadBytes.size}}"
        }.getOrElse { error ->
            Log.e("Round4SsoBackup", "uploadHeadless failed: $error")
            "{\"ok\":false,\"reason\":\"exception\"}"
        }
    }

    fun downloadHeadless(context: Context): String {
        if (!isAvailable(context)) return "{\"ok\":false,\"reason\":\"not_signed_in\"}"
        return runCatching {
            val result = com.dsremo.sso.DsremoSso.getData(context.applicationContext, CLOUD_PATH)
            if (result.code == 404) return@runCatching "{\"ok\":false,\"reason\":\"no_backup\"}"
            if (!result.isOk()) return@runCatching "{\"ok\":false,\"code\":${result.code}}"
            val payloadBytes: ByteArray = result.body ?: return@runCatching "{\"ok\":false,\"reason\":\"empty_body\"}"
            runBlocking { applyBackup(context, String(payloadBytes, Charsets.UTF_8)) }
            "{\"ok\":true,\"bytes\":${payloadBytes.size}}"
        }.getOrElse { error ->
            Log.e("Round4SsoBackup", "downloadHeadless failed: $error")
            "{\"ok\":false,\"reason\":\"exception\"}"
        }
    }

    suspend fun applyBackup(context: Context, jsonText: String) {
        val rootObject = runCatching { JSONObject(jsonText) }.getOrNull() ?: return
        Round4Prefs.setFocusTimerDefaultMinutes(context, rootObject.optInt("focusTimerDefaultMinutes", 25))
        Round4Prefs.setTimeOfDayCapsJson(context, rootObject.optJSONObject("timeOfDayCaps")?.toString() ?: "{}")
        Round4Prefs.setLaunchConfirmPackages(context, jsonArrayToStringSet(rootObject.optJSONArray("launchConfirmPackages")))
        Round4Prefs.setBedtimeAutomaticEnabled(context, rootObject.optBoolean("bedtimeEnabled", false))
        Round4Prefs.setBedtimeAutomaticPackages(context, jsonArrayToStringSet(rootObject.optJSONArray("bedtimePackages")))
        Round4Prefs.setBedtimeHours(
            context,
            rootObject.optInt("bedtimeStartHour", 22),
            rootObject.optInt("bedtimeEndHour", 6)
        )
        Round4Prefs.setWeeklyReportEnabled(context, rootObject.optBoolean("weeklyReportEnabled", true))
        rootObject.optJSONArray("statsHistory")?.let { historyArray ->
            Round4Prefs.setStatsHistoryJson(context, historyArray.toString())
        }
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
