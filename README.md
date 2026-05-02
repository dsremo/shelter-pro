# ShelterPro

Freeze any installed Android app in-place. No cloning. No work profile. Instant thaw.

Move your actual installed apps into a dead state with zero internet, zero permissions, and zero background activity. When you need one, thaw it in one tap and it picks up exactly where it left off, data intact.

---

## Read this before you install

ShelterPro takes the **Device Owner** role on your phone. Device Owner is a privileged Android API normally reserved for enterprise MDM software. Running this app on your daily-driver phone has real consequences you should understand:

> **Warning: Device Owner is irreversible without a factory reset.**
>
> - To set Device Owner, you must remove every Google and work account from the phone first. If any account is present, Android refuses, and partially-completed setups can leave the device in a state where the only fix is **fastboot wipe / factory reset, which destroys all data on the phone**.
> - Once Device Owner is granted, the only way to remove it is `dpm remove-active-admin` from the app itself, or a full factory reset.
> - Suspending or hiding the wrong system package (dialer, telephony provider, package installer, settings, system UI) can brick the phone for normal use until you boot into recovery and wipe data. ShelterPro guards a whitelist of critical packages, but **on heavily-customised OEM ROMs (Motorola, OnePlus, Xiaomi, Samsung) the protected list may not be exhaustive.**
> - **Try this first on a spare device or an emulator.** Do not test on a phone whose data you cannot afford to lose.

By installing ShelterPro you accept that you may have to factory-reset your phone if anything goes wrong. This software is provided as-is with no warranty.

---

## What it does

You have apps you need occasionally but don't want running all the time: banking apps, social media, games, OEM bloatware. Your options today are:

- Uninstall, reinstall later: tedious, slow, you lose app data.
- Keep installed: drains battery, leaks data, uses background internet.

ShelterPro freezes them in-place. App data stays. Network, camera, microphone, location, and background activity are cut off. Thawing is instant.

## What happens when an app is frozen

| Resource | State |
|---|---|
| Internet | Blocked (processes killed; optional VPN layer drops packets locally) |
| Camera | Force-denied via Device Owner API |
| Microphone | Force-denied |
| Location | Force-denied |
| Contacts / SMS / Call logs | Force-denied |
| Background activity | All processes killed via `setPackagesSuspended()` |
| Launcher icon | Hidden via `setApplicationHidden()` |
| App data | Fully preserved on disk |
| Thaw time | Under 1 second |

## How it works

No root. No cloning. No work profile. The app is granted Device Owner via a single ADB command and then drives Android's `DevicePolicyManager`:

```
shelterApp(packageName):
  DPM.setPackagesSuspended(admin, [pkg], true)   // kill all processes
  DPM.setApplicationHidden(admin, pkg, true)     // remove from launcher
  DPM.setPermissionGrantState(DENIED) x 12       // block hardware access

unshelterApp(packageName):
  DPM.setPackagesSuspended(admin, [pkg], false)  // resume (instant)
  DPM.setApplicationHidden(admin, pkg, false)    // back in launcher
```

The same APIs power Google Workspace and other enterprise MDM systems on millions of corporate Android devices. They are stable, well-documented, and require no root.

## Setup

Requires Android 8+ (API 26) on a phone you are willing to factory-reset.

**Step 1.** Install the APK on your device.

**Step 2.** Remove every Google account, every work account, and every owner from the phone:

- Settings -> Passwords & accounts -> remove each
- Settings -> Users -> Owner -> remove other users

**Step 3.** Enable USB debugging (Settings -> About phone -> tap Build number 7 times -> Settings -> Developer options -> USB debugging).

**Step 4.** Plug into a PC with `adb` installed and run:

```bash
adb shell dpm set-device-owner com.shelterpro/.admin.ShelterDeviceAdminReceiver
```

You should see `Success: Device owner set to package ComponentInfo{...}`. If you get an `IllegalStateException: Not allowed to set the device owner because there are already several users on the device`, accounts or users are still present.

**Step 5.** Open ShelterPro. It auto-detects Device Owner status. You are ready.

## Features

| Feature | Implementation |
|---|---|
| Freeze any user app | `setPackagesSuspended` + `setApplicationHidden` |
| Freeze system apps (bloatware) | Same APIs, guarded whitelist |
| Force-deny 12 privacy permissions | `setPermissionGrantState(DENIED)` |
| Instant thaw | Reverse the above in one tap |
| Bulk operations | Freeze All / Thaw All |
| Auto-freeze on screen lock | Foreground service + `ACTION_SCREEN_OFF` |
| Quick Settings tile | `TileService` for freeze/thaw without opening the app |
| Network isolation | Local VPN service drops all packets from frozen apps |
| Preserve data | App is hidden, never uninstalled |

## Build

Requires Android Studio Hedgehog+ and Android SDK 35.

```bash
git clone https://github.com/dsremo/shelter-pro
cd shelter-pro
./gradlew assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

## Privacy

ShelterPro collects nothing. Every operation is a local Android system API call. The optional VPN layer drops packets in-process; no traffic is routed through any server, and no telemetry is sent.

## License

MIT.

## Disclaimer

This software interacts with privileged Android Device Owner APIs that can disable critical system functionality if misused. The author is not responsible for any data loss, bricked devices, or factory resets caused by use of this software. **Test on a device you can afford to wipe.**
