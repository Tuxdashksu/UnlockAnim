package com.tuxdash.unlockanim;

/** All animation settings, passed between processes as one string. */
final class Config {
    static final int SIGNATURE = 0, PIXEL = 1, IOS = 2, CUSTOM = 3;

    int style = SIGNATURE;
    int speed = 100;       // percent, for every style
    // custom animation
    int duration = 500;    // ms per icon
    int wave = 200;        // ms between the first and the last icon
    int order = 3;         // together, top, bottom, centre, edges, left, random
    int easing = 1;        // smooth, overshoot, spring, bounce, linear
    int scale = 40;        // start size, percent
    int spread = 40;       // start distance from centre, percent (100 = in place)
    int shiftX = 0;        // percent of screen width
    int shiftY = 0;        // percent of screen height
    int rotate = 0;        // degrees
    int fade = 150;        // ms
    int dock = 0;          // 1 = dock rises from below
    int x1 = 34, y1 = 156, x2 = 64, y2 = 100; // own bezier curve, percent

    private static final String[] KEYS = {"style", "speed", "duration", "wave", "order", "easing",
            "scale", "spread", "shiftX", "shiftY", "rotate", "fade", "dock", "x1", "y1", "x2", "y2"};

    private int[] values() {
        return new int[] {style, speed, duration, wave, order, easing, scale, spread, shiftX,
                shiftY, rotate, fade, dock, x1, y1, x2, y2};
    }

    String encode() {
        int[] v = values();
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < v.length; i++) s.append(KEYS[i]).append('=').append(v[i]).append(';');
        return s.toString();
    }

    private static int in(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    static Config decode(String s) {
        Config c = new Config();
        if (s == null) return c;
        int[] v = c.values();
        for (String part : s.split(";")) {
            int eq = part.indexOf('=');
            if (eq < 0) continue;
            for (int i = 0; i < KEYS.length; i++) {
                if (!KEYS[i].equals(part.substring(0, eq))) continue;
                try {
                    v[i] = Integer.parseInt(part.substring(eq + 1));
                } catch (NumberFormatException e) {
                    // keep the default
                }
            }
        }
        // presets can come from someone else's file: keep everything inside the slider ranges
        c.style = in(v[0], 0, 3);
        c.speed = in(v[1], 25, 300);
        c.duration = in(v[2], 100, 1500);
        c.wave = in(v[3], 0, 800);
        c.order = in(v[4], 0, 6);
        c.easing = in(v[5], 0, 5);
        c.scale = in(v[6], 0, 300);
        c.spread = in(v[7], 0, 300);
        c.shiftX = in(v[8], -100, 100);
        c.shiftY = in(v[9], -100, 100);
        c.rotate = in(v[10], -360, 360);
        c.fade = in(v[11], 25, 600);
        c.dock = in(v[12], 0, 1);
        // x must stay inside 0..100, otherwise the curve goes back in time
        c.x1 = in(v[13], 0, 100);
        c.y1 = in(v[14], -60, 180);
        c.x2 = in(v[15], 0, 100);
        c.y2 = in(v[16], -60, 180);
        return c;
    }
}
