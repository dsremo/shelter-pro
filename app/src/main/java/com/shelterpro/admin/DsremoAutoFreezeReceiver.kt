package com.shelterpro.admin

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log

class DsremoAutoFreezeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pkg = intent.getStringExtra(EXTRA_PACKAGE) ?: return
        Log.i(TAG, "Auto-freeze timer fired for $pkg")
        val pendingResult = goAsync()
        Thread {
            try {
                val mgr = ShelterManager(context.applicationContext)
                runCatching { mgr.shelterApp(pkg) }
                    .onFailure { error -> Log.e(TAG, "auto-freeze failed: $error") }
                clearSchedule(context, pkg)
            } finally {
                pendingResult.finish()
            }
        }.start()
    }

    companion object {
        private const val TAG = "DsremoAutoFreezeRx"
        const val ACTION = "com.shelterpro.action.DSREMO_AUTO_FREEZE"
        const val EXTRA_PACKAGE = "package"
        private const val SCHEDULES_PREFS = "dsremo_auto_freeze_schedules"
        private const val MIN_DURATION_MINUTES = 1
        private const val MAX_DURATION_MINUTES = 60 * 24 * 7
        private val PACKAGE_NAME_REGEX =
            Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

        private fun stableRequestCode(pkg: String): Int {
            var hash = 0
            for (ch in pkg) {
                hash = 31 * hash + ch.code
            }
            return (hash.toLong() xor ACTION.hashCode().toLong()).toInt()
        }

        private fun isValidPackageName(pkg: String): Boolean =
            PACKAGE_NAME_REGEX.matches(pkg) && pkg.length <= 255

        fun schedule(context: Context, pkg: String, durationMinutes: Int) {
            if (!isValidPackageName(pkg)) {
                Log.e(TAG, "schedule: refusing invalid package name '$pkg'")
                return
            }
            cancel(context, pkg)
            if (durationMinutes < MIN_DURATION_MINUTES) {
                Log.w(TAG, "schedule: durationMinutes=$durationMinutes below minimum $MIN_DURATION_MINUTES — ignoring")
                return
            }
            val clamped = durationMinutes.coerceIn(MIN_DURATION_MINUTES, MAX_DURATION_MINUTES)
            if (clamped != durationMinutes) {
                Log.w(TAG, "schedule: clamped duration from $durationMinutes to $clamped min for $pkg")
            }
            val triggerAt = System.currentTimeMillis() + clamped.toLong() * 60_000L
            val intent = Intent(context, DsremoAutoFreezeReceiver::class.java).apply {
                action = ACTION
                putExtra(EXTRA_PACKAGE, pkg)
            }
            val pi = PendingIntent.getBroadcast(
                context, stableRequestCode(pkg), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            scheduleExactOrFallback(am, triggerAt, pi, "scheduleFreeze($pkg)")
            context.getSharedPreferences(SCHEDULES_PREFS, Context.MODE_PRIVATE)
                .edit().putLong(pkg, triggerAt).apply()
            Log.i(TAG, "Scheduled freeze for $pkg in $clamped min")
        }

        private fun scheduleExactOrFallback(
            am: AlarmManager,
            triggerAt: Long,
            pi: PendingIntent,
            label: String,
        ) {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { am.canScheduleExactAlarms() }.getOrDefault(false)
            } else true
            if (canExact) {
                val exactSucceeded = runCatching {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                }.onFailure { error ->
                    Log.w(TAG, "$label: setExactAndAllowWhileIdle threw ($error) — falling back to inexact")
                }.isSuccess
                if (exactSucceeded) return
            } else {
                Log.w(TAG, "$label: SCHEDULE_EXACT_ALARM not granted — using inexact alarm")
            }
            runCatching {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }.onFailure { error ->
                Log.e(TAG, "$label: inexact setAndAllowWhileIdle also failed: $error")
            }
        }

        fun cancel(context: Context, pkg: String) {
            val intent = Intent(context, DsremoAutoFreezeReceiver::class.java).apply {
                action = ACTION
                putExtra(EXTRA_PACKAGE, pkg)
            }
            val pi = PendingIntent.getBroadcast(
                context, stableRequestCode(pkg), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.cancel(pi)
            clearSchedule(context, pkg)
        }

        private fun clearSchedule(context: Context, pkg: String) {
            context.getSharedPreferences(SCHEDULES_PREFS, Context.MODE_PRIVATE)
                .edit().remove(pkg).apply()
        }

        fun getScheduledFreezeAt(context: Context, pkg: String): Long {
            val prefs = context.getSharedPreferences(SCHEDULES_PREFS, Context.MODE_PRIVATE)
            return runCatching { prefs.getLong(pkg, 0L) }.getOrElse { 0L }
        }

        fun rescheduleAllAfterBoot(context: Context) {
            val prefs = context.getSharedPreferences(SCHEDULES_PREFS, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val snapshot = prefs.all
            for ((pkg, rawValue) in snapshot) {
                if (!isValidPackageName(pkg)) {
                    Log.w(TAG, "rescheduleAfterBoot: dropping invalid pkg entry '$pkg'")
                    prefs.edit().remove(pkg).apply()
                    continue
                }
                val triggerAt = when (rawValue) {
                    is Long -> rawValue
                    is Int -> rawValue.toLong()
                    is String -> rawValue.toLongOrNull()
                    else -> null
                }
                if (triggerAt == null) {
                    Log.w(TAG, "rescheduleAfterBoot: dropping non-Long entry $pkg=${rawValue?.javaClass?.simpleName}")
                    prefs.edit().remove(pkg).apply()
                    continue
                }
                val intent = Intent(context, DsremoAutoFreezeReceiver::class.java).apply {
                    action = ACTION
                    putExtra(EXTRA_PACKAGE, pkg)
                }
                val pi = PendingIntent.getBroadcast(
                    context, stableRequestCode(pkg), intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                val fireAt = if (triggerAt <= now) now + 30_000L else triggerAt
                scheduleExactOrFallback(am, fireAt, pi, "rescheduleAfterBoot($pkg)")
            }
        }
    }
}
