package com.tuxdash.unlockanim;

import java.util.ArrayList;
import java.util.Collections;
import java.util.TreeSet;

/** Pure animation math, shared by the hook and the preview. */
final class Motion {
    static final class Frame {
        float x, y, scale, alpha, rotation; // x, y are offsets from the resting place
    }

    private final Config c;
    private final float w, h;
    private final float[] dx, dy, delay; // dx, dy: icon centre relative to screen centre
    private final boolean[] dock;
    private final float length; // unscaled ms

    /** centres[i] = {x, y} of icon i inside a w x h screen. */
    Motion(Config config, float width, float height, float[][] centres) {
        c = config;
        w = Math.max(1f, width);
        h = Math.max(1f, height);
        int n = centres.length;
        dx = new float[n];
        dy = new float[n];
        delay = new float[n];
        dock = new boolean[n];
        float max = Math.max(1f, (float) Math.hypot(w / 2, h / 2));
        TreeSet<Integer> rowSet = new TreeSet<Integer>(), colSet = new TreeSet<Integer>();
        int[] row = new int[n], col = new int[n];
        for (int i = 0; i < n; i++) {
            dx[i] = centres[i][0] - w / 2;
            dy[i] = centres[i][1] - h / 2;
            dock[i] = centres[i][1] > h * 13f / 16f;
            row[i] = (int) (centres[i][1] * 16 / h);
            col[i] = (int) (centres[i][0] * 8 / w);
            rowSet.add(row[i]);
            colSet.add(col[i]);
        }
        ArrayList<Integer> rows = new ArrayList<Integer>(rowSet), cols = new ArrayList<Integer>(colSet);
        float longest = 0;
        for (int i = 0; i < n; i++) {
            float dist = (float) Math.hypot(dx[i], dy[i]);
            switch (c.style) {
                case Config.PIXEL:
                    delay[i] = (1f - Math.min(1f, dist / (max * 0.8f))) * 130f;
                    break;
                case Config.IOS:
                    delay[i] = Math.min(1f, dist / max) * 60f;
                    break;
                case Config.CUSTOM:
                    delay[i] = c.wave * key(i, Collections.binarySearch(rows, row[i]), rows.size(),
                            Collections.binarySearch(cols, col[i]), cols.size(), dist / max);
                    break;
                default:
                    delay[i] = Collections.binarySearch(rows, row[i]) * 55f;
            }
            longest = Math.max(longest, delay[i]);
        }
        if (c.style == Config.PIXEL) length = 600;
        else if (c.style == Config.IOS) length = 700;
        else if (c.style == Config.CUSTOM) length = c.duration + longest;
        else length = 520 + longest;
    }

    // 0 = starts first, 1 = starts last
    private float key(int i, int row, int rows, int col, int cols, float dist) {
        float r = rows > 1 ? (float) row / (rows - 1) : 0;
        float k = cols > 1 ? (float) col / (cols - 1) : 0;
        switch (c.order) {
            case 1: return r;
            case 2: return 1 - r;
            case 3: return Math.min(1f, dist);
            case 4: return 1 - Math.min(1f, dist);
            case 5: return k;
            case 6: return ((i * 7919 + 13) % 101) / 100f;
            default: return 0;
        }
    }

    /** Real duration in ms, speed applied. */
    long duration() {
        return Math.max(1, Math.round(length * 100f / c.speed));
    }

    /** State of icon i after `elapsed` real ms. */
    void frame(int i, float elapsed, Frame f) {
        float ms = elapsed * c.speed / 100f;
        boolean done = elapsed >= duration();
        f.x = f.y = f.rotation = 0;
        f.scale = f.alpha = 1;
        if (done) return;
        if (c.style == Config.PIXEL) {
            float left = 1f - ms / 600f;
            float s = 1f - 0.38f * left * left * left;
            f.x = dx[i] * (s - 1f);
            f.y = dy[i] * (s - 1f);
            f.scale = s;
            f.alpha = clamp((ms - delay[i]) / 80f);
        } else if (c.style == Config.IOS) {
            float t = Math.max(0f, ms - delay[i]);
            float x = t / 75f; // critically damped spring
            float left = (float) ((1f + x) * Math.exp(-x));
            if (dock[i]) {
                f.y = h * 0.12f * left;
            } else {
                float s = 1f + 0.7f * left;
                f.x = dx[i] * (s - 1f);
                f.y = dy[i] * (s - 1f);
                f.scale = s;
            }
            f.alpha = Math.min(1f, t / 160f);
        } else if (c.style == Config.CUSTOM) {
            float passed = ms - delay[i];
            float p = ease(clamp(passed / c.duration));
            float left = 1f - p;
            if (c.dock == 1 && dock[i]) {
                f.y = h * 0.15f * left;
            } else {
                float spread = c.spread / 100f - 1f;
                f.x = (dx[i] * spread + w * c.shiftX / 100f) * left;
                f.y = (dy[i] * spread + h * c.shiftY / 100f) * left;
                f.scale = Math.max(0f, c.scale / 100f + (1f - c.scale / 100f) * p);
                f.rotation = c.rotate * left;
            }
            f.alpha = clamp(passed / Math.min(c.fade, c.duration));
        } else {
            float t = clamp((ms - delay[i]) / 520f);
            float p = overshoot(t, 0.7f);
            f.x = -dx[i] * 0.65f * (1f - p);
            f.y = -dy[i] * 0.65f * (1f - p);
            f.scale = 1f - 0.55f * (1f - Math.min(1f, p));
            f.alpha = Math.min(1f, t * 520f / 120f);
        }
    }

    private float ease(float t) {
        if (t >= 1f) return 1f;
        switch (c.easing) {
            case 1: return overshoot(t, 1.6f);
            case 2: return (float) (1 - Math.exp(-6 * t) * Math.cos(10 * t));
            case 3: return bounce(t);
            case 4: return t;
            case 5: return bezier(t);
            default: return 1 - (1 - t) * (1 - t) * (1 - t);
        }
    }

    // y of the user's curve at time t: find the curve parameter by bisection
    private float bezier(float t) {
        float low = 0, high = 1;
        for (int i = 0; i < 20; i++) {
            float mid = (low + high) / 2;
            if (cubic(mid, c.x1 / 100f, c.x2 / 100f) < t) low = mid;
            else high = mid;
        }
        return cubic((low + high) / 2, c.y1 / 100f, c.y2 / 100f);
    }

    private static float cubic(float u, float a, float b) {
        float r = 1 - u;
        return 3 * r * r * u * a + 3 * r * u * u * b + u * u * u;
    }

    private static float overshoot(float t, float tension) {
        t -= 1f;
        return t * t * ((tension + 1) * t + tension) + 1f;
    }

    private static float bounce(float t) {
        float k = 7.5625f;
        if (t < 1 / 2.75f) return k * t * t;
        if (t < 2 / 2.75f) { t -= 1.5f / 2.75f; return k * t * t + 0.75f; }
        if (t < 2.5 / 2.75f) { t -= 2.25f / 2.75f; return k * t * t + 0.9375f; }
        t -= 2.625f / 2.75f;
        return k * t * t + 0.984375f;
    }

    private static float clamp(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}
