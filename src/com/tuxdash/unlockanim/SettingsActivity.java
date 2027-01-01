package com.tuxdash.unlockanim;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.*;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public class SettingsActivity extends Activity {
    static final String ACTION = "com.tuxdash.unlockanim.SET_CONFIG";
    static final String PERMISSION = "com.tuxdash.unlockanim.CONFIG";

    private SharedPreferences prefs;
    private Config config;
    private boolean ripple;
    private int delay;
    private Md md;
    private PreviewView preview;
    private LinearLayout panel;
    private TextView source;
    private LinearLayout options;
    private Snapshot cached;
    private boolean useHome, useWallpaper;
    private static final int EXPORT = 1, IMPORT = 2, HISTORY = 50;
    private final ArrayList<String[]> history = new ArrayList<String[]>();
    private String[] current;
    private TextView undo;
    private final long token = new java.util.Random().nextLong();
    private final BroadcastReceiver snapshots = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (i.getLongExtra("token", 0) != token) return;
            Snapshot s = Snapshot.from(i);
            if (s == null) return;
            s.save(SettingsActivity.this);
            cached = s;
            previewOptions();
        }
    };

    private interface Setter { void set(int value); }
    private interface Label { String of(int value); }
    private interface Flip { void set(boolean on); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("ui", MODE_PRIVATE);
        md = new Md(this);
        // settings from 3.1 only had a style number
        String saved = prefs.getString("cfg", null);
        config = Config.decode(saved);
        if (saved == null) config.style = prefs.getInt("style", 0);
        delay = prefs.getInt("delay", 150);
        ripple = !prefs.getBoolean("hide_ripple", true);

        getWindow().setStatusBarColor(md.surface);
        getWindow().setNavigationBarColor(md.surface);
        // dark system bar icons on the light theme
        if (!md.dark) getWindow().getDecorView().setSystemUiVisibility(0x2000 | 0x10);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(md.surface);
        root.setFitsSystemWindows(true);

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(md.px(24), md.px(12), md.px(16), md.px(4));
        bar.addView(text("Unlock Anim", 22, md.onSurface), new LinearLayout.LayoutParams(0, -2, 1f));
        undo = text(tr("↶ Отменить", "↶ Undo"), 14, md.onSecondary);
        undo.setTypeface(Md.medium());
        undo.setGravity(Gravity.CENTER);
        undo.setPadding(md.px(16), md.px(8), md.px(16), md.px(8));
        undo.setBackground(md.pressable(md.secondary, 20, md.onSecondary));
        undo.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { undo(); }
        });
        bar.addView(undo);
        root.addView(bar);

        // the preview stays on screen while the controls scroll under it
        preview = new PreviewView(this);
        preview.colors(md.container, md.outline);
        int height = (int) (getResources().getDisplayMetrics().heightPixels * 0.32f);
        root.addView(preview, new LinearLayout.LayoutParams(-1, height));

        useHome = prefs.getBoolean("preview_home", true);
        useWallpaper = prefs.getBoolean("preview_wallpaper", false);
        cached = Snapshot.load(this);
        options = new LinearLayout(this);
        options.setGravity(Gravity.CENTER);
        options.setPadding(md.px(16), md.px(4), md.px(16), 0);
        root.addView(options);
        source = text("", 12, md.variant);
        source.setGravity(Gravity.CENTER);
        source.setPadding(md.px(16), md.px(2), md.px(16), 0);
        root.addView(source);
        previewOptions();
        if (useWallpaper) loadWallpaper();

        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(md.px(16), 0, md.px(16), md.px(24));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(panel);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        // the history survives a theme change or rotation
        if (b != null) {
            for (int i = 0; b.getStringArray("undo" + i) != null; i++) history.add(b.getStringArray("undo" + i));
        }
        current = state();
        updateUndo();
        build();
        preview.show(config);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        for (int i = 0; i < history.size(); i++) out.putStringArray("undo" + i, history.get(i));
    }

    // everything undo can bring back
    private String[] state() {
        return new String[] {config.encode(), String.valueOf(delay), String.valueOf(ripple),
                prefs.getString("presets", "[]")};
    }

    // called after every finished change
    private void record() {
        String[] now = state();
        if (Arrays.equals(now, current)) return;
        history.add(current);
        if (history.size() > HISTORY) history.remove(0);
        current = now;
        updateUndo();
    }

    private void updateUndo() {
        undo.setEnabled(!history.isEmpty());
        undo.setAlpha(history.isEmpty() ? 0.4f : 1f);
    }

    private void undo() {
        if (history.isEmpty()) return;
        String[] old = history.remove(history.size() - 1);
        config = Config.decode(old[0]);
        delay = Integer.parseInt(old[1]);
        ripple = Boolean.parseBoolean(old[2]);
        prefs.edit().putString("presets", old[3]).apply();
        current = old;
        updateUndo();
        rebuild();
        preview.show(config);
        send();
    }

    private void previewOptions() {
        options.removeAllViews();
        option(tr("Мой стол", "My screen"), useHome, new View.OnClickListener() {
            public void onClick(View v) { setSource(true); }
        });
        option(tr("Заглушка", "Placeholder"), !useHome, new View.OnClickListener() {
            public void onClick(View v) { setSource(false); }
        });
        option(tr("Обои", "Wallpaper"), useWallpaper, new View.OnClickListener() {
            public void onClick(View v) { toggleWallpaper(); }
        });
        preview.home(useHome ? cached : null);
        boolean missing = useHome && cached == null;
        source.setText(tr("Перезапусти лаунчер, нажми «Домой» и вернись",
                "Restart the launcher, go Home and come back"));
        source.setVisibility(missing ? View.VISIBLE : View.GONE);
    }

    private void option(String name, boolean on, View.OnClickListener l) {
        TextView t = text((on ? "✓ " : "") + name, 13, on ? md.onSecondary : md.variant);
        t.setTypeface(Md.medium());
        t.setPadding(md.px(14), md.px(7), md.px(14), md.px(7));
        GradientDrawable body = md.shape(on ? md.secondary : 0, 8);
        if (!on) body.setStroke(md.px(1), md.outline);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf((md.onSurface & 0xFFFFFF) | 0x33000000),
                body, md.shape(-1, 8)));
        t.setSelected(on);
        t.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.leftMargin = p.rightMargin = md.px(4);
        options.addView(t, p);
    }

    private void setSource(boolean home) {
        useHome = home;
        prefs.edit().putBoolean("preview_home", home).apply();
        previewOptions();
    }

    private void toggleWallpaper() {
        useWallpaper = !useWallpaper;
        prefs.edit().putBoolean("preview_wallpaper", useWallpaper).apply();
        if (useWallpaper) loadWallpaper();
        else preview.wallpaper(null);
        previewOptions();
    }

    // apps can't read the wallpaper on current Android, so ask root for the system's copy
    private void loadWallpaper() {
        new Thread(new Runnable() {
            public void run() {
                Bitmap found = null;
                try {
                    int user = android.os.Process.myUid() / 100000;
                    java.lang.Process su = new ProcessBuilder("su", "-c",
                            "cat /data/system/users/" + user + "/wallpaper").start();
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    InputStream in = su.getInputStream();
                    byte[] buffer = new byte[65536];
                    for (int n; (n = in.read(buffer)) > 0; ) bytes.write(buffer, 0, n);
                    su.waitFor();
                    byte[] data = bytes.toByteArray();
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(data, 0, data.length, o);
                    o.inSampleSize = 1;
                    while (o.outHeight / o.inSampleSize > 1600) o.inSampleSize *= 2;
                    o.inJustDecodeBounds = false;
                    found = BitmapFactory.decodeByteArray(data, 0, data.length, o);
                } catch (Exception e) {
                    android.util.Log.w("UnlockAnim", "wallpaper not read", e);
                }
                final Bitmap result = found;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (!useWallpaper) return;
                        if (result != null) preview.wallpaper(result);
                        else Toast.makeText(SettingsActivity.this, tr("Не вышло взять обои: нужен рут, живые обои не поддерживаются",
                                "Can't read the wallpaper: needs root, live wallpapers aren't supported"),
                                Toast.LENGTH_LONG).show();
                    }
                });
            }
        }).start();
    }

    @Override protected void onResume() {
        super.onResume();
        try {
            // 2 = RECEIVER_EXPORTED, the reply comes from the launcher; the token guards it
            IntentFilter filter = new IntentFilter(Snapshot.REPLY);
            if (Build.VERSION.SDK_INT >= 26) {
                Context.class.getMethod("registerReceiver", BroadcastReceiver.class, IntentFilter.class, int.class)
                        .invoke(this, snapshots, filter, 2);
            }
        } catch (Exception e) {
            android.util.Log.w("UnlockAnim", "no snapshot receiver", e);
        }
        sendBroadcast(new Intent(Snapshot.REQUEST).setPackage("com.android.launcher3").putExtra("token", token));
    }

    @Override protected void onPause() {
        super.onPause();
        try {
            unregisterReceiver(snapshots);
        } catch (IllegalArgumentException e) {
            // was never registered
        }
    }

    // removing views while one of them is still handling a touch re-enters and corrupts the list
    private final Runnable rebuilder = new Runnable() {
        public void run() { build(); }
    };

    private void rebuild() {
        panel.removeCallbacks(rebuilder);
        panel.post(rebuilder);
    }

    private void build() {
        panel.removeAllViews();
        LinearLayout card = card(tr("Стиль", "Style"));
        segmented(card, new String[] {tr("Фирменная", "Signature"), "Pixel", "iOS", tr("Своя", "Custom")},
                config.style, new Setter() {
            public void set(int v) { config.style = v; }
        });
        slider(card, tr("Скорость", "Speed"), 25, 300, config.speed, new Label() {
            public String of(int v) { return String.format("×%.2f", v / 100f); }
        }, new Setter() {
            public void set(int v) { config.speed = v; }
        });

        if (config.style == Config.CUSTOM) buildCustom();

        card = card(tr("Система", "System"));
        slider(card, tr("Задержка старта", "Start delay"), 0, 500, delay, unit(tr(" мс", " ms")),
                new Setter() {
            public void set(int v) { delay = v; }
        });
        toggle(card, tr("Волна от отпечатка", "Fingerprint ripple"), ripple, new Flip() {
            public void set(boolean on) { ripple = on; send(); }
        });
        button(card, tr("Перезапустить лаунчер и SystemUI", "Restart launcher and SystemUI"), true,
                new View.OnClickListener() {
            public void onClick(View v) { confirmRestart(); }
        });
    }

    private void buildCustom() {
        buildPresets();
        LinearLayout card = card(tr("Откуда летят иконки", "Where icons start"));
        slider(card, tr("Разлёт от центра", "Distance from centre"), 0, 300, config.spread,
                unit("%"), new Setter() {
            public void set(int v) { config.spread = v; }
        });
        slider(card, tr("Сдвиг по горизонтали", "Horizontal shift"), -100, 100, config.shiftX,
                unit("%"), new Setter() {
            public void set(int v) { config.shiftX = v; }
        });
        slider(card, tr("Сдвиг по вертикали", "Vertical shift"), -100, 100, config.shiftY,
                unit("%"), new Setter() {
            public void set(int v) { config.shiftY = v; }
        });
        slider(card, tr("Начальный размер", "Start size"), 0, 300, config.scale, unit("%"),
                new Setter() {
            public void set(int v) { config.scale = v; }
        });
        slider(card, tr("Поворот", "Rotation"), -360, 360, config.rotate, unit("°"), new Setter() {
            public void set(int v) { config.rotate = v; }
        });
        toggle(card, tr("Док выезжает снизу", "Dock rises from below"), config.dock == 1, new Flip() {
            public void set(boolean on) { config.dock = on ? 1 : 0; changed(); }
        });

        card = card(tr("Движение", "Movement"));
        caption(card, tr("Кривая", "Curve"));
        chips(card, new String[] {tr("Плавная", "Smooth"), tr("С перелётом", "Overshoot"),
                tr("Пружина", "Spring"), tr("Мячик", "Bounce"), tr("Линейная", "Linear"), tr("Своя", "Custom")},
                config.easing, new Setter() {
            public void set(int v) { config.easing = v; }
        });
        if (config.easing == 5) buildCurve(card);
        caption(card, tr("Порядок", "Order"));
        chips(card, new String[] {tr("Все разом", "Together"), tr("Сверху", "From top"),
                tr("Снизу", "From bottom"), tr("Из центра", "From centre"),
                tr("С краёв", "From edges"), tr("Слева", "From left"), tr("Случайно", "Random")},
                config.order, new Setter() {
            public void set(int v) { config.order = v; }
        });
        slider(card, tr("Волна (разброс старта)", "Wave (start spread)"), 0, 800, config.wave,
                unit(tr(" мс", " ms")), new Setter() {
            public void set(int v) { config.wave = v; }
        });
        slider(card, tr("Длительность", "Duration"), 100, 1500, config.duration,
                unit(tr(" мс", " ms")), new Setter() {
            public void set(int v) { config.duration = v; }
        });
        slider(card, tr("Проявление", "Fade in"), 25, 600, config.fade, unit(tr(" мс", " ms")),
                new Setter() {
            public void set(int v) { config.fade = v; }
        });
        button(card, tr("Сбросить свою анимацию", "Reset custom animation"), false,
                new View.OnClickListener() {
            public void onClick(View v) {
                int speed = config.speed;
                config = new Config();
                config.style = Config.CUSTOM;
                config.speed = speed;
                rebuild();
                changed();
            }
        });
    }

    private void buildCurve(LinearLayout card) {
        caption(card, tr("Тяни точки или настрой ниже", "Drag the handles or fine tune below"));
        final Md.Slider[] bars = new Md.Slider[4];
        final TextView[] numbers = new TextView[4];
        final CurveView curve = new CurveView(this, md, config, new CurveView.Listener() {
            public void changed(boolean finished) {
                // update the sliders in place, no rebuild while the finger is on the curve
                int[] v = {config.x1, config.y1, config.x2, config.y2};
                for (int i = 0; i < 4; i++) {
                    bars[i].setValue(v[i]);
                    numbers[i].setText(v[i] + "%");
                }
                preview.show(config);
                if (finished) send();
            }
        });
        curve.setBackground(md.shape(md.highest, 16));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, md.px(220));
        p.topMargin = md.px(8);
        card.addView(curve, p);
        String[] names = {"X1", "Y1", "X2", "Y2"};
        int[] values = {config.x1, config.y1, config.x2, config.y2};
        for (int i = 0; i < 4; i++) {
            final int id = i;
            boolean isX = i % 2 == 0;
            bars[i] = slider(card, names[i], isX ? 0 : CurveView.LOW, isX ? 100 : CurveView.HIGH,
                    values[i], unit("%"), new Setter() {
                public void set(int v) {
                    if (id == 0) config.x1 = v;
                    else if (id == 1) config.y1 = v;
                    else if (id == 2) config.x2 = v;
                    else config.y2 = v;
                    curve.invalidate();
                }
            });
            // the value label sits in the header row just above the slider's row
            LinearLayout head = (LinearLayout) card.getChildAt(card.getChildCount() - 2);
            numbers[i] = (TextView) head.getChildAt(1);
        }
    }

    // saved custom animations: [{"name": ..., "cfg": encoded Config}]
    private JSONArray presets() {
        try {
            return new JSONArray(prefs.getString("presets", "[]"));
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    private void buildPresets() {
        final JSONArray list = presets();
        LinearLayout card = card(tr("Пресеты", "Presets"));
        if (list.length() == 0) {
            caption(card, tr("Пока пусто. Настрой анимацию и сохрани её.",
                    "Nothing yet. Tune an animation and save it."));
        } else {
            String[] names = new String[list.length()];
            int selected = -1;
            for (int i = 0; i < names.length; i++) {
                JSONObject o = list.optJSONObject(i);
                names[i] = o.optString("name");
                if (selected < 0 && config.encode().equals(Config.decode(o.optString("cfg")).encode())) selected = i;
            }
            Md.Flow flow = chips(card, names, selected, new Setter() {
                public void set(int v) {
                    config = Config.decode(list.optJSONObject(v).optString("cfg"));
                }
            });
            for (int i = 0; i < names.length; i++) {
                final int id = i;
                flow.getChildAt(i).setOnLongClickListener(new View.OnLongClickListener() {
                    public boolean onLongClick(View v) {
                        presetMenu(id);
                        return true;
                    }
                });
            }
            caption(card, tr("Удерживай пресет, чтобы перезаписать или удалить",
                    "Hold a preset to overwrite or delete it"));
        }
        button(card, tr("Сохранить как пресет", "Save as preset"), false, new View.OnClickListener() {
            public void onClick(View v) { askName(); }
        });
        LinearLayout row = new LinearLayout(this);
        row.addView(half(tr("Экспорт", "Export"), new View.OnClickListener() {
            public void onClick(View v) { exportPresets(); }
        }), new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0, -2, 1f);
        right.leftMargin = md.px(8);
        row.addView(half(tr("Импорт", "Import"), new View.OnClickListener() {
            public void onClick(View v) { importPresets(); }
        }), right);
        card.addView(row, below(8));
    }

    private TextView half(String name, View.OnClickListener l) {
        TextView t = text(name, 14, md.primary);
        t.setTypeface(Md.medium());
        t.setGravity(Gravity.CENTER);
        t.setPadding(md.px(12), md.px(10), md.px(12), md.px(10));
        GradientDrawable body = md.shape(0, 24);
        body.setStroke(md.px(1), md.outline);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf((md.primary & 0xFFFFFF) | 0x33000000),
                body, md.shape(-1, 24)));
        t.setOnClickListener(l);
        return t;
    }

    // the system file picker, so no storage permission is needed
    private void exportPresets() {
        if (presets().length() == 0) {
            toast(tr("Нечего экспортировать", "Nothing to export"));
            return;
        }
        pick(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json")
                .putExtra(Intent.EXTRA_TITLE, "unlockanim-presets.json"), EXPORT);
    }

    private void importPresets() {
        pick(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"), IMPORT);
    }

    private void pick(Intent i, int request) {
        try {
            startActivityForResult(i.addCategory(Intent.CATEGORY_OPENABLE), request);
        } catch (ActivityNotFoundException e) {
            toast(tr("Нет приложения для выбора файлов", "No file picker found"));
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        try {
            if (request == EXPORT) {
                String json = new JSONObject().put("app", "UnlockAnim").put("presets", presets()).toString(2);
                try (OutputStream out = getContentResolver().openOutputStream(data.getData(), "wt")) {
                    out.write(json.getBytes("UTF-8"));
                }
                toast(tr("Пресеты сохранены", "Presets exported"));
            } else if (request == IMPORT) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                try (InputStream in = getContentResolver().openInputStream(data.getData())) {
                    byte[] buffer = new byte[8192];
                    for (int n; (n = in.read(buffer)) > 0; ) {
                        bytes.write(buffer, 0, n);
                        if (bytes.size() > 1 << 20) throw new IOException("file too big");
                    }
                }
                merge(new JSONObject(bytes.toString("UTF-8")).getJSONArray("presets"));
            }
        } catch (Exception e) {
            android.util.Log.w("UnlockAnim", "presets file failed", e);
            toast(request == EXPORT ? tr("Не удалось сохранить файл", "Couldn't save the file")
                    : tr("Это не файл пресетов UnlockAnim", "Not an UnlockAnim presets file"));
        }
    }

    // imported presets replace ones with the same name, the rest are added
    private void merge(JSONArray incoming) throws JSONException {
        JSONArray list = presets();
        int count = 0;
        for (int k = 0; k < incoming.length() && list.length() < 100; k++) {
            JSONObject o = incoming.optJSONObject(k);
            if (o == null) continue;
            String name = o.optString("name").trim(), cfg = o.optString("cfg");
            if (name.length() == 0 || cfg.length() == 0) continue;
            if (name.length() > 32) name = name.substring(0, 32);
            int at = list.length();
            for (int i = 0; i < list.length(); i++) {
                if (name.equals(list.optJSONObject(i).optString("name"))) at = i;
            }
            Config c = Config.decode(cfg);
            c.style = Config.CUSTOM;
            list.put(at, new JSONObject().put("name", name).put("cfg", c.encode()));
            count++;
        }
        store(list);
        toast(tr("Импортировано: ", "Imported: ") + count);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void askName() {
        final EditText input = new EditText(this);
        input.setSingleLine();
        input.setHint(tr("Название", "Name"));
        input.setFilters(new InputFilter[] {new InputFilter.LengthFilter(32)});
        new AlertDialog.Builder(this)
                .setTitle(tr("Новый пресет", "New preset"))
                .setView(input)
                .setNegativeButton(tr("Отмена", "Cancel"), null)
                .setPositiveButton(tr("Сохранить", "Save"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        String name = input.getText().toString().trim();
                        if (name.length() == 0) name = tr("Пресет ", "Preset ") + (presets().length() + 1);
                        save(name);
                    }
                }).show();
    }

    // the same name replaces the old preset
    private void save(String name) {
        JSONArray list = presets();
        int at = list.length();
        for (int i = 0; i < list.length(); i++) {
            if (name.equals(list.optJSONObject(i).optString("name"))) at = i;
        }
        try {
            list.put(at, new JSONObject().put("name", name).put("cfg", config.encode()));
        } catch (JSONException e) {
            return;
        }
        store(list);
    }

    private void presetMenu(final int id) {
        final String name = presets().optJSONObject(id).optString("name");
        new AlertDialog.Builder(this)
                .setTitle(name)
                .setItems(new String[] {tr("Перезаписать текущей", "Overwrite with current"),
                        tr("Удалить", "Delete")}, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            save(name);
                        } else {
                            JSONArray list = presets();
                            list.remove(id);
                            store(list);
                        }
                    }
                }).show();
    }

    private void store(JSONArray list) {
        prefs.edit().putString("presets", list.toString()).apply();
        record();
        rebuild();
    }

    private void changed() {
        preview.show(config);
        send();
    }

    private LinearLayout card(String title) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(md.px(16), md.px(16), md.px(16), md.px(16));
        c.setBackground(md.shape(md.container, 24));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = md.px(12);
        panel.addView(c, p);
        TextView t = text(title, 16, md.primary);
        t.setTypeface(Md.medium());
        c.addView(t);
        return c;
    }

    private void caption(LinearLayout card, String s) {
        TextView t = text(s, 14, md.variant);
        t.setPadding(0, md.px(16), 0, 0);
        card.addView(t);
    }

    private LinearLayout.LayoutParams below(int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = md.px(top);
        return p;
    }

    private TextView pill(String s, boolean selected, final int id, final Setter setter) {
        int content = selected ? md.onSecondary : md.variant;
        TextView t = text(s, 14, content);
        t.setTypeface(Md.medium());
        t.setGravity(Gravity.CENTER);
        t.setSelected(selected);
        t.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                setter.set(id);
                rebuild();
                changed();
            }
        });
        return t;
    }

    // M3 segmented button: one outlined container, the chosen segment is tonal
    private void segmented(LinearLayout card, String[] names, int selected, Setter setter) {
        LinearLayout row = new LinearLayout(this);
        GradientDrawable border = md.shape(0, 22);
        border.setStroke(md.px(1), md.outline);
        row.setBackground(border);
        row.setPadding(md.px(2), md.px(2), md.px(2), md.px(2));
        for (int i = 0; i < names.length; i++) {
            TextView t = pill(names[i], i == selected, i, setter);
            t.setTextSize(13f);
            t.setSingleLine();
            t.setBackground(md.pressable(i == selected ? md.secondary : 0, 20, md.onSurface));
            row.addView(t, new LinearLayout.LayoutParams(0, md.px(40), i == 0 ? 1.35f : 1f));
        }
        card.addView(row, below(12));
    }

    // M3 filter chips
    private Md.Flow chips(LinearLayout card, String[] names, int selected, Setter setter) {
        Md.Flow flow = md.new Flow();
        for (int i = 0; i < names.length; i++) {
            boolean on = i == selected;
            TextView t = pill((on ? "✓ " : "") + names[i], on, i, setter);
            t.setPadding(md.px(16), md.px(8), md.px(16), md.px(8));
            GradientDrawable body = md.shape(on ? md.secondary : 0, 8);
            if (!on) body.setStroke(md.px(1), md.outline);
            t.setBackground(new RippleDrawable(ColorStateList.valueOf((md.onSurface & 0xFFFFFF) | 0x33000000),
                    body, md.shape(-1, 8)));
            flow.addView(t);
        }
        card.addView(flow, below(8));
        return flow;
    }

    private Md.Slider slider(LinearLayout card, String name, int min, int max, int value,
            final Label label, final Setter setter) {
        LinearLayout head = new LinearLayout(this);
        head.addView(text(name, 14, md.onSurface), new LinearLayout.LayoutParams(0, -2, 1f));
        final TextView number = text(label.of(value), 14, md.primary);
        number.setTypeface(Md.medium());
        head.addView(number);
        card.addView(head, below(16));

        final Md.Slider bar = md.new Slider(min, max, value);
        bar.listener = new Md.Change() {
            public void changed(int v, boolean finished) {
                number.setText(label.of(v));
                setter.set(v);
                preview.show(config);
                if (finished) send();
            }
        };
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(stepper("−", -1, bar), new LinearLayout.LayoutParams(md.px(40), md.px(40)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, md.px(44), 1f);
        p.leftMargin = p.rightMargin = md.px(8);
        row.addView(bar, p);
        row.addView(stepper("+", 1, bar), new LinearLayout.LayoutParams(md.px(40), md.px(40)));
        card.addView(row, below(6));
        return bar;
    }

    // tonal icon button: a tap moves by exactly 1, holding repeats and speeds up
    private TextView stepper(String sign, final int direction, final Md.Slider bar) {
        final TextView t = text(sign, 22, md.onSecondary);
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(false);
        t.setBackground(md.pressable(md.secondary, 20, md.onSecondary));
        t.setContentDescription(direction > 0 ? tr("Больше", "Increase") : tr("Меньше", "Decrease"));
        final Runnable repeat = new Runnable() {
            private int count;
            public void run() {
                if (!t.isPressed()) {
                    count = 0;
                    return;
                }
                bar.setValue(bar.value() + direction * (++count > 20 ? 5 : 1));
                bar.listener.changed(bar.value(), false);
                t.postDelayed(this, 70);
            }
        };
        final boolean[] held = {false};
        t.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                bar.setValue(bar.value() + direction);
                bar.listener.changed(bar.value(), true);
            }
        });
        t.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                held[0] = true;
                t.removeCallbacks(repeat);
                t.post(repeat);
                return true;
            }
        });
        // save once the finger is lifted after a long press
        t.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent e) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) held[0] = false;
                if ((a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) && held[0]) send();
                return false;
            }
        });
        return t;
    }

    private void toggle(LinearLayout card, String name, boolean on, final Flip flip) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(text(name, 16, md.onSurface), new LinearLayout.LayoutParams(0, -2, 1f));
        final Md.Toggle s = md.new Toggle(on);
        row.addView(s, new LinearLayout.LayoutParams(md.px(52), md.px(32)));
        row.setMinimumHeight(md.px(48));
        row.setContentDescription(name);
        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                s.on = !s.on;
                s.invalidate();
                flip.set(s.on);
            }
        });
        card.addView(row, below(12));
    }

    private void button(LinearLayout card, String name, boolean filled, View.OnClickListener l) {
        int content = filled ? md.onPrimary : md.onSecondary;
        TextView t = text(name, 14, content);
        t.setTypeface(Md.medium());
        t.setGravity(Gravity.CENTER);
        t.setPadding(md.px(24), md.px(12), md.px(24), md.px(12));
        t.setBackground(md.pressable(filled ? md.primary : md.secondary, 24, content));
        t.setOnClickListener(l);
        card.addView(t, below(16));
    }

    private TextView text(String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private static Label unit(final String suffix) {
        return new Label() {
            public String of(int v) { return v + suffix; }
        };
    }

    private String tr(String ru, String en) {
        String lang = getResources().getConfiguration().locale.getLanguage();
        return "ru".equals(lang) ? ru : en;
    }

    private void send() {
        record();
        String cfg = config.encode();
        prefs.edit().putBoolean("hide_ripple", !ripple).putInt("delay", delay).putString("cfg", cfg).apply();
        sendBroadcast(new Intent(ACTION).setPackage("com.android.systemui")
                .putExtra("hide_ripple", !ripple).putExtra("delay", delay).putExtra("cfg", cfg));
    }

    private void confirmRestart() {
        new AlertDialog.Builder(this)
                .setMessage(tr("Перезапустить лаунчер и SystemUI? Экран мигнёт.",
                        "Restart launcher and SystemUI? The screen will blink."))
                .setNegativeButton(tr("Отмена", "Cancel"), null)
                .setPositiveButton(tr("Да", "Yes"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { restart(); }
                }).show();
    }

    private void restart() {
        new Thread(new Runnable() {
            public void run() {
                boolean ok = false;
                try {
                    ok = new ProcessBuilder("su", "-c",
                            "am force-stop com.android.launcher3; killall com.android.systemui")
                            .start().waitFor() == 0;
                } catch (Exception e) {
                    // no su for this app
                }
                if (!ok) runOnUiThread(new Runnable() {
                    public void run() {
                        Toast.makeText(SettingsActivity.this, tr("Не вышло: выдай рут в APatch", "Failed: grant root in APatch"),
                                Toast.LENGTH_LONG).show();
                    }
                });
            }
        }).start();
    }
}
