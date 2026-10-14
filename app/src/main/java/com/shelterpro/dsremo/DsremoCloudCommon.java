package com.shelterpro.dsremo;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import android.app.AlertDialog;

import com.dsremo.sso.DsremoResult;
import com.dsremo.sso.DsremoSso;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * Generic dsremo-cloud helper. Backs up EVERY SharedPreferences file the app has under
 * /data/data/<pkg>/shared_prefs/ — covers Fossify's custom "Prefs.xml" + the default
 * preferences file + any other settings file the app maintains. Round-trips through the
 * dsremo SSO library.
 *
 * Backup JSON shape:
 *   { "files": {
 *       "Prefs":            { "<key>": <value>, ... },
 *       "<pkg>_preferences": { "<key>": <value>, ... },
 *       ...
 *     }
 *   }
 *
 * For richer per-app data (SMS, contacts, vault files) — that's a per-app override; this
 * base class delivers "your settings come back after reinstall" which is the universal need.
 */
public final class DsremoCloudCommon {

    private static final String TAG = "DsremoCloudCommon";
    private static final String CLOUD_PATH = "v1/prefs.json";

    private DsremoCloudCommon() {}

    public static boolean isSignedIn(Context ctx) {
        return DsremoSso.INSTANCE.isSignedIn(ctx.getApplicationContext());
    }

    public static String signedInSummary(Context ctx) {
        if (!isSignedIn(ctx)) return "Not signed in";
        String email = DsremoSso.INSTANCE.userEmail(ctx.getApplicationContext());
        return "Signed in as " + (email != null ? email : "(unknown)");
    }

    public static String headlessStatus(Context ctx) {
        Context app = ctx.getApplicationContext();
        boolean signedIn = DsremoSso.INSTANCE.isSignedIn(app);
        String email = signedIn ? DsremoSso.INSTANCE.userEmail(app) : null;
        return "{\"signedIn\":" + signedIn
            + ",\"email\":" + (email != null ? ("\"" + email.replace("\"", "\\\"") + "\"") : "null")
            + "}";
    }

    public static String headlessBackup(Context ctx) {
        Context app = ctx.getApplicationContext();
        if (!DsremoSso.INSTANCE.isSignedIn(app)) {
            return "{\"ok\":false,\"reason\":\"not_signed_in\"}";
        }
        try {
            JSONObject root = new JSONObject();
            JSONObject files = new JSONObject();
            for (String fileName : listSharedPrefsFiles(app)) {
                SharedPreferences prefs = app.getSharedPreferences(fileName, Context.MODE_PRIVATE);
                files.put(fileName, sharedPrefsToJson(prefs));
            }
            root.put("files", files);
            byte[] body = root.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
            DsremoResult result = DsremoSso.INSTANCE.putData(app, CLOUD_PATH, body, "application/json");
            return "{\"ok\":" + result.isOk() + ",\"code\":" + result.getCode()
                + ",\"bytes\":" + body.length + ",\"files\":" + files.length() + "}";
        } catch (Throwable t) {
            Log.e(TAG, "headlessBackup failed", t);
            return "{\"ok\":false,\"reason\":\"exception\"}";
        }
    }

    public static String headlessRestore(Context ctx) {
        Context app = ctx.getApplicationContext();
        if (!DsremoSso.INSTANCE.isSignedIn(app)) {
            return "{\"ok\":false,\"reason\":\"not_signed_in\"}";
        }
        try {
            DsremoResult result = DsremoSso.INSTANCE.getData(app, CLOUD_PATH);
            if (result.getCode() == 404) return "{\"ok\":false,\"reason\":\"no_backup\"}";
            if (!result.isOk()) return "{\"ok\":false,\"code\":" + result.getCode() + "}";
            JSONObject root = new JSONObject(result.bodyAsString());
            JSONObject files = root.optJSONObject("files");
            if (files == null) {
                SharedPreferences prefs = android.preference.PreferenceManager.getDefaultSharedPreferences(app);
                JSONObject snapshot = sharedPrefsToJson(prefs);
                try { applyJsonToSharedPrefs(prefs, root); }
                catch (Throwable e) { applyJsonToSharedPrefs(prefs, snapshot); throw e; }
                return "{\"ok\":true,\"files\":1}";
            }
            java.util.Map<String, JSONObject> snapshots = new java.util.HashMap<>();
            for (Iterator<String> it = files.keys(); it.hasNext(); ) {
                String name = it.next();
                snapshots.put(name, sharedPrefsToJson(app.getSharedPreferences(name, Context.MODE_PRIVATE)));
            }
            int restored = 0;
            try {
                for (Iterator<String> it = files.keys(); it.hasNext(); ) {
                    String name = it.next();
                    applyJsonToSharedPrefs(app.getSharedPreferences(name, Context.MODE_PRIVATE),
                        files.getJSONObject(name));
                    restored++;
                }
            } catch (Throwable applyErr) {
                for (java.util.Map.Entry<String, JSONObject> rb : snapshots.entrySet()) {
                    try { applyJsonToSharedPrefs(app.getSharedPreferences(rb.getKey(), Context.MODE_PRIVATE), rb.getValue()); }
                    catch (Throwable ignored) {}
                }
                throw applyErr;
            }
            return "{\"ok\":true,\"files\":" + restored + "}";
        } catch (Throwable t) {
            Log.e(TAG, "headlessRestore failed", t);
            return "{\"ok\":false,\"reason\":\"exception\"}";
        }
    }

    public static void signInClicked(Activity activity) {
        if (isSignedIn(activity)) {
            new AlertDialog.Builder(activity)
                .setTitle("Sign out of dsremo?")
                .setMessage("This won't delete cloud data. You can sign back in any time.")
                .setPositiveButton("Sign out", (d, w) ->
                    DsremoSso.INSTANCE.signOut(activity.getApplicationContext()))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
        } else {
            DsremoSso.INSTANCE.signIn(activity);
        }
    }

    public static void backupClicked(Activity activity) {
        if (!isSignedIn(activity)) {
            Toast.makeText(activity, "Sign in to dsremo first", Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(activity, "Backing up settings...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                JSONObject root = new JSONObject();
                JSONObject files = new JSONObject();
                for (String fileName : listSharedPrefsFiles(activity)) {
                    SharedPreferences prefs = activity.getApplicationContext()
                        .getSharedPreferences(fileName, Context.MODE_PRIVATE);
                    files.put(fileName, sharedPrefsToJson(prefs));
                }
                root.put("files", files);
                byte[] body = root.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
                DsremoResult result = DsremoSso.INSTANCE.putData(
                    activity.getApplicationContext(), CLOUD_PATH, body, "application/json"
                );
                runOnMain(() -> {
                    if (result.isOk()) {
                        Toast.makeText(activity,
                            "Settings backed up (" + body.length + " bytes, "
                                + files.length() + " files)",
                            Toast.LENGTH_LONG).show();
                    } else {
                        Toast.makeText(activity,
                            "Backup failed (" + result.getCode() + "): " + result.bodyAsString(),
                            Toast.LENGTH_LONG).show();
                    }
                });
            } catch (Throwable t) {
                Log.e(TAG, "backup failed", t);
                runOnMain(() -> Toast.makeText(activity, "Backup error: " + t.getMessage(), Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    public static void restoreClicked(Activity activity) {
        if (!isSignedIn(activity)) {
            Toast.makeText(activity, "Sign in to dsremo first", Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(activity)
            .setTitle("Restore settings from cloud?")
            .setMessage("All app settings files will be overwritten with the cloud copy. The app will close so the new settings load cleanly on next open.")
            .setPositiveButton("Restore", (d, w) -> doRestore(activity))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private static void doRestore(Activity activity) {
        Toast.makeText(activity, "Downloading settings...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                DsremoResult result = DsremoSso.INSTANCE.getData(activity.getApplicationContext(), CLOUD_PATH);
                if (result.getCode() == 404) {
                    runOnMain(() -> Toast.makeText(activity, "No cloud backup found for this app", Toast.LENGTH_LONG).show());
                    return;
                }
                if (!result.isOk()) {
                    String reason = "Restore failed (" + result.getCode() + "): " + result.bodyAsString();
                    runOnMain(() -> Toast.makeText(activity, reason, Toast.LENGTH_LONG).show());
                    return;
                }
                JSONObject root = new JSONObject(result.bodyAsString());
                JSONObject files = root.optJSONObject("files");
                if (files == null) {
                    // Old single-file format — fall back
                    SharedPreferences prefs = android.preference.PreferenceManager
                        .getDefaultSharedPreferences(activity.getApplicationContext());
                    applyJsonToSharedPrefs(prefs, root);
                } else {
                    for (Iterator<String> it = files.keys(); it.hasNext(); ) {
                        String name = it.next();
                        SharedPreferences prefs = activity.getApplicationContext()
                            .getSharedPreferences(name, Context.MODE_PRIVATE);
                        applyJsonToSharedPrefs(prefs, files.getJSONObject(name));
                    }
                }
                runOnMain(() -> new AlertDialog.Builder(activity)
                    .setTitle("Settings restored")
                    .setMessage("App must close + reopen for the restored settings to load.")
                    .setPositiveButton("Close app", (d, w) -> { activity.finishAffinity(); System.exit(0); })
                    .setCancelable(false)
                    .show());
            } catch (Throwable t) {
                Log.e(TAG, "restore failed", t);
                runOnMain(() -> Toast.makeText(activity, "Restore error: " + t.getMessage(), Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private static java.util.List<String> listSharedPrefsFiles(Context ctx) {
        File dir = new File(ctx.getApplicationContext().getApplicationInfo().dataDir, "shared_prefs");
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        File[] children = dir.listFiles();
        if (children == null) return out;
        for (File f : children) {
            String name = f.getName();
            if (name.endsWith(".xml")) {
                out.add(name.substring(0, name.length() - 4));
            }
        }
        return out;
    }

    private static JSONObject sharedPrefsToJson(SharedPreferences prefs) throws JSONException {
        JSONObject out = new JSONObject();
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            Object v = entry.getValue();
            if (v == null) continue;
            if (v instanceof Set) {
                JSONArray arr = new JSONArray();
                for (Object e : (Set<?>) v) arr.put(e == null ? JSONObject.NULL : e.toString());
                JSONObject wrap = new JSONObject();
                wrap.put("__set__", arr);
                out.put(entry.getKey(), wrap);
            } else {
                out.put(entry.getKey(), v);
            }
        }
        return out;
    }

    private static void applyJsonToSharedPrefs(SharedPreferences prefs, JSONObject json) throws JSONException {
        SharedPreferences.Editor editor = prefs.edit();
        editor.clear();
        for (Iterator<String> it = json.keys(); it.hasNext();) {
            String key = it.next();
            Object v = json.get(key);
            if (v instanceof Boolean) editor.putBoolean(key, (Boolean) v);
            else if (v instanceof Integer) editor.putInt(key, (Integer) v);
            else if (v instanceof Long) editor.putLong(key, (Long) v);
            else if (v instanceof Number) editor.putFloat(key, ((Number) v).floatValue());
            else if (v instanceof JSONObject && ((JSONObject) v).has("__set__")) {
                JSONArray arr = ((JSONObject) v).getJSONArray("__set__");
                HashSet<String> set = new HashSet<>();
                for (int i = 0; i < arr.length(); i++) set.add(arr.getString(i));
                editor.putStringSet(key, set);
            } else editor.putString(key, v.toString());
        }
        editor.commit();
    }

    private static void runOnMain(Runnable r) {
        new Handler(Looper.getMainLooper()).post(r);
    }
}
