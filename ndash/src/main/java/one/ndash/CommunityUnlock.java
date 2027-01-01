// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.SystemClock;
import android.text.InputType;
import android.util.Base64;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.concurrent.Executor;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Local password for a single Community visit on the Android Studio test image. Not a Park signal. */
final class CommunityUnlock {
    interface Host {
        boolean eligible();
        void enter(Visit visit);
    }

    static boolean sdkImage() {
        // Require the SDK hardware, product and debug image together. Missing telemetry alone is never enough.
        return Build.VERSION.SDK_INT >= 26 && "ranchu".equals(Build.HARDWARE) && "userdebug".equals(Build.TYPE)
                && "emu64a".equals(Build.DEVICE) && "sdk_gphone64_arm64".equals(Build.PRODUCT)
                && Build.PRODUCT.equals(Build.MODEL) && Build.FINGERPRINT != null
                && Build.FINGERPRINT.startsWith("google/sdk_gphone64_arm64/emu64a:");
    }

    // The local QA runner opts in just its AVD by creating an empty directory in this app's
    // sandbox. Check only on the SDK image, at entry, never on a frame or sensor callback.
    static boolean provisioned(Context context) {
        if (!sdkImage()) return false;
        try {
            java.io.File root = context.getExternalFilesDir(null);
            return root != null && new java.io.File(root, ".community-test").isDirectory();
        } catch (RuntimeException unavailable) { return false; }
    }

    static final class Visit {
        private final long start = SystemClock.elapsedRealtime();
        private volatile boolean closed;
        private Visit() {}
        boolean valid(long now) { return !closed && now >= start && now - start < 15 * 60_000L; }
        void close() { closed = true; }
    }

    private static final String KEY = "verifier-v1";
    private final Handler ui = new Handler();
    private final Host host;
    private final SharedPreferences local;
    private final Executor worker;
    private final TextView message;
    private final EditText password, repeat;
    private final Button submit;
    private volatile boolean closed;
    private boolean busy;

    CommunityUnlock(LinearLayout body, DashStyle style, Executor worker, Host host) {
        this.host = host;
        this.worker = worker;
        local = body.getContext().getSharedPreferences("community_emulator", Context.MODE_PRIVATE);
        boolean first = !local.contains(KEY);
        LinearLayout panel = style.panel(14);
        style.below(body, panel, 0, -2);
        style.below(panel, style.title(first ? "Set a local test password" : "Enter your test password", 21), 0, -2);
        style.below(panel, style.label("Emulator only. Leaving Community or switching apps locks it again. Maximum 15 minutes.",
                16, style.theme.dim), 5, -2);
        LinearLayout fields = style.row();
        password = field(fields, style, "Test password", 0);
        repeat = first ? field(fields, style, "Confirm test password", 10) : null;
        style.below(panel, fields, 10, -2);
        message = style.label(first ? "Use 8–128 characters. Choose a separate password, not your Studio login."
                : "This password stays on this emulator.", 15, style.theme.dim);
        style.below(panel, message, 7, -2);
        submit = style.button(first ? "Set password & open Community" : "Open Community", v -> check());
        submit.setContentDescription("Unlock Community test");
        submit.setTextColor(style.theme.accent);
        style.below(panel, submit, 10, -2);
        EditText last = first ? repeat : password;
        last.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            check();
            return true;
        });
    }

    private static EditText field(LinearLayout row, DashStyle style, String label, int gap) {
        EditText view = new EditText(row.getContext());
        view.setSingleLine(true);
        view.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        view.setSaveEnabled(false);
        view.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_ACTION_DONE);
        view.setHint(label);
        view.setContentDescription(label);
        view.setTextColor(style.theme.text);
        view.setHintTextColor(style.theme.dim);
        view.setTextSize(17);
        style.share(row, view, 1, gap, 52);
        return view;
    }

    private void clear() {
        password.getText().clear();
        if (repeat != null) repeat.getText().clear();
    }

    void close() {
        closed = true;
        clear();
        InputMethodManager ime = (InputMethodManager) password.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (ime != null && password.isAttachedToWindow()) ime.hideSoftInputFromWindow(password.getWindowToken(), 0);
    }

    private boolean current() {
        return !closed && submit.isAttachedToWindow() && submit.isShown() && host.eligible();
    }

    private void check() {
        if (busy || !current()) return;
        int size = password.length();
        if (size < 8 || size > 128 || android.text.TextUtils.getTrimmedLength(password.getText()) == 0) {
            message.setText("Use 8–128 characters, not just spaces.");
            return;
        }
        if (repeat != null && !android.text.TextUtils.equals(password.getText(), repeat.getText())) {
            message.setText("Passwords don't match. Try again.");
            return;
        }
        char[] input = new char[size];
        password.getText().getChars(0, size, input, 0);
        clear();
        busy = true;
        submit.setEnabled(false);
        password.setEnabled(false);
        if (repeat != null) repeat.setEnabled(false);
        message.setText("Checking password…");
        worker.execute(() -> {
            boolean ok = false;
            try { ok = !closed && verify(input, repeat != null); }
            catch (GeneralSecurityException | RuntimeException unavailable) { /* Fail closed. */ }
            finally { Arrays.fill(input, '\0'); }
            final boolean accepted = ok;
            ui.post(() -> {
                if (!current()) return;
                if (accepted) { host.enter(new Visit()); return; }
                busy = false;
                submit.setEnabled(true);
                password.setEnabled(true);
                if (repeat != null) repeat.setEnabled(true);
                message.setText(repeat == null ? "Password not accepted. Try again." : "Could not set password. Go back and retry.");
            });
        });
    }

    // Separate from display preferences, exports and radio backup. Never store a password or an unlocked flag.
    private boolean verify(char[] input, boolean first) throws GeneralSecurityException {
        String stored = local.getString(KEY, null);
        if (first != (stored == null)) return false;
        byte[] record = first ? new byte[48] : Base64.decode(stored, Base64.NO_WRAP);
        if (record.length != 48) return false;
        if (first) new SecureRandom().nextBytes(record);
        PBEKeySpec key = new PBEKeySpec(input, Arrays.copyOf(record, 16), 600_000, 256);
        try {
            byte[] derived = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(key).getEncoded();
            if (!first) return MessageDigest.isEqual(derived, Arrays.copyOfRange(record, 16, 48));
            System.arraycopy(derived, 0, record, 16, 32);
            synchronized (CommunityUnlock.class) {
                return !closed && !local.contains(KEY)
                        && local.edit().putString(KEY, Base64.encodeToString(record, Base64.NO_WRAP)).commit();
            }
        } finally { key.clearPassword(); }
    }
}
