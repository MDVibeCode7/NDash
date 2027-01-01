// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.os.Handler;
import android.content.Context;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import one.ndash.GearUsbExport.BackupSource;
import one.ndash.LookSharePanel.UsbRequest;

/** An inline workflow: no permissions, external picker, auto-scan or dialog focus handoffs. */
final class UsbBackupPanel {
    static final String TITLE = "USB backup & restore";
    private static final String PARK = "Stay stopped in factory Park with NDash in front. Stop recordings first.";
    private static final String RETRY = "Keep the USB copy. Retry to add any missing items without replacing existing files.";
    private static final String FAILED = "Transfer failed. Check the backup, available storage and USB drive. " + RETRY;
    interface Host {
        long parkedAt();
        boolean recording();
        boolean busy();
        void working(boolean active, boolean restoring);
        void restored(UsbBackup.Result result, boolean current);
    }
    private interface Work<T> { T run(UsbBackup backup) throws IOException; }
    private interface Done<T> { void show(T result); }
    private interface Completion<T> { void finish(T result, boolean current); }
    private final LinearLayout body, actions;
    private final TextView status;
    private final DashStyle style;
    private final Host host;
    private final Handler ui;
    private final Executor worker;
    private final GearUsbExport usb;
    private UsbRequest visit;
    private boolean closed, homeParked;

    UsbBackupPanel(LinearLayout body, DashStyle style, Host host, Handler ui, Executor worker, GearUsbExport usb) {
        this.body = body;
        this.style = style;
        this.host = host;
        this.ui = ui;
        this.worker = worker;
        this.usb = usb;
        status = style.label("", 17, style.theme.text);
        status.setContentDescription("USB backup status");
        style.below(body, status, 0, -2);
        actions = style.column();
        style.below(body, actions, 4, -2);
        note("Not encrypted. Anyone with the drive can read or change your data, including recorded speeds and times. "
                + "Use only your own trusted backups. A checksum detects damage, not who made the file.");
        note("Layouts and display settings, downloaded themes, favourites, saved drives and drag runs.\n"
                + "No Garage profiles, vehicle details, private reports, permissions, adapters or safety opt-ins.");
        note("Wait for Verified before removing USB. Keep a separate copy before reinstalling, especially files in Android/data. "
                + "After an interruption, reopen this screen, choose the same file and confirm again.");
        home(PARK);
    }

    private void note(String text) { style.below(body, style.label(text, 15, style.theme.dim), 10, -2); }

    private void screen(String message) {
        actions.removeAllViews();
        status.setText(message);
    }

    private void action(String title, Runnable click) {
        Button button = style.button(title, v -> {
            if (!closed && v.getParent() == actions && v.isAttachedToWindow() && v.isShown()) click.run();
        });
        button.setContentDescription(title);
        style.below(actions, button, 6, -2);
    }

    void home(String message) {
        revoke();
        homeParked = host.parkedAt() >= 0;
        screen(message);
        action("Back up to USB", () -> {
            if (begin()) work("Saving and checking a new USB file…", UsbBackup::save,
                    name -> home("Verified on USB · " + name + "\nKeep this file private."));
        });
        action("Restore from USB", () -> {
            if (begin()) work("Looking for backups…", UsbBackup::list, this::choose);
        });
    }

    private void choose(List<BackupSource> files) {
        if (files.isEmpty()) { home("No .ndashbackup files found. Check the USB root or this app’s USB folder."); return; }
        screen("Choose a backup to review. Nothing will be restored yet.");
        for (BackupSource source : files) action(source.name, () ->
                work("Checking all items in " + source.name + "…", backup -> backup.preview(source), review -> review(review, false)));
        cancelButton();
    }

    private void review(UsbBackup.Review review, boolean applyTheme) {
        screen(review.summary + "\nOnly restore a file you trust." + (!review.canApply ? ""
                : applyTheme ? " The previous theme will be applied." : " The previous theme will not be applied."));
        if (review.canApply) action(applyTheme ? "Keep current appearance" : "Also apply the previous theme",
                () -> { if (valid()) review(review, !applyTheme); });
        // All restores can add display settings. Only Community activation depends on opt-in.
        action("Confirm restore", () -> start("Rechecking the backup and restoring missing items…",
                backup -> backup.restore(review, applyTheme), true, host::restored));
        cancelButton();
    }

    private void cancelButton() { action("Cancel", () -> home(PARK)); }

    private boolean begin() {
        long at = host.parkedAt();
        if (at < 0) { home(PARK); return false; }
        visit = new UsbRequest(at);
        return true;
    }

    private boolean valid() {
        if (visit == null || closed) return false;
        try {
            visit.check();
            if (host.parkedAt() >= 0) return true;
        } catch (GearUsbExport.Unavailable interrupted) { /* Retire this visit below. */ }
        interrupt();
        return false;
    }

    void renew(long at) {
        if (closed) return;
        if (visit == null) {
            // Drop a held or queued Start as well as any in-flight ticket. A replacement
            // button requires a new touch, even when Park returned before the next frame.
            boolean parked = host.parkedAt() >= 0;
            if (homeParked != parked || parked && at < 0) home(status.getText().toString());
            return;
        }
        // Check the PREVIOUS deadline before accepting a new poll, even if no UI frame ran.
        if (at < 0) interrupt();
        else if (valid()) visit.renew(at);
    }

    private void revoke() {
        if (visit != null) visit.cancel();
        visit = null;
    }

    void interrupt() {
        if (!closed) home(visit != null ? "Transfer interrupted. " + PARK + " " + RETRY : status.getText().toString());
    }
    void close() { closed = true; revoke(); }

    // Each panel has its own host. A revoked transfer may need to repaint the
    // original idle panel, but must never replace a later visit or its status.
    String interruptedStatus(Host origin) {
        return host == origin && !closed && visit == null ? status.getText().toString() : null;
    }

    private <T> void work(String text, Work<T> task, Done<T> done) {
        start(text, task, false, (result, current) -> { if (current) done.show(result); });
    }

    private <T> void start(String text, Work<T> task, boolean restoring, Completion<T> completion) {
        if (!valid()) return;
        if (host.busy()) { home("Wait for the current file operation to finish."); return; }
        UsbRequest ticket = visit;
        Context context = body.getContext();
        screen(text);
        cancelButton();
        host.working(true, restoring);
        try {
            worker.execute(() -> {
                T result = null;
                String error = null;
                try {
                    GearUsbExport.SaveGuard guard = () -> {
                        ticket.check();
                        if (host.recording()) throw new GearUsbExport.Unavailable("Stop recording before using USB backup.");
                    };
                    result = task.run(new UsbBackup(context, usb, () -> context.getExternalFilesDirs(null), guard));
                } catch (GearUsbExport.Unavailable problem) { error = problem.getMessage(); }
                catch (IOException | RuntimeException problem) { error = FAILED; }
                T value = result;
                String notice = error;
                ui.post(() -> {
                    host.working(false, restoring);
                    boolean current = ticket == visit && valid();
                    // Losing the visit suppresses its UI, not a restore already committed by the worker.
                    if (notice == null) completion.finish(value, current);
                    else if (current) home(notice);
                });
            });
        } catch (RejectedExecutionException stopped) {
            host.working(false, restoring);
            home(FAILED);
        }
    }
}
