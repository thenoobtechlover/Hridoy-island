package com.example.cc;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.*;

public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(48, 120, 48, 48);
        add(box, "১. Overlay অনুমতি দিন", () -> ask(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
        add(box, "২. Brightness অনুমতি দিন", () -> ask(Settings.ACTION_MANAGE_WRITE_SETTINGS));
        add(box, "৩. Island অনুমতি দিন", () ->
                startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        add(box, "৪. Control Center চালু করুন", () -> {
            if (Settings.canDrawOverlays(this)) {
                startForegroundService(new Intent(this, PanelService.class));
            } else {
                Toast.makeText(this, "আগে Overlay অনুমতি দিন", Toast.LENGTH_SHORT).show();
            }
        });
        add(box, "Control Center বন্ধ করুন",
                () -> stopService(new Intent(this, PanelService.class)));
        slider(box, "Island চওড়া", "w", 60, 260, 110);
        slider(box, "Island উচ্চতা", "h", 20, 50, 30);
        slider(box, "বামে / ডানে", "x", -180, 180, 0);
        slider(box, "উপরে / নিচে", "y", 0, 120, 8);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        setContentView(scroll);
    }

    private void slider(LinearLayout box, String label, String key,
                        int min, int max, int start) {
        SharedPreferences prefs = getSharedPreferences("island", MODE_PRIVATE);
        TextView t = new TextView(this);
        t.setText(label);
        t.setPadding(0, 32, 0, 0);
        box.addView(t);
        SeekBar s = new SeekBar(this);
        s.setMax(max - min);
        s.setProgress(prefs.getInt(key, start) - min);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int v, boolean user) {
                if (user) prefs.edit().putInt(key, v + min).apply();
            }
            public void onStartTrackingTouch(SeekBar bar) { }
            public void onStopTrackingTouch(SeekBar bar) { }
        });
        box.addView(s);
    }

    private void add(LinearLayout box, String text, Runnable action) {
        Button button = new Button(this);
        button.setText(text);
        button.setOnClickListener(v -> action.run());
        box.addView(button);
    }

    private void ask(String action) {
        startActivity(new Intent(action, Uri.parse("package:" + getPackageName())));
    }
}
