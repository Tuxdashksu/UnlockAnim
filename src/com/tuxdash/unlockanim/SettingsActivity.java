package com.tuxdash.unlockanim;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.os.Bundle;
import android.view.View;
import android.widget.*;

public class SettingsActivity extends Activity {
    static final String ACTION = "com.tuxdash.unlockanim.SET_CONFIG";
    static final String PERMISSION = "com.tuxdash.unlockanim.CONFIG";

    private SharedPreferences prefs;
    private Switch ripple;
    private SeekBar delay;
    private RadioGroup styles;
    private int pad;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("ui", MODE_PRIVATE);
        pad = (int) (24 * getResources().getDisplayMetrics().density);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        add(root, text(tr("Анимация", "Animation")));
        styles = new RadioGroup(this);
        String[] names = {tr("Фирменная", "Signature"), "Google Pixel", "iOS"};
        for (int i = 0; i < names.length; i++) {
            RadioButton r = new RadioButton(this);
            r.setId(100 + i);
            r.setText(names[i]);
            r.setTextSize(16f);
            styles.addView(r);
        }
        styles.check(100 + prefs.getInt("style", 0));
        add(root, styles);

        final TextView label = text("");
        delay = new SeekBar(this);
        delay.setMax(20); // steps of 25 ms
        delay.setProgress(prefs.getInt("delay", 150) / 25);
        label.setText(delayText(delay.getProgress()));
        add(root, label);
        add(root, delay);

        ripple = new Switch(this);
        ripple.setText(tr("Волна от отпечатка", "Fingerprint ripple"));
        ripple.setTextSize(18f);
        ripple.setChecked(!prefs.getBoolean("hide_ripple", true));
        add(root, ripple);

        Button restart = new Button(this);
        restart.setText(tr("Перезапустить лаунчер и SystemUI", "Restart launcher and SystemUI"));
        restart.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { confirmRestart(); }
        });
        add(root, restart);

        styles.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            public void onCheckedChanged(RadioGroup g, int id) { send(); }
        });
        ripple.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton v, boolean on) { send(); }
        });
        delay.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int value, boolean user) {
                label.setText(delayText(value));
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) { send(); }
        });

        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.addView(root);
        setContentView(scroll);
    }

    private String tr(String ru, String en) {
        String lang = getResources().getConfiguration().locale.getLanguage();
        return "ru".equals(lang) ? ru : en;
    }

    private String delayText(int step) {
        return tr("Задержка старта: ", "Start delay: ") + step * 25 + tr(" мс", " ms");
    }

    private TextView text(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(18f);
        return t;
    }

    private void add(LinearLayout root, View v) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = pad / 2;
        root.addView(v, p);
    }

    private void send() {
        boolean hide = !ripple.isChecked();
        int d = delay.getProgress() * 25;
        int style = styles.getCheckedRadioButtonId() - 100;
        prefs.edit().putBoolean("hide_ripple", hide).putInt("delay", d).putInt("style", style).apply();
        sendBroadcast(new Intent(ACTION).setPackage("com.android.systemui")
                .putExtra("hide_ripple", hide).putExtra("delay", d).putExtra("style", style));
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
