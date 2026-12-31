package com.tuxdash.unlockanim;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;

/** Cubic bezier editor: drag the two handles. */
final class CurveView extends View {
    static final int LOW = -60, HIGH = 180; // vertical range, percent

    interface Listener {
        void changed(boolean finished);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Md md;
    private final Config config;
    private final Listener listener;
    private int handle;

    CurveView(Context c, Md md, Config config, Listener listener) {
        super(c);
        this.md = md;
        this.config = config;
        this.listener = listener;
    }

    private float x(float percent) {
        return md.px(16) + (getWidth() - md.px(32)) * percent / 100f;
    }

    private float y(float percent) {
        return md.px(12) + (getHeight() - md.px(24)) * (HIGH - percent) / (HIGH - LOW);
    }

    private void line(Canvas c, float x1, float y1, float x2, float y2, int color, float width) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(color);
        paint.setStrokeWidth(md.px(width));
        c.drawLine(x1, y1, x2, y2, paint);
    }

    @Override protected void onDraw(Canvas c) {
        line(c, x(0), y(0), x(100), y(0), md.outline, 1);
        line(c, x(0), y(100), x(100), y(100), md.outline, 1);
        line(c, x(0), y(0), x(config.x1), y(config.y1), md.variant, 2);
        line(c, x(100), y(100), x(config.x2), y(config.y2), md.variant, 2);
        path.reset();
        path.moveTo(x(0), y(0));
        path.cubicTo(x(config.x1), y(config.y1), x(config.x2), y(config.y2), x(100), y(100));
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(md.primary);
        paint.setStrokeWidth(md.px(4));
        c.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
        c.drawCircle(x(config.x1), y(config.y1), md.px(11), paint);
        c.drawCircle(x(config.x2), y(config.y2), md.px(11), paint);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float px = e.getX(), py = e.getY();
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            double a = Math.hypot(px - x(config.x1), py - y(config.y1));
            double b = Math.hypot(px - x(config.x2), py - y(config.y2));
            // away from the handles the touch scrolls the page
            if (Math.min(a, b) > md.px(40)) return false;
            handle = a <= b ? 1 : 2;
            getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        }
        int nx = Math.max(0, Math.min(100, Math.round((px - md.px(16)) * 100f / Math.max(1, getWidth() - md.px(32)))));
        int ny = Math.max(LOW, Math.min(HIGH, Math.round(HIGH - (py - md.px(12)) * (HIGH - LOW)
                / Math.max(1, getHeight() - md.px(24)))));
        if (action == MotionEvent.ACTION_MOVE) {
            if (handle == 1) { config.x1 = nx; config.y1 = ny; }
            else { config.x2 = nx; config.y2 = ny; }
            invalidate();
            listener.changed(false);
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            listener.changed(true);
        }
        return true;
    }
}
