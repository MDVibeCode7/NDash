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
    private boolean closed, applying, checking, dirty;
    private Map<String,Object> pending;
    private final Runnable sync = this::start;
    String status = "Checking local backup…";

    interface Listener {
        boolean canRestore();
        boolean cleanInstall();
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
        closed = true;
        main.removeCallbacks(sync);
        settings.unregisterOnSharedPreferenceChangeListener(this);
        // Queue behind any pending decision; its UI callback won't run a sync after close.
        if (dirty) enqueueSync(false);
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
        if (closed || applying || !RadioSnapshot.includes(key)) return;
        revision++;
        dirty = true;
        checking = true;
        pending = null;
        if (automatic != null && automatic.enabled) displayStatus = AutomaticBackup.CHECKING;
        setStatus("Saving settings…");
        main.removeCallbacks(sync);
        main.post(sync);
    }

    private void setStatus(String text) {
        status = text;
        listener.statusChanged(text);
    }

    // v2 is self-contained. Keep the signed helper and the v1 reader for upgrades.
    private AutomaticBackup automatic;
    private String pendingLink;
    private boolean hasHelper;
    private boolean decisionFailed;
    private final NemesisDisplay display = new NemesisDisplay();
    private boolean pendingDisplay, writingDisplay;
    private String displayValue;
    private String displayStatus = "Checking NEMESIS…";
    private static final String NO_STORE = "Requires the NDash package on NEMESIS 1.18 or later.";
    private static final String READ_FAILED = "Could not read display copy · reopen NDash to retry";
    private static final String NO_COPY = "No display copy saved";
    private static final String MATCH = "Display copy saved · matches current settings";
    private static final String DIFFERS = "Display copy differs · save again before updating";
    private static final String READY = "Ready · change a setting to back it up";

    boolean hasHelper() { return hasHelper; }
    boolean canPause() {
        return (automatic == null || !automatic.hasCopy()) && settings.contains(AutomaticBackup.LINK);
    }
    AutomaticBackup automatic() { return automatic; }
    boolean hasStore() { return displayValue != null; }
    boolean hasCopy() { return hasStore() && !displayValue.isEmpty(); }
    boolean writing() { return writingDisplay; }
    String displayStatus() { return displayStatus; }

    // Only a confirmation in General calls this. Re-read before replacing a previously seen value.
    void saveDisplay(boolean remove) {
        if (closed || checking || writingDisplay || !hasStore() || (remove && !hasCopy())) return;
        String expected = displayValue;
        Map<String,?> local = settings.getAll();
        writingDisplay = true;
        displayStatus = remove ? "Removing display copy…" : "Saving display copy…";
        listener.statusChanged(status);
        IO.execute(() -> {
            boolean ok;
            try {
                String next = remove ? "" : NemesisDisplay.encode(local);
                if (!expected.equals(display.read())) throw new IOException();
                if (!expected.equals(next)) display.write(next);
                ok = next.equals(display.read());
            } catch (Exception failed) { ok = false; }
            boolean verified = ok;
            main.post(() -> {
                if (closed) return;
                writingDisplay = false;
                if (verified) start();
                else {
                    // A timeout does not prove the service left the old value in place.
                    displayValue = null;
                    displayStatus = "Could not verify display copy · reopen NDash before updating";
                    listener.statusChanged(status);
                }
            });
        });
    }

    enum BackupAction { ENABLE, STOP, REMOVE }

    void enableAfterWelcome(AutomaticBackup before) {
        // Applying the just-confirmed draft enqueues an ordinary sync on this same UI turn.
        if (before == null || before != automatic || before.hasCopy()) return;
        beginDecision(BackupAction.ENABLE);
    }

    void decide(BackupAction action) {
        if (!checking) beginDecision(action);
    }

    private void beginDecision(BackupAction action) {
        if (closed || writingDisplay) return;
        if (action == BackupAction.STOP) {
            if (!canPause()) return;
        } else if (automatic == null || (action == BackupAction.REMOVE && !automatic.hasCopy())) return;
        main.removeCallbacks(sync);
        AutomaticBackup seen = automatic;
        writingDisplay = true;
        revision++;
        pending = null;
        displayStatus = action == BackupAction.STOP ? "Stopping automatic backup…"
                : action == BackupAction.REMOVE ? "Removing backup…" : "Saving dashboard…";
        listener.statusChanged(status);
        IO.execute(() -> {
            boolean failed = false;
            try {
                // Stop is local even if a radio copy has returned since confirmation.
                if (action == BackupAction.STOP) AutomaticBackup.pause(settings);
                else seen.decide(display, settings, action == BackupAction.REMOVE);
            }
            catch (IOException | RuntimeException ex) { failed = true; }
            boolean report = failed;
            main.post(() -> {
                if (closed) return;
                writingDisplay = false;
                decisionFailed = report;
                // Re-read even on timeout. Never infer a successful write from the exit status.
                start();
            });
        });
    }

    private static final class Copy {
        String value;
        String state;
        Map<String,Object> choices;
        AutomaticBackup automatic;

        Copy(NemesisDisplay store, SharedPreferences settings, Map<String,?> local) {
            try {
                NemesisDisplay.Values values = store.load();
                if (values.full != null) {
                    automatic = AutomaticBackup.inspect(store, values, settings, local);
                    state = automatic.status;
                    choices = automatic.restored;
                    if (values.full.isEmpty() && !values.basic.isEmpty()) choices = NemesisDisplay.decode(values.basic);
                    return;
                }
                value = values.basic;
                if (value == null) state = NO_STORE;
                else if (value.isEmpty()) state = NO_COPY;
                else {
                    choices = NemesisDisplay.decode(value);
                    state = value.equals(NemesisDisplay.encode(local)) ? MATCH : DIFFERS;
                }
            } catch (Exception ex) {
                value = null;
                choices = null;
                state = READ_FAILED;
            }
        }

        boolean full() { return automatic != null && automatic.restored != null; }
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
        if (closed || writingDisplay) return;
        main.removeCallbacks(sync);
        checking = true;
        pending = null;
        enqueueSync(replace);
    }

    private void enqueueSync(boolean replace) {
        long ticket = ++revision;
        dirty = false;
        IO.execute(() -> {
            Map<String,?> local = settings.getAll();
            Copy copy = new Copy(display, settings, local);
            try {
                if (!trusted()) { finish(ticket, copy, MISSING, null); return; }
                byte[] next = AutomaticBackup.helperSnapshot(local);
                ContentProviderClient client = context.getContentResolver().acquireContentProviderClient(AUTHORITY);
                if (client == null) throw new IOException();
                try {
                    if (!trusted()) throw new IOException();
                    Bundle response = client.call("get.v1", null, null);
                    if (response == null || !response.containsKey("snapshot")) throw new IOException();
                    byte[] stored = response.getByteArray("snapshot");
                    Map<String,Object> previous = stored == null ? null : RadioSnapshot.read(stored);
                    if (next == null) {
                        finish(ticket, copy, READY, previous);
                        return;
                    }
                    if (!Arrays.equals(stored, next)) {
                        if (stored != null && !replace && !settings.getBoolean(LINKED, false)) {
                            finish(ticket, copy, CONFLICT, null);
                            return;
                        }
                        Bundle update = new Bundle();
                        update.putByteArray("previous", stored);
                        update.putByteArray("next", next);
                        Bundle verified = client.call("put.v1", null, update);
                        if (verified == null || !Arrays.equals(next, verified.getByteArray("snapshot"))) throw new IOException();
                    }
                    if (!settings.getBoolean(LINKED, false)) settings.edit().putBoolean(LINKED, true).apply();
                    finish(ticket, copy, SAVED, null);
                } finally { client.release(); }
            } catch (Exception unavailable) { finish(ticket, copy, FAILED, null); }
        });
    }

    boolean checking() { return checking; }
    boolean unavailable() {
        return FAILED.equals(status) || READ_FAILED.equals(displayStatus) || AutomaticBackup.FAILED.equals(displayStatus);
    }
    boolean found() { return pending != null; }
    long revision() { return revision; }

    private void finish(long ticket, Copy copy, String message, Map<String,Object> restore) {
        main.post(() -> {
            if (closed || ticket != revision) return;
            checking = false;
            hasHelper = !MISSING.equals(message);
            if (!writingDisplay) {
                displayValue = copy.value;
                automatic = copy.automatic;
                displayStatus = decisionFailed ? AutomaticBackup.FAILED : copy.state;
                decisionFailed = false;
            }
            // An opted-in full copy must not lose to a stale helper after an update.
            // A v1 subset is only a fallback for a missing or verified empty helper.
            pendingDisplay = !writingDisplay && copy.choices != null && listener.cleanInstall()
                    && (copy.full() || (restore == null && (MISSING.equals(message) || READY.equals(message))));
            pendingLink = pendingDisplay && copy.full() ? automatic.fingerprint : null;
            pending = pendingDisplay ? copy.choices : restore;
            if (pending == null) { setStatus(message); return; }
            if (listener.canRestore()) restorePending();
            else setStatus("Backup found · reopen NDash to restore");
        });
    }

    // The user can also choose Restore explicitly if the first read finished during setup.
    void restorePending() {
        if (closed || pending == null) return;
        for (String key : settings.getAll().keySet()) if (RadioSnapshot.includes(key)) return;
        if (pendingDisplay && !listener.cleanInstall()) return;
        SharedPreferences.Editor editor = settings.edit();
        if (!pendingDisplay) editor.putBoolean(LINKED, true);
        if (pendingLink != null) editor.putString(AutomaticBackup.LINK, pendingLink);
        for (Map.Entry<String,Object> e : pending.entrySet()) {
            Object value = e.getValue();
            if (value instanceof Boolean) editor.putBoolean(e.getKey(), (Boolean)value);
            else if (value instanceof Integer) editor.putInt(e.getKey(), (Integer)value);
            else editor.putString(e.getKey(), (String)value);
        }
        pending = null;
        applying = true;
        try { editor.apply(); } finally { applying = false; }
        listener.restored();
        if (pendingDisplay) {
            displayStatus = automatic == null ? MATCH : AutomaticBackup.CHECKING;
            // The private helper, if installed and empty, can now save our restored settings.
            start();
        } else {
            setStatus("Restored from this radio");
            if (hasCopy()) {
                try { displayStatus = displayValue.equals(NemesisDisplay.encode(settings.getAll())) ? MATCH : DIFFERS; }
                catch (IOException ignored) { displayStatus = READ_FAILED; }
            }
        }
    }
}
