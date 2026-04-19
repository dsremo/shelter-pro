# ShelterPro

**Freeze any installed app in-place. No cloning. No work profile. Instant thaw.**

Move your actual installed apps into a dead state — zero internet, zero permissions,
zero background activity. When you need one, thaw it in one tap and it picks up
exactly where it left off, data intact.

---

## The Problem It Solves

You have apps you need occasionally but don't want running all the time
(banking apps, social media, games, bloatware). You don't want to:

- Uninstall → reinstall every time (tedious, slow, lose data)
- Keep them installed (drain battery, leak data, use background internet)

ShelterPro freezes them in-place — data safe, instantly resumable, completely dead when not needed.

---

## What Happens When an App Is Frozen

| Resource | Status |
|---|---|
| Internet | ❌ Blocked (processes killed, VPN layer available) |
| Camera | ❌ Force-denied via Device Owner API |
| Microphone | ❌ Force-denied |
| Location | ❌ Force-denied |
| Contacts / SMS / Call logs | ❌ Force-denied |
| Background activity | ❌ All processes killed via setPackagesSuspended() |
| Launcher icon | ❌ Hidden via setApplicationHidden() |
| App data | ✅ Fully preserved |
| Thaw time | ✅ Under 1 second |

---

## How It Works (Technical)

No root. No cloning. No work profile. Uses Android's **Device Owner API**:

```
shelterApp(packageName):
  DPM.setPackagesSuspended(admin, [pkg], true)   // kill all processes
  DPM.setApplicationHidden(admin, pkg, true)     // remove from launcher
  DPM.setPermissionGrantState(DENIED) × 12 perms // block hardware access

unshelterApp(packageName):
  DPM.setPackagesSuspended(admin, [pkg], false)  // resume (instant)
  DPM.setApplicationHidden(admin, pkg, false)    // back in launcher
```

The same APIs are used by enterprise MDM systems (Google Workspace, etc.)
to manage corporate devices — battle-tested, stable, no root required.

---

## Setup (One-Time, 2 Minutes)

### Step 1: Install ShelterPro

Install the APK on your Android 8+ device.

### Step 2: Grant Device Owner (one ADB command)

Connect your phone to a PC with USB debugging enabled, then run:

```bash
adb shell dpm set-device-owner com.shelterpro/.admin.ShelterDeviceAdminReceiver
```

**Copy button is available inside the app on the setup screen.**

### Step 3: Open ShelterPro

It auto-detects Device Owner. You're ready.

---

## Features

| Feature | How |
|---|---|
| Freeze any user app | `setPackagesSuspended` + `setApplicationHidden` |
| Freeze system apps (bloatware) | Same APIs, guarded whitelist |
| Force-deny 12 privacy permissions | `setPermissionGrantState(DENIED)` |
| Instant thaw | Reverse the above in one tap |
| Freeze All / Thaw All | Bulk operations |
| Auto-freeze on screen lock | Foreground service + `ACTION_SCREEN_OFF` |
| Quick Settings tile | `TileService` — freeze/thaw without opening app |
| Network isolation (VPN layer) | Local VPN drops all traffic from frozen apps |
| Preserve data | App is hidden, not uninstalled |

---

## Building

Requires Android Studio Hedgehog+ and Android SDK 35.

```bash
git clone https://github.com/ashutosh/ShelterPro
cd ShelterPro
# Open in Android Studio → Run
# or:
./gradlew assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

---

## Privacy

ShelterPro collects zero data. All operations are local Android system API calls.
The VPN service drops packets locally — no traffic is routed through any server.
