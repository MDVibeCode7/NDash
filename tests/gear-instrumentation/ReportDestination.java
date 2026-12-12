package one.ndash.gearqa;

import android.app.Activity;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.Process;
import java.io.File;
import java.io.FileNotFoundException;

/** A single file on the isolated QA emulator, accessible only to the app's signer. */
public final class ReportDestination extends ContentProvider {
    static final Uri OUTPUT = Uri.parse("content://one.ndash.gearqa.documents/report.txt");

    public static final class Bootstrap extends Activity {
        @Override protected void onCreate(Bundle state) { super.onCreate(state); finish(); }
    }

    @Override public boolean onCreate() { return "ranchu".equals(Build.HARDWARE) || Build.FINGERPRINT.contains("generic"); }
    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!onCreate() || !OUTPUT.equals(uri) || getContext().getPackageManager().checkSignatures(
                Binder.getCallingUid(), Process.myUid()) != PackageManager.SIGNATURE_MATCH) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(new File(getContext().getCacheDir(), "report.txt"), ParcelFileDescriptor.parseMode(mode));
    }
    @Override public String getType(Uri uri) { return OUTPUT.equals(uri) ? "text/plain" : null; }
    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
}
