// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash.settings;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;
import android.util.AtomicFile;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;

/** Private storage in a separate, independently installed app. No path, URI or object import. */
public final class SettingsProvider extends ContentProvider {
    private static final String CLIENT = "one.ndash";
    private static final int MAX = 32768;
    private static final Object LOCK = new Object();
    @Override public boolean onCreate() { return true; }

    private void checkCaller() {
        int uid = Binder.getCallingUid();
        PackageManager pm = getContext().getPackageManager();
        String[] packages = pm.getPackagesForUid(uid);
        if (packages == null || packages.length != 1 || !CLIENT.equals(packages[0])
                || pm.checkSignatures(uid, Process.myUid()) != PackageManager.SIGNATURE_MATCH)
            throw new SecurityException("Only the paired NDash app can access settings");
    }

    private static File location(Context context) { return new File(context.getFilesDir(), "display.v1"); }
    static boolean hasBackup(Context context) {
        synchronized (LOCK) { return location(context).isFile(); }
    }

    private static byte[] read(File file) throws IOException {
        AtomicFile saved = new AtomicFile(file);
        if (!file.exists() && !new File(file.getPath() + ".bak").exists()) return null;
        try (FileInputStream input = saved.openRead()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] chunk = new byte[2048];
            int n;
            while ((n = input.read(chunk)) != -1) {
                if (out.size() + n > MAX) throw new IOException();
                out.write(chunk, 0, n);
            }
            if (out.size() <= 36) throw new IOException();
            return out.toByteArray();
        }
    }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        checkCaller();
        if (!("get.v1".equals(method) || "put.v1".equals(method)) || arg != null) return null;
        synchronized (LOCK) {
            try {
                File file = location(getContext());
                byte[] current = read(file);
                if ("put.v1".equals(method)) {
                    byte[] next = extras == null ? null : extras.getByteArray("next");
                    // Compare and swap. An old client cannot blindly replace a newer or damaged snapshot.
                    if (next == null || next.length <= 36 || next.length > MAX
                            || !Arrays.equals(current, extras.getByteArray("previous"))) return null;
                    AtomicFile saved = new AtomicFile(file);
                    FileOutputStream out = saved.startWrite();
                    try {
                        out.write(next);
                        out.getFD().sync();
                        saved.finishWrite(out);
                    } catch (IOException e) { saved.failWrite(out); throw e; }
                    current = read(file);
                    if (!Arrays.equals(current, next)) return null;
                }
                Bundle result = new Bundle();
                result.putByteArray("snapshot", current);
                return result;
            } catch (IOException failure) { return null; }
        }
    }

    @Override public String getType(Uri uri) { return null; }
    @Override public Cursor query(Uri uri, String[] cols, String where, String[] args, String order) { throw new SecurityException(); }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new SecurityException(); }
    @Override public int delete(Uri uri, String where, String[] args) { throw new SecurityException(); }
    @Override public int update(Uri uri, ContentValues values, String where, String[] args) { throw new SecurityException(); }
}
