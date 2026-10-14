# Shelter-Pro — external app IPC API

Shelter-Pro exposes two confirmation-gated Activities that any other app on the device can launch to delegate freeze / permission-revoke work to Shelter-Pro's Device Owner privileges. dsremo-shield was the first consumer; the surface is open for anything else.

Every operation requires the user to tap "Confirm" in a Shelter-Pro dialog — there is no silent path. This is deliberate so a malicious or buggy caller can't silently freeze WhatsApp / banking apps / etc.

## Surface 1 — `com.shelterpro.dsremo.FreezeRequestActivity`

Freeze (hide + suspend + deny privacy permissions on) a single app via DPM.

```kotlin
val freezeIntent = Intent()
    .setClassName("com.shelterpro", "com.shelterpro.dsremo.FreezeRequestActivity")
    .putExtra("package_name", "com.example.target")
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
startActivity(freezeIntent)
```

User sees: "an external app is requesting to freeze the app: `com.example.target`" + Freeze / Cancel. On Freeze: `ShelterManager.shelterApp(packageName)` runs with the full DPM grant flow.

## Surface 2 — `com.shelterpro.dsremo.PermissionRevokeRequestActivity`

Revoke a set of runtime permissions on a single app for a chosen duration. App keeps running, just loses those permissions until restored.

```kotlin
val revokeIntent = Intent()
    .setClassName("com.shelterpro", "com.shelterpro.dsremo.PermissionRevokeRequestActivity")
    .putExtra("package_name", "com.example.target")
    .putExtra("permissions", arrayOf(
        "android.permission.ACCESS_FINE_LOCATION",
        "android.permission.CAMERA",
        "android.permission.RECORD_AUDIO",
    ))
    .putExtra("duration_minutes", 60)  // 0 = until I restore; >0 = auto-restore after that many minutes
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
startActivity(revokeIntent)
```

What Shelter-Pro does:
1. Filters the permissions list down to those the target app *currently* holds (granted at runtime). If none match, shows a "Nothing to revoke" dialog and exits.
2. Shows a confirmation dialog with the filtered list + duration in plain language ("for 1 hour" / "for 2 days" / "indefinitely (until you restore)").
3. On confirm: `DevicePolicyManager.setPermissionGrantState(admin, packageName, perm, PERMISSION_GRANT_STATE_DENIED)` for each.
4. Persists the revocation entry in `SharedPreferences("dsremo_permission_revocations")` so restart survives.
5. If `duration_minutes > 0`, schedules `AlarmManager.setExactAndAllowWhileIdle` pointing at `PermissionRestoreAlarmReceiver` for that timestamp.

When the alarm fires:
- `setPermissionGrantState(admin, packageName, perm, PERMISSION_GRANT_STATE_DEFAULT)` for each persisted permission → app falls back to the user's standard runtime grant flow.
- Persisted entry is cleared.

If the device reboots while a revocation is active:
- `PermissionRestoreAlarmReceiver` re-reads `ACTION_BOOT_COMPLETED`.
- For each pending entry: if deadline already passed, restore immediately; otherwise re-arm the alarm with the remaining time.

## Why Activity, not BroadcastReceiver

A BroadcastReceiver would let any app silently freeze the user's apps. An Activity forces the OS to show our confirmation dialog before any DPM call runs. The user is the only authority that can OK the operation.

## Permission requirements for the caller

None beyond launching the Intent. The caller doesn't need DPM rights itself, doesn't need any signature match, doesn't need to be in any allowlist. Shelter-Pro is the only thing with DPM and it handles all the privileged work. The caller just provides the *intent*.

## What this enables (current + future)

- **dsremo-shield** (v0.3) — surfaces tracker-heavy / risky apps from a privacy-audit view, then lets the user one-tap freeze or revoke risky perms with a timer.
- **dsremo-tracker** (queued) — auto-freeze games on study days via the tracker's schedule engine.
- **scripts / CLI** — power users can `am start -n com.shelterpro/.dsremo.PermissionRevokeRequestActivity --es package_name X --esa permissions Y --ei duration_minutes Z` to fire individual revocations without writing an app.

## Compatibility note

Available from Shelter-Pro versionCode 11 (versionName 2.4.5). Earlier installs need to update to expose these Activities. Callers should `packageManager.resolveActivity(intent, 0)` to detect whether the API is available on this device and either offer a fallback (in-Shelter-Pro UI link) or hide the action.

## Linked

- [[shelter-pro-v2]]
- [[session-2026-06-19-features-sprint]]
- [[dsremo-cli-receiver-auth]] (the older token-based broadcast pattern; this is the user-confirmation-gated successor for cross-app calls)
