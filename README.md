# ShelterPro

**Privacy-first Android app isolation using Android Work Profile.**

Move any app into an isolated "shelter" that cuts internet, hardware, and permissions.
Instantly freeze apps to a dead state — then thaw them in one tap when you need them.
No root required.

---

## What It Does

ShelterPro uses Android's built-in **Work Profile** (the same technology behind Samsung Secure Folder and Google's enterprise MDM) to create a completely isolated sandbox.

| Feature | Details |
|---|---|
| **App isolation** | Sheltered apps cannot access your contacts, photos, SMS, or call history |
| **One-tap freeze** | Pauses all work-profile apps instantly — no background activity, no battery drain |
| **Network isolation** | Optional local VPN drops all traffic from the work profile |
| **Permission control** | Camera, microphone, location, contacts permanently blocked (per Profile Owner API) |
| **System app support** | Enable hidden system apps (YouTube, Maps, Play Store) inside the shelter |
| **Auto-freeze on lock** | Every time your screen locks, work profile freezes automatically |
| **Quick Settings tile** | Freeze/thaw from your notification shade without opening the app |
| **Instant thaw** | Going from frozen → active is instant — apps pick up right where they left off |

---

## How Is This Different From Just Uninstalling?

| Uninstall / Reinstall | ShelterPro |
|---|---|
| Lose all app data every time | Data preserved across freeze/thaw cycles |
| Takes minutes + re-login | Thaw in under 1 second |
| App can still track you when installed | When frozen: zero permissions, zero network, zero background |

---

## Architecture

```
┌─────────────────────────────────────────────────────────────┐
│  Personal Profile (your normal Android)                      │
│                                                              │
│  ShelterPro UI ──► ShelterHostService (AIDL host)           │
│                          ▲                                   │
│                          │  bindDeviceAdminServiceAsUser     │
│                          │  (work → main)                   │
└──────────────────────────┼──────────────────────────────────┘
                           │
┌──────────────────────────┼──────────────────────────────────┐
│  Work Profile (isolated sandbox)                             │
│                          │                                   │
│  ShelterService ─────────┘  (Profile Owner + AIDL server)   │
│    • freezeApp / unfreezeApp via DevicePolicyManager         │
│    • revokePermission via DPM.setPermissionGrantState        │
│    • enableSystemApp via DPM.enableSystemApp                 │
│                                                              │
│  NetworkVpnService  (drops all outbound packets)             │
│  AutoFreezeService  (listens for ACTION_SCREEN_OFF)          │
└─────────────────────────────────────────────────────────────┘
```

**Cross-profile IPC:** The work profile's `ShelterService` (running as Profile Owner) calls
`DevicePolicyManager.bindDeviceAdminServiceAsUser()` to reach back into the main profile's
`ShelterHostService`. The main-profile UI then retrieves the work-profile AIDL binder
from its local host service — no special permissions needed on the main side.

---

## Setup (First-Time, Two Minutes)

1. Install **ShelterPro** on your device.
2. Open the app → tap **"Begin Setup"**.
3. Android's built-in Work Profile wizard opens — follow the steps (no ADB needed).
4. The app is automatically installed in the work profile and becomes its Profile Owner.
5. Done. Start cloning apps into the shelter from the **Apps** tab.

---

## Tech Stack

- **Kotlin** + **Jetpack Compose** (Material 3, dark theme)
- **Android Work Profile** (Managed Profile API, `DevicePolicyManager`)
- **AIDL** cross-profile IPC (`IShelterService`, `IShelterHostService`)
- **DataStore** for settings persistence
- **VpnService** for network isolation
- **Quick Settings Tile** (`TileService`)
- Min SDK: **Android 8.0 (API 26)** · Target: **Android 15 (API 35)**

---

## Building

Requires Android Studio Hedgehog or newer and Android SDK 35.

```bash
git clone https://github.com/ashutosh/ShelterPro
cd ShelterPro
# Open in Android Studio and run, or:
./gradlew assembleDebug
# APK at: app/build/outputs/apk/debug/app-debug.apk
```

Install on device:
```bash
adb install app/build/outputs/apk/debug/app-debug.apk
```

---

## Privacy Policy

ShelterPro does not collect, transmit, or store any data outside your device.
All operations happen locally using Android system APIs.
The VPN service drops packets locally — it does not route traffic through any server.

---

## Inspired By

- [Shelter](https://github.com/PeterCxy/Shelter) — original work-profile isolation app (Java)
- [Island](https://island.oasisfeng.com/) — feature-rich commercial alternative

ShelterPro improves on Shelter with:
- Modern Kotlin + Compose rewrite
- VPN-based network isolation (new)
- Auto-freeze on screen lock (new)
- Per-app permission panel (new)
- System app UI (new)
- Quick Settings tile (new)
- Dark-first GitHub-style UI
