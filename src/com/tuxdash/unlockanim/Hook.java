package com.tuxdash.unlockanim;

import android.view.Choreographer;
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
import de.robv.android.xposed.*;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import java.util.ArrayList;
import java.util.List;

public class Hook implements IXposedHookLoadPackage {
    static final long HIDE_DELAY = 1200;
    private static final float MAX_STEP = 25f; // ms of animation per screen frame at most
    private Runnable finish; // jumps the running animation to its end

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
        XposedBridge.log("UnlockAnim 1.1 loaded");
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
                        c.sendBroadcast(new Intent(GOING).setPackage("com.android.launcher3").putExtra("delay", delayMs).putExtra("cfg", cfg)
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
    static volatile String cfg; // encoded Config; SystemUI and the launcher each keep a copy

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
                    cfg = prefs.getString("cfg", "style=" + prefs.getInt("style", 0));
                    BroadcastReceiver r = new BroadcastReceiver() {
                        @Override public void onReceive(Context c, Intent i) {
                            hideRipple = i.getBooleanExtra("hide_ripple", true);
                            delayMs = i.getIntExtra("delay", 150);
                            cfg = i.getStringExtra("cfg");
                            prefs.edit().putBoolean("hide_ripple", hideRipple).putInt("delay", delayMs).putString("cfg", cfg).apply();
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
            SharedPreferences sp = app.getSharedPreferences("unlockanim", Context.MODE_PRIVATE);
            cfg = sp.getString("cfg", "style=" + sp.getInt("style", 0));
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
        // the settings screen asks for the real desktop to draw its preview
        BroadcastReceiver snapshot = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                if (launcher == null) return;
                try {
                    View decor = launcher.getWindow().getDecorView();
                    List<View> views = new ArrayList<View>();
                    collect(decor, decor.getWidth(), decor.getHeight(), views);
                    if (views.isEmpty()) return;
                    c.sendBroadcast(Snapshot.capture(decor, views).putExtra("token", i.getLongExtra("token", 0)));
                } catch (Throwable t) {
                    XposedBridge.log("UnlockAnim snapshot failed: " + t);
                }
            }
        };
        try {
            Context.class.getMethod("registerReceiver", BroadcastReceiver.class, IntentFilter.class,
                    String.class, Handler.class, int.class)
                    .invoke(app, snapshot, new IntentFilter(Snapshot.REQUEST),
                            SettingsActivity.PERMISSION, null, 2);
        } catch (Exception e) {
            XposedBridge.log("UnlockAnim snapshot receiver failed: " + e);
        }
        BroadcastReceiver early = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                int d = i.getIntExtra("delay", 150);
                cfg = i.getStringExtra("cfg");
                c.getSharedPreferences("unlockanim", Context.MODE_PRIVATE).edit().putString("cfg", cfg).apply();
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
        if (finish != null) finish.run();
        hidden.clear();
        View decor = launcher.getWindow().getDecorView();
        collect(decor, decor.getWidth(), decor.getHeight(), hidden);
        for (View v : hidden) { v.animate().cancel(); v.setAlpha(0f); }
        prepared = true;
        XposedBridge.log("UnlockAnim prepare, views=" + hidden.size());
    }

    // let icons be drawn outside their grid while they fly in
    private static void unclip(View v) {
        for (ViewParent p = v.getParent(); p instanceof ViewGroup; p = p.getParent()) {
            ((ViewGroup) p).setClipChildren(false);
            ((ViewGroup) p).setClipToPadding(false);
        }
    }

    private void collect(View v, int w, int h, List<View> out) {
        if (!(v instanceof ViewGroup)) return;
        ViewGroup g = (ViewGroup) v;
        boolean cells = g.getClass().getName().endsWith("ShortcutAndWidgetContainer");
        // neighbour desktop pages are laid out too, just beyond the screen edge: leave them alone
        if (cells && w > 0 && h > 0) {
            float[] r = Snapshot.rect(g, g.getRootView());
            float x = r[0] + r[2] / 2, y = r[1] + r[3] / 2;
            if (x < 0 || x > w || y < 0 || y > h) return;
        }
        for (int i = 0; i < g.getChildCount(); i++) {
            if (cells) out.add(g.getChildAt(i));
            else collect(g.getChildAt(i), w, h, out);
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
        View decor = launcher.getWindow().getDecorView();
        final int n = hidden.size();
        final View[] views = hidden.toArray(new View[n]);
        final float[][] base = new float[n][];
        float[][] centres = new float[n][];
        for (int i = 0; i < n; i++) {
            View v = views[i];
            float[] r = Snapshot.rect(v, decor);
            centres[i] = new float[] {r[0] + r[2] / 2, r[1] + r[3] / 2};
            base[i] = new float[] {v.getTranslationX(), v.getTranslationY(), v.getScaleX(),
                    v.getScaleY(), v.getRotation()};
            unclip(v);
        }
        final Motion motion = new Motion(Config.decode(cfg), decor.getWidth(), decor.getHeight(), centres);
        final Motion.Frame f = new Motion.Frame();
        final float total = motion.duration();
        final int[] layers = new int[n];
        for (int i = 0; i < n; i++) {
            // draw each icon once into a GPU layer, then only move and fade that texture
            layers[i] = views[i].getLayerType();
            views[i].setLayerType(View.LAYER_TYPE_HARDWARE, null);
            views[i].buildLayer();
        }
        final Runnable draw = new Runnable() {
            float elapsed;
            long last;
            final Choreographer.FrameCallback tick = new Choreographer.FrameCallback() {
                public void doFrame(long nanos) {
                    // a dropped frame slows the animation a little instead of skipping part of it
                    if (last != 0) elapsed += Math.min(MAX_STEP, (nanos - last) / 1000000f);
                    last = nanos;
                    apply(elapsed);
                    if (elapsed < total) Choreographer.getInstance().postFrameCallback(this);
                    else end();
                }
            };

            private void apply(float ms) {
                for (int i = 0; i < n; i++) {
                    motion.frame(i, ms, f);
                    float[] b = base[i];
                    View v = views[i];
                    v.setTranslationX(b[0] + f.x);
                    v.setTranslationY(b[1] + f.y);
                    v.setScaleX(b[2] * f.scale);
                    v.setScaleY(b[3] * f.scale);
                    v.setRotation(b[4] + f.rotation);
                    v.setAlpha(f.alpha);
                }
            }

            private void end() {
                Choreographer.getInstance().removeFrameCallback(tick);
                apply(total);
                for (int i = 0; i < n; i++) views[i].setLayerType(layers[i], null);
                finish = null;
            }

            // first call starts, a second one cuts the animation short
            private boolean started;

            public void run() {
                if (started) {
                    end();
                    return;
                }
                started = true;
                apply(0);
                Choreographer.getInstance().postFrameCallback(tick);
            }
        };
        finish = draw;
        draw.run();
    }
}
