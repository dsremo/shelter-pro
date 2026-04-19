// IShelterService.aidl
// This interface is implemented by ShelterService running IN the work profile (as Profile Owner).
// The main-profile app calls these methods via cross-profile AIDL binding.
package com.shelterpro;

interface IShelterService {

    // Connectivity check
    void ping();

    // Gracefully stop the service
    void stop();

    // ── App discovery ──────────────────────────────────────────────────────────
    // Returns package names of all user apps installed in the work profile
    List<String> getInstalledPackages();

    // Returns package names of installed AND hidden (frozen) apps
    List<String> getAllPackagesIncludingFrozen();

    // Returns package names of system apps that can be enabled in work profile
    List<String> getAvailableSystemApps();

    // ── App state control ──────────────────────────────────────────────────────
    // Freeze = setApplicationHidden(true) — app is invisible, no bg processes
    boolean freezeApp(String packageName);
    boolean unfreezeApp(String packageName);
    boolean isAppFrozen(String packageName);

    // Freeze / unfreeze every user app in the work profile at once
    void freezeAll();
    void unfreezeAll();

    // ── App lifecycle ──────────────────────────────────────────────────────────
    // Enable a hidden system app (e.g. YouTube, Maps) in the work profile
    boolean enableSystemApp(String packageName);

    // Remove a user app from the work profile
    boolean removeApp(String packageName);

    // ── Permission management (Profile Owner can deny dangerous permissions) ───
    // Returns list of currently-granted dangerous permission names for the app
    List<String> getGrantedDangerousPermissions(String packageName);

    // Force-deny a runtime permission (PERMISSION_GRANT_STATE_DENIED)
    void revokePermission(String packageName, String permission);

    // Restore to user-controllable state
    void restorePermission(String packageName, String permission);

    // ── Work-profile toggle ────────────────────────────────────────────────────
    // Suspend / resume the entire work profile (all apps go dead instantly)
    boolean setWorkProfileEnabled(boolean enabled);
    boolean isWorkProfileEnabled();

    // ── App metadata ───────────────────────────────────────────────────────────
    // Return display label for a package in the work profile
    String getAppLabel(String packageName);
}
