package com.tuxdash.unlockanim;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

/** A tiny phone that plays the chosen animation in a loop. Tap to replay. */
final class PreviewView extends View {
    private static final int PAUSE = 900, COLS = 4, ROWS = 5;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF screen = new RectF(), icon = new RectF();
    private final Motion.Frame frame = new Motion.Frame();
    private Config config = new Config();
    private Motion motion;
    private float[][] centres;
    private long start;
    private Snapshot home;
    private Bitmap wallpaper;
    private final Path outline = new Path();
    private final Rect crop = new Rect();
    private int body = 0xFF15202B, frameColor = 0xFF4A4F57;

    PreviewView(Context c) {
        super(c);
        setOnClickListener(new OnClickListener() {
            public void onClick(View v) { replay(); }
        });
    }

    void colors(int screenColor, int borderColor) {
        body = screenColor;
        frameColor = borderColor;
    }

    void home(Snapshot s) {
        home = s;
        motion = null;
        replay();
    }

    void wallpaper(Bitmap b) {
        wallpaper = b;
        invalidate();
    }

    void show(Config c) {
        config = Config.decode(c.encode());
        motion = null;
        replay();
    }

    void replay() {
        start = SystemClock.uptimeMillis();
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        motion = null;
    }

    private void layoutPhone() {
        float h = getHeight() * 0.94f;
        float w = Math.min(getWidth() * 0.9f, h * (home == null ? 0.47f : (float) home.width / home.height));
        if (home != null) h = w * home.height / home.width;
        screen.set((getWidth() - w) / 2, (getHeight() - h) / 2, (getWidth() + w) / 2, (getHeight() + h) / 2);
        if (home != null) {
            centres = new float[home.images.length][];
            for (int i = 0; i < centres.length; i++) {
                centres[i] = new float[] {home.rects[i * 4] + home.rects[i * 4 + 2] / 2,
                        home.rects[i * 4 + 1] + home.rects[i * 4 + 3] / 2};
            }
            // same coordinates as in the launcher, scaled only when drawn
            motion = new Motion(config, home.width, home.height, centres);
            return;
        }
        centres = new float[COLS * (ROWS + 1)][];
        int n = 0;
        for (int r = 0; r < ROWS; r++)
            for (int k = 0; k < COLS; k++)
                centres[n++] = new float[] {w * (k + 0.5f) / COLS, h * (0.1f + 0.135f * r)};
        for (int k = 0; k < COLS; k++)
            centres[n++] = new float[] {w * (k + 0.5f) / COLS, h * 0.9f};
        motion = new Motion(config, w, h, centres);
    }

    @Override protected void onDraw(Canvas canvas) {
        if (motion == null) layoutPhone();
        float round = screen.width() * 0.12f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(home == null ? body : 0xFF26313D); // real labels are white
        canvas.drawRoundRect(screen, round, round, paint);
        canvas.save();
        outline.reset();
        outline.addRoundRect(screen, round, round, Path.Direction.CW);
        canvas.clipPath(outline);
        if (wallpaper != null) {
            // centre crop: the stored wallpaper can be wider than the screen
            float fit = Math.min(wallpaper.getWidth() / screen.width(), wallpaper.getHeight() / screen.height());
            int cw = (int) (screen.width() * fit), ch = (int) (screen.height() * fit);
            int left = (wallpaper.getWidth() - cw) / 2, top = (wallpaper.getHeight() - ch) / 2;
            crop.set(left, top, left + cw, top + ch);
            paint.setAlpha(255);
            paint.setFilterBitmap(true);
            canvas.drawBitmap(wallpaper, crop, screen, paint);
        }
        float elapsed = (SystemClock.uptimeMillis() - start) % (motion.duration() + PAUSE);
        float size = screen.width() / COLS * 0.62f;
        float k = home == null ? 1f : screen.width() / home.width;
        canvas.translate(screen.left, screen.top);
        canvas.scale(k, k);
        for (int i = 0; i < centres.length; i++) {
            motion.frame(i, elapsed, frame);
            canvas.save();
            canvas.translate(centres[i][0] + frame.x, centres[i][1] + frame.y);
            canvas.rotate(frame.rotation);
            canvas.scale(frame.scale, frame.scale);
            if (home != null && home.images[i] != null) {
                float hw = home.rects[i * 4 + 2] / 2, hh = home.rects[i * 4 + 3] / 2;
                paint.setColor(Color.WHITE);
                paint.setFilterBitmap(true);
                paint.setAlpha((int) (frame.alpha * 255));
                icon.set(-hw, -hh, hw, hh);
                canvas.drawBitmap(home.images[i], null, icon, paint);
                canvas.restore();
                continue;
            }
            float side = home == null ? size : home.rects[i * 4 + 2] * 0.6f;
            int color = Color.HSVToColor(new float[] {(i * 47) % 360, 0.55f, 0.95f});
            paint.setColor(color);
            paint.setAlpha((int) (frame.alpha * 255));
            icon.set(-side / 2, -side / 2, side / 2, side / 2);
            canvas.drawRoundRect(icon, side * 0.32f, side * 0.32f, paint);
            canvas.restore();
        }
        canvas.restore();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(screen.width() * 0.015f);
        paint.setColor(frameColor);
        canvas.drawRoundRect(screen, round, round, paint);
        postInvalidateOnAnimation();
    }
}
