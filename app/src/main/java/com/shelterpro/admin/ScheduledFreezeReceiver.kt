package com.shelterpro.admin

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.shelterpro.model.FreezeSchedule
import com.shelterpro.util.ActivityLog
import com.shelterpro.util.SchedulesStore
import kotlinx.coroutines.runBlocking
import java.util.Calendar

class ScheduledFreezeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val packageName = intent.getStringExtra(EXTRA_PACKAGE) ?: return
        val operation = intent.getStringExtra(EXTRA_OPERATION) ?: return
        val appContext = context.applicationContext
        val pendingResult = goAsync()
        Thread {
            try {
                val shelterManager = ShelterManager(appContext)
                if (operation == OPERATION_FREEZE) {
                    val success = runCatching { shelterManager.shelterApp(packageName) }.getOrElse { false }
                    if (success) {
                        ActivityLog.record(appContext, ActivityLog.Actions.SCHEDULE_FREEZE, packageName,
                            "Scheduled freeze fired")
                    }
                } else if (operation == OPERATION_THAW) {
                    val success = runCatching { shelterManager.unshelterApp(packageName) }.getOrElse { false }
                    if (success) {
                        ActivityLog.record(appContext, ActivityLog.Actions.SCHEDULE_THAW, packageName,
                            "Scheduled thaw fired")
                    }
                }
                rescheduleNext(appContext, packageName)
            } finally {
                pendingResult.finish()
            }
        }.start()
    }

    companion object {
        private const val TAG = "ScheduledFreezeRx"
        const val ACTION = "com.shelterpro.action.SCHEDULED_FREEZE"
        const val EXTRA_PACKAGE = "package"
        const val EXTRA_OPERATION = "operation"
        const val OPERATION_FREEZE = "freeze"
        const val OPERATION_THAW = "thaw"

        private fun requestCodeFor(packageName: String, operation: String): Int {
            var hash = 0
            for (character in packageName) hash = 31 * hash + character.code
            for (character in operation) hash = 31 * hash + character.code
            return (hash.toLong() xor ACTION.hashCode().toLong()).toInt()
        }

        fun scheduleAll(context: Context, schedules: List<FreezeSchedule>) {
            for (schedule in schedules.filter { it.enabled }) {
                scheduleNext(context, schedule)
            }
        }

        fun cancelAll(context: Context, packageName: String) {
            cancelOperation(context, packageName, OPERATION_FREEZE)
            cancelOperation(context, packageName, OPERATION_THAW)
        }

        private fun cancelOperation(context: Context, packageName: String, operation: String) {
            val intent = Intent(context, ScheduledFreezeReceiver::class.java).apply {
                action = ACTION
                putExtra(EXTRA_PACKAGE, packageName)
                putExtra(EXTRA_OPERATION, operation)
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context, requestCodeFor(packageName, operation), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarmManager.cancel(pendingIntent)
        }

        private fun rescheduleNext(context: Context, packageName: String) {
            val schedules = runBlocking { SchedulesStore.loadSchedules(context) }
                .filter { it.packageName == packageName && it.enabled }
            for (schedule in schedules) {
                scheduleNext(context, schedule)
            }
        }

        fun scheduleNext(context: Context, schedule: FreezeSchedule) {
            val freezeTime = nextTriggerMs(schedule.startMinuteOfDay, schedule.days)
            val thawTime = nextTriggerMs(schedule.endMinuteOfDay, schedule.days)
            scheduleAlarm(context, schedule.packageName, OPERATION_FREEZE, freezeTime)
            scheduleAlarm(context, schedule.packageName, OPERATION_THAW, thawTime)
        }

        private fun scheduleAlarm(
            context: Context,
            packageName: String,
            operation: String,
            triggerAtMs: Long,
        ) {
            val intent = Intent(context, ScheduledFreezeReceiver::class.java).apply {
                action = ACTION
                putExtra(EXTRA_PACKAGE, packageName)
                putExtra(EXTRA_OPERATION, operation)
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context, requestCodeFor(packageName, operation), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
            } else true
            if (canExact) {
                val exactScheduled = runCatching {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pendingIntent)
                }.isSuccess
                if (exactScheduled) return
            }
            runCatching {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pendingIntent)
            }.onFailure { error -> Log.e(TAG, "scheduleAlarm fallback failed for $packageName: $error") }
        }

        private fun nextTriggerMs(minuteOfDay: Int, allowedDays: Set<Int>): Long {
            val now = Calendar.getInstance()
            val target = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, minuteOfDay / 60)
                set(Calendar.MINUTE, minuteOfDay % 60)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            for (dayOffset in 0..7) {
                val candidate = target.clone() as Calendar
                candidate.add(Calendar.DAY_OF_YEAR, dayOffset)
                if (candidate.timeInMillis <= now.timeInMillis) continue
                if (candidate.get(Calendar.DAY_OF_WEEK) in allowedDays) {
                    return candidate.timeInMillis
                }
            }
            return target.timeInMillis + 24L * 60L * 60L * 1000L
        }

        fun rescheduleAllFromStore(context: Context) {
            val schedules = runBlocking { SchedulesStore.loadSchedules(context) }
            scheduleAll(context, schedules)
        }
    }
}
