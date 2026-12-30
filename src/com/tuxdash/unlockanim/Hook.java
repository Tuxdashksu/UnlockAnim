package com.tuxdash.unlockanim;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Application;
import android.app.Instrumentation;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.app.KeyguardManager;
import android.content.*;
import android.view.*;
import android.view.animation.*;
import de.robv.android.xposed.*;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import java.util.*;

public class Hook implements IXposedHookLoadPackage {
    static final long DURATION = 520, HIDE_DELAY = 1200;
    static final float ROW_DELAY = 55f, FADE = 120f;
    static final float START_SCALE = 0.45f, PULL = 0.65f;
    private ValueAnimator anim;

    private Activity launcher;
    private boolean prepared;
    private final List<View> hidden = new ArrayList<View>();

    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam p) {
        if ("com.android.systemui".equals(p.packageName)) {
            killRipple(p.classLoader);
            earlySignal(p.classLoader);
            listenConfig();
            return;
        }
        if (!"com.android.launcher3".equals(p.packageName)) return;
        XposedBridge.log("UnlockAnim 3.1 loaded");
        // Instrumentation is called by the framework, so this can't be inlined into app code
        XposedBridge.hookAllMethods(Instrumentation.class, "callApplicationOnCreate", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam m) {
                init((Application) m.args[0]);
            }
        });
    }

    // skips drawing of the fingerprint unlock wave
    private static void killRipple(ClassLoader cl) {
        try {
            Class<?> ripple = cl.loadClass("com.android.systemui.biometrics.AuthRippleView");
            java.util.Set<?> hooks = XposedBridge.hookAllMethods(ripple, "onDraw", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam m) {
                    if (hideRipple) m.setResult(null);
                }
            });
            XposedBridge.log("UnlockAnim ripple hooks=" + hooks.size());
        } catch (ClassNotFoundException e) {
            XposedBridge.log("UnlockAnim ripple class not found");
        }
    }

    static final String GOING = "com.tuxdash.unlockanim.GOING_AWAY";

    // runs in SystemUI: tells the launcher the moment the keyguard starts to leave
    private static void earlySignal(ClassLoader cl) {
        try {
            Class<?> proxy = cl.loadClass("android.app.IActivityTaskManager$Stub$Proxy");
            java.util.Set<?> hooks = XposedBridge.hookAllMethods(proxy, "keyguardGoingAway", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam m) {
                    try {
                        Context c = (Context) Class.forName("android.app.ActivityThread")
                                .getMethod("currentApplication").invoke(null);
                        c.sendBroadcast(new Intent(GOING).setPackage("com.android.launcher3").putExtra("delay", delayMs).putExtra("style", style)
                                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND));
                        XposedBridge.log("UnlockAnim goingAway sent");
                    } catch (Throwable t) {
                        XposedBridge.log("UnlockAnim signal failed: " + t);
                    }
                }
            });
            XposedBridge.log("UnlockAnim early hooks=" + hooks.size());
        } catch (ClassNotFoundException e) {
            XposedBridge.log("UnlockAnim early class not found");
        }
    }

    static volatile boolean hideRipple = true;
    static volatile int delayMs = 150;
    private long holdUntil;
    static volatile int style = 0; // SystemUI and launcher copy: 0 = signature, 1 = Pixel, 2 = iOS

    // runs in SystemUI: keeps the switch state from the module's settings screen
    private static void listenConfig() {
        XposedBridge.hookAllMethods(Instrumentation.class, "callApplicationOnCreate", new XC_MethodHook() {
            private boolean done;
            @Override protected void afterHookedMethod(MethodHookParam m) {
                if (done) return;
                done = true;
                try {
                    Context app = (Context) m.args[0];
                    Context dp = (Context) Context.class.getMethod("createDeviceProtectedStorageContext").invoke(app);
                    final SharedPreferences prefs = dp.getSharedPreferences("unlockanim", Context.MODE_PRIVATE);
                    hideRipple = prefs.getBoolean("hide_ripple", true);
                    delayMs = prefs.getInt("delay", 150);
                    style = prefs.getInt("style", 0);
                    BroadcastReceiver r = new BroadcastReceiver() {
                        @Override public void onReceive(Context c, Intent i) {
                            hideRipple = i.getBooleanExtra("hide_ripple", true);
                            delayMs = i.getIntExtra("delay", 150);
                            style = i.getIntExtra("style", 0);
                            prefs.edit().putBoolean("hide_ripple", hideRipple).putInt("delay", delayMs).putInt("style", style).apply();
                            XposedBridge.log("UnlockAnim hideRipple=" + hideRipple);
                        }
                    };
                    Context.class.getMethod("registerReceiver", BroadcastReceiver.class, IntentFilter.class,
                            String.class, Handler.class, int.class)
                            .invoke(app, r, new IntentFilter(SettingsActivity.ACTION),
                                    SettingsActivity.PERMISSION, null, 2);
                } catch (Exception e) {
                    XposedBridge.log("UnlockAnim config failed: " + e);
                }
            }
        });
    }

    private boolean initialized;
    private Handler handler; // created in init(): no main looper at load time
    private final Runnable hide = new Runnable() {
        public void run() { prepare(); }
    };
    // waits for the keyguard to start going away, so a single early check can't miss it
    private final Runnable poll = new Runnable() {
        public void run() {
            play();
            if (prepared) handler.postDelayed(this, 16);
        }
    };

    private void init(Application app) {
        if (initialized) return;
        initialized = true;
        handler = new Handler(Looper.getMainLooper());
        XposedBridge.log("UnlockAnim init");
        try {
            style = app.getSharedPreferences("unlockanim", Context.MODE_PRIVATE).getInt("style", 0);
        } catch (Exception e) {
            XposedBridge.log("UnlockAnim prefs: " + e);
        }
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            public void onActivityResumed(Activity a) {
                if (!isLauncher(a)) return;
                attach(a);
                play();
            }
            public void onActivityCreated(Activity a, Bundle b) {}
            public void onActivityStarted(Activity a) {}
            public void onActivityPaused(Activity a) {}
            public void onActivityStopped(Activity a) {}
            public void onActivitySaveInstanceState(Activity a, Bundle b) {}
            public void onActivityDestroyed(Activity a) {}
        });
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_USER_PRESENT);
        app.registerReceiver(new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                XposedBridge.log("UnlockAnim got " + i.getAction());
                handler.removeCallbacks(hide);
                handler.removeCallbacks(poll);
                if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                    // hide only after the screen has faded to AOD
                    handler.postDelayed(hide, HIDE_DELAY);
                } else {
                    if (Intent.ACTION_SCREEN_ON.equals(i.getAction()) && !prepared) prepare();
                    handler.post(poll);
                }
            }
        }, f);
        BroadcastReceiver early = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                int d = i.getIntExtra("delay", 150);
                style = i.getIntExtra("style", 0);
                c.getSharedPreferences("unlockanim", Context.MODE_PRIVATE).edit().putInt("style", style).apply();
                holdUntil = SystemClock.uptimeMillis() + d;
                handler.postDelayed(new Runnable() {
                    public void run() { play(true); }
                }, d);
            }
        };
        try {
            // 2 = RECEIVER_EXPORTED; only holders of STATUS_BAR_SERVICE (SystemUI) may send
            Context.class.getMethod("registerReceiver", BroadcastReceiver.class, IntentFilter.class,
                    String.class, Handler.class, int.class)
                    .invoke(app, early, new IntentFilter(GOING),
                            "android.permission.STATUS_BAR_SERVICE", null, 2);
        } catch (Exception e) {
            XposedBridge.log("UnlockAnim early receiver failed: " + e);
        }
    }

    private static boolean isLauncher(Object o) {
        return o.getClass().getName().endsWith("Launcher");
    }

    private void attach(Activity a) {
        if (launcher == a) return;
        launcher = a;
        XposedBridge.log("UnlockAnim attach " + a.getClass().getName());
        a.getWindow().getDecorView().getViewTreeObserver().addOnWindowFocusChangeListener(
                new ViewTreeObserver.OnWindowFocusChangeListener() {
                    public void onWindowFocusChanged(boolean focus) {
                        if (focus) play();
                    }
                });
    }

    private void prepare() {
        if (launcher == null) return;
        if (anim != null) anim.end();
        hidden.clear();
        collect(launcher.getWindow().getDecorView());
        for (View v : hidden) { v.animate().cancel(); v.setAlpha(0f); }
        prepared = true;
        XposedBridge.log("UnlockAnim prepare, views=" + hidden.size());
    }

    // the whole desktop grows from the centre, edges and dock appear first
    private void playPixel() {
        View decor = launcher.getWindow().getDecorView();
        float cx = decor.getWidth() / 2f, cy = decor.getHeight() / 2f;
        float max = Math.max(1f, (float) Math.hypot(cx, cy));
        final int n = hidden.size();
        final View[] views = hidden.toArray(new View[n]);
        final float[][] base = new float[n][];
        int[] pos = new int[2];
        for (int i = 0; i < n; i++) {
            View v = views[i];
            v.getLocationInWindow(pos);
            float dx = pos[0] + v.getWidth() / 2f - cx, dy = pos[1] + v.getHeight() / 2f - cy;
            float d = Math.min(1f, (float) Math.hypot(dx, dy) / (max * 0.8f));
            base[i] = new float[] {v.getTranslationX(), v.getTranslationY(), v.getScaleX(),
                    v.getScaleY(), dx, dy, (1f - d) * 130f};
            unclip(v);
        }
        anim = ValueAnimator.ofFloat(0f, 600f);
        anim.setDuration(600);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator a) {
                float ms = (Float) a.getAnimatedValue();
                float left = 1f - ms / 600f;
                float s = 1f - 0.38f * left * left * left;
                for (int i = 0; i < n; i++) {
                    float[] b = base[i];
                    View v = views[i];
                    v.setTranslationX(b[0] + b[4] * (s - 1f));
                    v.setTranslationY(b[1] + b[5] * (s - 1f));
                    v.setScaleX(b[2] * s);
                    v.setScaleY(b[3] * s);
                    v.setAlpha(Math.max(0f, Math.min(1f, (ms - b[6]) / 80f)));
                }
            }
        });
        anim.start();
    }

    // iOS: icons fly in from beyond the screen on a soft spring, the dock rises from below
    private void playIos() {
        View decor = launcher.getWindow().getDecorView();
        float cx = decor.getWidth() / 2f, cy = decor.getHeight() / 2f;
        final float h = Math.max(1, decor.getHeight());
        float max = Math.max(1f, (float) Math.hypot(cx, cy));
        final int n = hidden.size();
        final View[] views = hidden.toArray(new View[n]);
        final float[][] base = new float[n][];
        int[] pos = new int[2];
        for (int i = 0; i < n; i++) {
            View v = views[i];
            v.getLocationInWindow(pos);
            float dx = pos[0] + v.getWidth() / 2f - cx, dy = pos[1] + v.getHeight() / 2f - cy;
            float d = Math.min(1f, (float) Math.hypot(dx, dy) / max);
            boolean dock = dy + cy > h * 13f / 16f;
            base[i] = new float[] {v.getTranslationX(), v.getTranslationY(), v.getScaleX(),
                    v.getScaleY(), dx, dy, d * 60f, dock ? 1f : 0f};
            unclip(v);
        }
        anim = ValueAnimator.ofFloat(0f, 700f);
        anim.setDuration(700);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator a) {
                float ms = (Float) a.getAnimatedValue();
                for (int i = 0; i < n; i++) {
                    float[] b = base[i];
                    View v = views[i];
                    float t = Math.max(0f, ms - b[6]);
                    // critically damped spring: what is left of the way, 1 -> 0
                    float x = t / 75f;
                    float left = ms >= 700f ? 0f : (float) ((1f + x) * Math.exp(-x));
                    if (b[7] > 0f) {
                        v.setTranslationY(b[1] + h * 0.12f * left);
                    } else {
                        float s = 1f + 0.7f * left;
                        v.setTranslationX(b[0] + b[4] * (s - 1f));
                        v.setTranslationY(b[1] + b[5] * (s - 1f));
                        v.setScaleX(b[2] * s);
                        v.setScaleY(b[3] * s);
                    }
                    v.setAlpha(Math.min(1f, t / 160f));
                }
            }
        });
        anim.start();
    }

    // let icons be drawn outside their grid while they fly in
    private static void unclip(View v) {
        for (ViewParent p = v.getParent(); p instanceof ViewGroup; p = p.getParent()) {
            ((ViewGroup) p).setClipChildren(false);
            ((ViewGroup) p).setClipToPadding(false);
        }
    }

    private void collect(View v) {
        if (!(v instanceof ViewGroup)) return;
        ViewGroup g = (ViewGroup) v;
        boolean cells = g.getClass().getName().endsWith("ShortcutAndWidgetContainer");
        for (int i = 0; i < g.getChildCount(); i++) {
            if (cells) hidden.add(g.getChildAt(i));
            else collect(g.getChildAt(i));
        }
    }

    private void play() {
        play(false);
    }

    private void play(boolean early) {
        if (!prepared || launcher == null) return;
        KeyguardManager k = (KeyguardManager) launcher.getSystemService(Context.KEYGUARD_SERVICE);
        if (!early && (k.isKeyguardLocked() || SystemClock.uptimeMillis() < holdUntil)) return;
        prepared = false;
        XposedBridge.log("UnlockAnim play, views=" + hidden.size());
        if (style == 2) {
            playIos();
            return;
        }
        if (style == 1) {
            playPixel();
            return;
        }
        final int h = Math.max(1, launcher.getWindow().getDecorView().getHeight());
        final int n = hidden.size();
        final View[] views = hidden.toArray(new View[n]);
        final float[][] base = new float[n][];
        int[] pos = new int[2];
        int[] ys = new int[n];
        TreeSet<Integer> rows = new TreeSet<Integer>();
        for (int i = 0; i < n; i++) {
            views[i].getLocationInWindow(pos);
            // bucket by centre so icons of one row move together
            ys[i] = (pos[1] + views[i].getHeight() / 2) * 16 / h;
            rows.add(ys[i]);
            unclip(views[i]);
        }
        List<Integer> order = new ArrayList<Integer>(rows);
        for (int i = 0; i < n; i++) {
            View v = views[i];
            View decor = launcher.getWindow().getDecorView();
            v.getLocationInWindow(pos);
            float dx = decor.getWidth() / 2f - (pos[0] + v.getWidth() / 2f);
            float dy = h / 2f - (pos[1] + v.getHeight() / 2f);
            base[i] = new float[] {v.getTranslationY(), v.getScaleX(), v.getScaleY(), dy * PULL,
                    order.indexOf(ys[i]) * ROW_DELAY, v.getTranslationX(), dx * PULL};
        }
        final float total = DURATION + ROW_DELAY * Math.max(0, order.size() - 1);
        final Interpolator land = new OvershootInterpolator(0.7f);
        anim = ValueAnimator.ofFloat(0f, total);
        anim.setDuration((long) total);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator a) {
                float ms = (Float) a.getAnimatedValue();
                for (int i = 0; i < n; i++) {
                    float[] b = base[i];
                    View v = views[i];
                    float t = Math.max(0f, Math.min(1f, (ms - b[4]) / DURATION));
                    float p = land.getInterpolation(t);
                    float s = 1f + (START_SCALE - 1f) * (1f - Math.min(1f, p));
                    v.setTranslationY(b[0] + b[3] * (1f - p));
                    v.setTranslationX(b[5] + b[6] * (1f - p));
                    v.setScaleX(b[1] * s);
                    v.setScaleY(b[2] * s);
                    v.setAlpha(Math.min(1f, t * DURATION / FADE));
                }
            }
        });
        anim.start();
    }
}
