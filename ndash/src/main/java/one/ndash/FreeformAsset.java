// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.graphics.Bitmap;
import android.util.Base64;
import java.nio.ByteBuffer;
import java.util.Arrays;
import one.ndash.CreatorArtJson.Obj;
import static one.ndash.CreatorArtJson.check;
import static one.ndash.CreatorTheme.*;

/** Only fixed-stride RGBA or alpha runs. No file decoders or supplied typefaces. */
final class FreeformAsset {
    final String id;
    final int w, h;
    final boolean font;
    boolean used;
    private final byte[] packets;
    private Bitmap bitmap;

    FreeformAsset(Obj o) {
        id = string(o,"id");
        check(id.matches("a[1-9][0-9]{0,6}") && string(o,"name").matches("[A-Za-z0-9 _.-]{1,64}"));
        w = integer(o.get("w"),1,1920);
        h = integer(o.get("h"),1,1080);
        String kind = string(o,"kind");
        font = kind.equals("font");
        check(font ? w == 1024 && h == 480 : kind.equals("image"));
        String data = string(o,"data");
        check(!data.isEmpty() && data.length() % 4 == 0);
        packets = Base64.decode(data,Base64.NO_WRAP);
        // Android's decoder alone accepts extra whitespace and noncanonical padding bits.
        check(Base64.encodeToString(packets,Base64.NO_WRAP).equals(data));
        int pixels = 0, stride = font ? 1 : 4;
        for (int i = 0; i < packets.length;) {
            int tag = packets[i++] & 255, count = 1 + (tag & 127);
            pixels += count;
            i += (tag >= 128 ? 1 : count) * stride;
            check(i <= packets.length && pixels <= w * h);
        }
        check(pixels == w * h);
    }
    /** Decode on first use, sharing one immutable-in-practice texture between layers
     * and pages. A row buffer, not a second full RGBA surface, handles large images. */
    synchronized Bitmap bitmap() {
        if (bitmap != null) return bitmap;
        if (font) {
            byte[] alpha = new byte[w*h];
            int out = 0;
            for (int i = 0; i < packets.length;) {
                int tag = packets[i++] & 255, count = 1 + (tag & 127);
                if (tag >= 128) Arrays.fill(alpha,out,out+count,packets[i++]);
                else {
                    System.arraycopy(packets,i,alpha,out,count);
                    i += count;
                }
                out += count;
            }
            Bitmap mask = Bitmap.createBitmap(w,h,Bitmap.Config.ALPHA_8);
            mask.copyPixelsFromBuffer(ByteBuffer.wrap(alpha)); // atlas width is exactly 1024
            bitmap = mask;
        } else {
            Bitmap image = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            int[] row = new int[w];
            int x = 0, y = 0;
            for (int i = 0; i < packets.length;) {
                int tag = packets[i++] & 255, count = 1 + (tag & 127);
                for (int n = 0; n < count; n++) {
                    row[x++] = (packets[i+3] << 24) | ((packets[i] & 255) << 16)
                            | ((packets[i+1] & 255) << 8) | (packets[i+2] & 255);
                    if (tag < 128 || n == count-1) i += 4;
                    if (x == w) {
                        image.setPixels(row,0,w,0,y++,w,1);
                        x = 0;
                    }
                }
            }
            bitmap = image;
        }
        return bitmap;
    }
}
