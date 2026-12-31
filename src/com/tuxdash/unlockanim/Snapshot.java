package com.tuxdash.unlockanim;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Picture;
import android.view.View;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;

/** The real home screen: where every icon sits and what it looks like. */
final class Snapshot {
    static final String REQUEST = "com.tuxdash.unlockanim.SNAPSHOT_REQUEST";
    static final String REPLY = "com.tuxdash.unlockanim.SNAPSHOT";
    private static final String FILE = "home2.bin";

    int width, height;
    float[] rects; // left, top, width, height per item, in launcher window pixels
    Bitmap[] images;
    private byte[][] data;

    /**
     * Where v sits inside root: {left, top, width, height}. Parents count by layout and scroll only,
     * because a launcher in the background keeps its workspace scaled down. v's own scale and
     * translation count, Launcher3 uses them to fit widgets.
     */
    static float[] rect(View v, View root) {
        float x = v.getTranslationX() + v.getPivotX() * (1 - v.getScaleX());
        float y = v.getTranslationY() + v.getPivotY() * (1 - v.getScaleY());
        for (View c = v; c != root && c.getParent() instanceof View; c = (View) c.getParent()) {
            View parent = (View) c.getParent();
            x += c.getLeft() - parent.getScrollX();
            y += c.getTop() - parent.getScrollY();
        }
        return new float[] {x, y, v.getWidth() * v.getScaleX(), v.getHeight() * v.getScaleY()};
    }

    // runs in the launcher
    static Intent capture(View decor, List<View> views) {
        int w = decor.getWidth(), h = decor.getHeight(), n = views.size();
        float k = Math.min(1f, 480f / Math.max(1, w)); // keeps the broadcast small
        float[] rects = new float[n * 4];
        Intent reply = new Intent(REPLY).setPackage("com.tuxdash.unlockanim")
                .putExtra("w", w).putExtra("h", h).putExtra("rects", rects);
        int total = 0;
        for (int i = 0; i < n; i++) {
            View v = views.get(i);
            System.arraycopy(rect(v, decor), 0, rects, i * 4, 4);
            byte[] image = render(v, k);
            total += image.length;
            // binder transactions are limited to about 1 MB
            if (total < 600000) reply.putExtra("i" + i, image);
        }
        reply.putExtra("rects", rects);
        return reply;
    }

    private static byte[] render(View v, float k) {
        try {
            int w = Math.max(1, Math.round(v.getWidth() * k)), h = Math.max(1, Math.round(v.getHeight() * k));
            Picture picture = new Picture();
            Canvas canvas = picture.beginRecording(w, h);
            canvas.scale(k, k);
            v.draw(canvas);
            picture.endRecording();
            // launcher icons can be hardware bitmaps, which a software canvas refuses to draw
            Bitmap bitmap = (Bitmap) Bitmap.class
                    .getMethod("createBitmap", Picture.class, int.class, int.class, Bitmap.Config.class)
                    .invoke(null, picture, w, h, Bitmap.Config.ARGB_8888);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.WEBP, 80, out);
            return out.toByteArray();
        } catch (Throwable t) {
            android.util.Log.w("UnlockAnim", "render failed", t);
            return new byte[0];
        }
    }

    // runs in the settings app
    static Snapshot from(Intent i) {
        Snapshot s = new Snapshot();
        s.width = i.getIntExtra("w", 0);
        s.height = i.getIntExtra("h", 0);
        s.rects = i.getFloatArrayExtra("rects");
        if (s.width <= 0 || s.height <= 0 || s.rects == null || s.rects.length < 4) return null;
        s.data = new byte[s.rects.length / 4][];
        for (int k = 0; k < s.data.length; k++) {
            byte[] b = i.getByteArrayExtra("i" + k);
            s.data[k] = b == null ? new byte[0] : b;
        }
        s.decode();
        return s;
    }

    private void decode() {
        images = new Bitmap[data.length];
        for (int k = 0; k < data.length; k++) {
            images[k] = BitmapFactory.decodeByteArray(data[k], 0, data[k].length);
        }
    }

    void save(Context c) {
        try (DataOutputStream out = new DataOutputStream(c.openFileOutput(FILE, Context.MODE_PRIVATE))) {
            out.writeInt(width);
            out.writeInt(height);
            out.writeInt(data.length);
            for (float f : rects) out.writeFloat(f);
            for (byte[] b : data) {
                out.writeInt(b.length);
                out.write(b);
            }
        } catch (IOException e) {
            android.util.Log.w("UnlockAnim", "snapshot not saved", e);
        }
    }

    static Snapshot load(Context c) {
        try (DataInputStream in = new DataInputStream(c.openFileInput(FILE))) {
            Snapshot s = new Snapshot();
            s.width = in.readInt();
            s.height = in.readInt();
            int n = in.readInt();
            s.rects = new float[n * 4];
            s.data = new byte[n][];
            for (int k = 0; k < s.rects.length; k++) s.rects[k] = in.readFloat();
            for (int k = 0; k < n; k++) {
                s.data[k] = new byte[in.readInt()];
                in.readFully(s.data[k]);
            }
            s.decode();
            return s;
        } catch (IOException e) {
            return null;
        }
    }
}
