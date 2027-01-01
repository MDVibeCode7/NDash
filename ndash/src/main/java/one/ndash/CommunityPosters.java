// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import one.ndash.CommunityCatalog.Design;
import one.ndash.CommunityCatalog.Row;
import one.ndash.CommunityLibrary.Stage;

/** Disposable, fixed-size, app-rendered pixels only. Never used for preview verification or Apply. */
final class CommunityPosters {
    private static final int WIDTH = 384, HEIGHT = 144, BYTES = WIDTH * HEIGHT * 2;
    private final Context context;
    private final int redline;
    private final File cache;

    CommunityPosters(Context context, int redline) {
        this.context = context;
        this.redline = redline;
        cache = new File(context.getCacheDir(),"studio-street-v1.rgb");
    }

    // Each worker owns a painter and uses only the existing isolated gallery sample.
    Bitmap draw(Design design) {
        Bitmap image = Bitmap.createBitmap(WIDTH,HEIGHT,Bitmap.Config.RGB_565);
        image.eraseColor(0xff090e15);
        CreatorPainter painter = new CreatorPainter(context,design.theme,"street",new DashboardUnits(),redline);
        PerformanceTelemetry.Frame sample = InstrumentPreview.streetSample();
        Timeline.Peaks peaks = new Timeline.Peaks();
        peaks.add(0,sample);
        painter.update(sample,peaks,"D","DCT selector");
        painter.draw(new Canvas(image),WIDTH,HEIGHT);
        return image;
    }

    // Write one bounded file instead of retaining the catalogue's layer graphs in the old radio heap.
    final class Batch implements CommunityCatalog.Poster {
        private final Map<String,Bitmap> first = new HashMap<>();
        private Stage pending;
        private DataOutputStream out;
        private boolean failed;

        @Override public void render(Design design) {
            if (failed) return;
            try {
                if (pending == null) {
                    File file = File.createTempFile("posters-",".part",context.getCacheDir());
                    pending = new Stage(file,cache);
                    out = new DataOutputStream(new FileOutputStream(file));
                }
                Bitmap cover = draw(design);
                if (first.size() < 3) first.put(design.row.digest,cover);
                ByteBuffer pixels = ByteBuffer.allocate(BYTES);
                cover.copyPixelsToBuffer(pixels);
                out.writeUTF(design.row.digest);
                out.write(pixels.array());
                if (!first.containsValue(cover)) cover.recycle();
            } catch (IOException | RuntimeException problem) {
                failed = true;
                discard(); // A missing optional cache must not prevent a valid index refresh.
            }
        }

        void finish() {
            if (out == null) return;
            try { out.close(); } catch (IOException invalid) { discard(); }
            out = null;
        }

        Map<String,Bitmap> publish(CommunityCatalog.Check check) {
            if (pending != null) {
                try { pending.publish(check); } catch (IOException unavailable) { pending.discard(); }
            }
            return first;
        }

        void discard() {
            if (out != null) try { out.close(); } catch (IOException ignored) { }
            if (pending != null) pending.discard();
            pending = null;
            out = null;
        }
    }

    Bitmap read(Row row) throws IOException {
        if (!cache.isFile() || cache.length() > (66L + BYTES) * CommunityCatalog.MAX_ROWS) return null;
        try (RandomAccessFile file = new RandomAccessFile(cache,"r")) {
            for (int i=0; i<CommunityCatalog.MAX_ROWS && file.getFilePointer()<file.length(); i++) {
                if (!file.readUTF().equals(row.digest)) {
                    file.seek(file.getFilePointer()+BYTES);
                    continue;
                }
                byte[] buffer = new byte[BYTES];
                file.readFully(buffer);
                Bitmap image = Bitmap.createBitmap(WIDTH,HEIGHT,Bitmap.Config.RGB_565);
                image.copyPixelsFromBuffer(ByteBuffer.wrap(buffer));
                return image;
            }
            return null;
        }
    }
}
