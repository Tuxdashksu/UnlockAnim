package com.tuxdash.unlockanim;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;

/** Material 3 colour roles and the few widgets the settings screen needs, without libraries. */
final class Md {
    final boolean dark;
    final int primary, onPrimary, secondary, onSecondary, surface, container, highest, onSurface,
            variant, outline;
    private final Context c;
    final float dp;

    Md(Context context) {
        c = context;
        dp = c.getResources().getDisplayMetrics().density;
        dark = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        // dynamic colour from the wallpaper on Android 12+, M3 baseline otherwise
        primary = dark ? role("accent1_200", 0xFFD0BCFF) : role("accent1_600", 0xFF6750A4);
        onPrimary = dark ? role("accent1_800", 0xFF381E72) : role("accent1_0", 0xFFFFFFFF);
        secondary = dark ? role("accent2_700", 0xFF4A4458) : role("accent2_100", 0xFFE8DEF8);
        onSecondary = dark ? role("accent2_100", 0xFFE8DEF8) : role("accent2_900", 0xFF1D192B);
        surface = dark ? role("neutral1_900", 0xFF141218) : role("neutral1_10", 0xFFFEF7FF);
        container = dark ? role("neutral1_800", 0xFF211F26) : role("neutral1_50", 0xFFF3EDF7);
        highest = dark ? role("neutral2_700", 0xFF36343B) : role("neutral2_100", 0xFFE6E0E9);
        onSurface = dark ? role("neutral1_100", 0xFFE6E0E9) : role("neutral1_900", 0xFF1D1B20);
        variant = dark ? role("neutral2_200", 0xFFCAC4D0) : role("neutral2_700", 0xFF49454F);
        outline = dark ? role("neutral2_400", 0xFF938F99) : role("neutral2_500", 0xFF79747E);
    }

    private int role(String name, int fallback) {
        if (Build.VERSION.SDK_INT < 31) return fallback;
        int id = c.getResources().getIdentifier("system_" + name, "color", "android");
        return id == 0 ? fallback : c.getResources().getColor(id);
    }

    int px(float v) {
        return Math.round(v * dp);
    }

    static Typeface medium() {
        return Typeface.create("sans-serif-medium", Typeface.NORMAL);
    }

    GradientDrawable shape(int color, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius * dp);
        return d;
    }

    Drawable pressable(int color, float radius, int content) {
        return new RippleDrawable(ColorStateList.valueOf((content & 0x00FFFFFF) | 0x33000000),
                shape(color, radius), shape(0xFFFFFFFF, radius));
    }

    interface Change {
        void changed(int value, boolean finished);
    }

    /** M3 slider: thick split track and a thin handle. Scrolls pass through it. */
    final class Slider extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final int min, max, slop;
        private int value;
        private float downX, downY;
        private boolean dragging;
        Change listener;

        Slider(int min, int max, int value) {
            super(c);
            this.min = min;
            this.max = max;
            slop = ViewConfiguration.get(c).getScaledTouchSlop();
            setValue(value);
        }

        int value() {
            return value;
        }

        void setValue(int v) {
            value = Math.max(min, Math.min(max, v));
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float pad = px(4), w = getWidth() - 2 * pad, cy = getHeight() / 2f;
            float x = pad + w * (value - min) / (max - min);
            float half = px(7), gap = px(7);
            paint.setColor(primary);
            if (x - gap > 0) {
                rect.set(0, cy - half, x - gap, cy + half);
                canvas.drawRoundRect(rect, half, half, paint);
            }
            paint.setColor(secondary);
            if (x + gap < getWidth()) {
                rect.set(x + gap, cy - half, getWidth(), cy + half);
                canvas.drawRoundRect(rect, half, half, paint);
            }
            paint.setColor(primary);
            rect.set(x - px(2), cy - px(18), x + px(2), cy + px(18));
            canvas.drawRoundRect(rect, px(2), px(2), paint);
        }

        private void touch(float x, boolean finished) {
            float pad = px(4), w = Math.max(1, getWidth() - 2 * pad);
            setValue(min + Math.round((max - min) * (x - pad) / w));
            if (listener != null) listener.changed(value, finished);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getX();
                    downY = e.getY();
                    dragging = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = Math.abs(e.getX() - downX), dy = Math.abs(e.getY() - downY);
                    if (!dragging && dx > slop && dx > dy) {
                        dragging = true;
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (dragging) touch(e.getX(), false);
                    return true;
                case MotionEvent.ACTION_UP:
                    touch(e.getX(), true);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    if (dragging && listener != null) listener.changed(value, true);
                    return true;
            }
            return false;
        }
    }

    /** M3 switch. */
    final class Toggle extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        boolean on;

        Toggle(boolean on) {
            super(c);
            this.on = on;
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight(), r = h / 2;
            rect.set(px(1), px(1), w - px(1), h - px(1));
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(on ? primary : highest);
            canvas.drawRoundRect(rect, r, r, paint);
            if (!on) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(px(2));
                paint.setColor(outline);
                canvas.drawRoundRect(rect, r, r, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            paint.setColor(on ? onPrimary : outline);
            canvas.drawCircle(on ? w - r : r, r, px(on ? 12 : 8), paint);
        }
    }

    /** Lays children out in rows, wrapping like M3 chip groups. */
    final class Flow extends ViewGroup {
        Flow() {
            super(c);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            int free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            for (int i = 0; i < getChildCount(); i++) getChildAt(i).measure(free, free);
            setMeasuredDimension(width, arrange(width, false));
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            arrange(r - l, true);
        }

        private int arrange(int width, boolean place) {
            int x = 0, y = 0, row = 0, gap = px(8);
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                int w = v.getMeasuredWidth(), h = v.getMeasuredHeight();
                if (x > 0 && x + w > width) {
                    x = 0;
                    y += row + gap;
                    row = 0;
                }
                if (place) v.layout(x, y, x + w, y + h);
                x += w + gap;
                row = Math.max(row, h);
            }
            return y + row;
        }
    }
}
