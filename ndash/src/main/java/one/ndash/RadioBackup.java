// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.ContentProviderClient;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import java.io.IOException;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Optional, local, separately removable preferences store. No telemetry or external storage. */
final class RadioBackup implements SharedPreferences.OnSharedPreferenceChangeListener {
    private static final String HELPER = "one.ndash.settings";
    private static final String AUTHORITY = HELPER + ".snapshot";
    static final String CONFLICT = "Previous backup protected · current settings differ";
    private static final String LINKED = "local.radio.linked.v1";
    private static final String SAVED = "Saved on this radio";
    private static final String MISSING = "Install NDash Settings once to keep settings across updates.";
    private static final String FAILED = "Backup unavailable · reopen NDash to retry before updating";
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Context context;
    private final SharedPreferences settings;
    private final Listener listener;
    private long revision;
    private boolean closed, applying;
    private final Runnable sync = this::start;
    String status = "Checking local backup…";

    interface Listener {
        boolean canRestore();
        void restored();
        void statusChanged(String status);
    }

    RadioBackup(Context context, SharedPreferences settings, Listener listener) {
        this.context = context.getApplicationContext();
        this.settings = settings;
        this.listener = listener;
        settings.registerOnSharedPreferenceChangeListener(this);
    }

    void close() {
        if ("Saving settings…".equals(status)) start();
        closed = true;
        main.removeCallbacks(sync);
        settings.unregisterOnSharedPreferenceChangeListener(this);
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
        if (closed || applying || !RadioSnapshot.includes(key)) return;
        revision++;
        setStatus("Saving settings…");
        main.removeCallbacks(sync);
        main.post(sync);
    }

    private void setStatus(String text) {
        status = text;
        listener.statusChanged(text);
    }

    private boolean trusted() {
        PackageManager pm = context.getPackageManager();
        ProviderInfo info = pm.resolveContentProvider(AUTHORITY, 0);
        return info != null && HELPER.equals(info.packageName)
                && pm.checkSignatures(context.getPackageName(), HELPER) == PackageManager.SIGNATURE_MATCH;
    }

    boolean conflict() { return CONFLICT.equals(status); }
    void replace() {
        if (conflict()) sync(true);
    }
    void start() { sync(false); }
    private void sync(boolean replace) {
        if (closed) return;
        main.removeCallbacks(sync);
        long ticket = ++revision;
        Map<String,?> local = settings.getAll();
        IO.execute(() -> {
            try {
                if (!trusted()) { finish(ticket, MISSING, null); return; }
                byte[] next = RadioSnapshot.write(local);
                ContentProviderClient client = context.getContentResolver().acquireContentProviderClient(AUTHORITY);
                if (client == null) throw new IOException();
                try {
                    if (!trusted()) throw new IOException();
                    Bundle response = client.call("get.v1", null, null);
                    if (response == null || !response.containsKey("snapshot")) throw new IOException();
                    byte[] stored = response.getByteArray("snapshot");
                    Map<String,Object> previous = stored == null ? null : RadioSnapshot.read(stored);
                    if (next == null) {
                        finish(ticket, "Ready · change a setting to back it up", previous);
                        return;
                    }
                    if (!Arrays.equals(stored, next)) {
                        if (stored != null && !replace && !settings.getBoolean(LINKED, false)) {
                            finish(ticket, CONFLICT, null);
                            return;
                        }
                        Bundle update = new Bundle();
                        update.putByteArray("previous", stored);
                        update.putByteArray("next", next);
                        Bundle verified = client.call("put.v1", null, update);
                        if (verified == null || !Arrays.equals(next, verified.getByteArray("snapshot"))) throw new IOException();
                    }
                    if (!settings.getBoolean(LINKED, false)) settings.edit().putBoolean(LINKED, true).apply();
                    finish(ticket, SAVED, null);
                } finally { client.release(); }
            } catch (Exception unavailable) { finish(ticket, FAILED, null); }
        });
    }

    private void finish(long ticket, String message, Map<String,Object> restore) {
        main.post(() -> {
            if (closed || ticket != revision) return;
            if (restore == null) { setStatus(message); return; }
            // Never replace newer local edits or rebuild an active session under the user.
            for (String key : settings.getAll().keySet()) if (RadioSnapshot.includes(key)) return;
            if (!listener.canRestore()) { setStatus("Backup found · reopen NDash to restore"); return; }
            SharedPreferences.Editor editor = settings.edit().putBoolean(LINKED, true);
            for (Map.Entry<String,Object> e : restore.entrySet()) {
                Object value = e.getValue();
                if (value instanceof Boolean) editor.putBoolean(e.getKey(), (Boolean)value);
                else if (value instanceof Integer) editor.putInt(e.getKey(), (Integer)value);
                else editor.putString(e.getKey(), (String)value);
            }
            applying = true;
            try { editor.apply(); } finally { applying = false; }
            listener.restored();
            setStatus("Restored from this radio");
        });
    }
}
