// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.SharedPreferences;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;

/** One user's decision and one last-verified generation. Only accessed on RadioBackup.IO.
 * The local generation is not a setting, a credential, or part of either backup. */
final class AutomaticBackup {
    private static final String PAUSED = "local.ndash.paused.v2";
    private static final String KEPT_DASHBOARD = "local.ndash.kept.v2";
    static final String LINK = "local.ndash.automatic.v2";
    static final String CURRENT = "On · saved on this radio";
    static final String PROTECTED = "Previous backup protected · automatic saving paused";
    static final String FAILED = "Backup not verified · retry before updating";
    static final String CHECKING = "Checking automatic backup…";
    private static final String OFF = "Off · no NEMESIS backup";
    private static final String LEGACY = "Earlier display copy available · automatic backup is off";

    final NemesisDisplay.Values values;
    final Map<String,Object> restored;
    final String fingerprint;
    final String status;
    final boolean enabled;

    private AutomaticBackup(NemesisDisplay.Values values, Map<String,Object> restored,
                            String fingerprint, String status, boolean enabled) {
        this.values = values;
        this.restored = restored;
        this.fingerprint = fingerprint;
        this.status = status;
        this.enabled = enabled;
    }

    boolean hasCopy() { return !values.full.isEmpty() || !values.basic.isEmpty(); }
    boolean current() { return CURRENT.equals(status); }

    static AutomaticBackup inspect(NemesisDisplay store, NemesisDisplay.Values prior,
                                   SharedPreferences prefs, Map<String,?> local) {
        String link = null;
        try {
            link = prefs.getString(LINK, null);
            Map<String,Object> saved = prior.full.isEmpty() ? null : DashboardSnapshot.decode(prior.full);
            String generation = saved == null ? "" : DashboardSnapshot.fingerprint(prior.full);
            if (link == null) {
                String state = saved != null ? PROTECTED : prior.basic.isEmpty() ? OFF : LEGACY;
                return new AutomaticBackup(prior, saved, generation, state, false);
            }
            // Another instance or installation may own the radio copy now. Don't overwrite it.
            // A matching read after an interrupted acknowledgement can safely repair our link.
            byte[] snapshot = RadioSnapshot.write(withDefaults(local));
            if (saved != null && Arrays.equals(snapshot, RadioSnapshot.write(saved))) {
                if (!link.equals(generation)) remember(prefs, generation);
                return new AutomaticBackup(prior, null, generation, CURRENT, true);
            }
            if (!prior.basic.isEmpty() || !generation.equals(link))
                return new AutomaticBackup(prior, null, generation, PROTECTED, false);
            String next = DashboardSnapshot.encode(withDefaults(local));
            if (next == null) throw new IOException();
            // A superseding edit also has a queued sync. Don't intentionally publish the old draft.
            if (!Arrays.equals(snapshot, RadioSnapshot.write(withDefaults(prefs.getAll()))))
                return new AutomaticBackup(prior, null, generation, CHECKING, true);
            return write(store, prior, prefs, next);
        } catch (IOException | RuntimeException refused) {
            return new AutomaticBackup(prior, null, null, FAILED, link != null);
        }
    }

    // A user who skipped setup can opt in without having edited any display settings.
    // Don't turn a failed backup attempt into a local edit.
    private static Map<String,?> withDefaults(Map<String,?> local) throws IOException {
        return RadioSnapshot.write(local) == null
                ? Collections.singletonMap(DashboardPages.KEY, DashboardPages.defaults(false).encode()) : local;
    }

    // Only a verified choice makes implicit defaults count against a late private copy.
    // Skip alone, a failed opt-in or removing an unlinked copy still allows private restore.
    static byte[] helperSnapshot(Map<String,?> local) throws IOException {
        boolean chosen = local.containsKey(LINK) || Boolean.TRUE.equals(local.get(KEPT_DASHBOARD));
        return RadioSnapshot.write(chosen ? withDefaults(local) : local);
    }

    /** Run only after an explicit choice in Welcome or General, never on a timer. */
    void decide(NemesisDisplay store, SharedPreferences prefs, boolean remove) throws IOException {
        if (remove) {
            // Do not recreate a copy after a failed delete. The UI must still report the failure.
            pause(prefs);
            if (!values.same(store.load())) throw new IOException("Backup changed");
            if (hasCopy()) {
                store.replace(values, "");
                if (!new NemesisDisplay.Values("", "").same(store.load())) throw new IOException();
            }
            return;
        }
        if (!values.same(store.load())) throw new IOException("Backup changed");
        // The UI confirmed ongoing backup. Include edits made while checking the store;
        // edits after this snapshot are queued behind the decision, even on ordinary exit.
        String next = DashboardSnapshot.encode(withDefaults(prefs.getAll()));
        write(store, values, prefs, next);
    }

    private static AutomaticBackup write(NemesisDisplay store, NemesisDisplay.Values prior,
                                         SharedPreferences prefs, String next) throws IOException {
        if (!next.equals(prior.full)) store.replace(prior, next);
        NemesisDisplay.Values verified = store.load();
        if (!new NemesisDisplay.Values("", next).same(verified)) throw new IOException("Readback failed");
        String generation = DashboardSnapshot.fingerprint(next);
        remember(prefs, generation);
        return new AutomaticBackup(verified, null, generation, CURRENT, true);
    }

    // Persist a local refusal even after Skip. If deletion fails, the remaining remote
    // copy must not be interpreted as consent on our next ordinary launch.
    static void pause(SharedPreferences prefs) throws IOException {
        SharedPreferences.Editor editor = prefs.edit().remove(LINK).putBoolean(PAUSED, true);
        // Revoke permission without writing a default page over a concurrent display edit.
        if (prefs.contains(LINK)) editor.putBoolean(KEPT_DASHBOARD, true);
        if (!editor.commit())
            throw new IOException("Could not pause automatic backup");
    }

    private static void remember(SharedPreferences prefs, String generation) throws IOException {
        if (!prefs.edit().remove(PAUSED).putString(LINK, generation).commit())
            throw new IOException("Could not save local backup state");
    }
}
