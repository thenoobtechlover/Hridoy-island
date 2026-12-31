package com.example.cc;

import android.app.Notification;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.*;
import android.provider.Settings;
import android.service.notification.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.TextView;

public class IslandService extends NotificationListenerService {
    private WindowManager wm;
    private TextView island;
    private AudioManager audio;
    private SharedPreferences prefs;
    private String music = "";
    private boolean expanded;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable collapse = () -> { expanded = false; layout(); };
    private final SharedPreferences.OnSharedPreferenceChangeListener changed =
            (p, key) -> layout();

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_POWER_CONNECTED.equals(i.getAction())) {
                BatteryManager b = (BatteryManager) getSystemService(BATTERY_SERVICE);
                show("⚡ চার্জিং " + b.getIntProperty(
                        BatteryManager.BATTERY_PROPERTY_CAPACITY) + "%");
            } else if (!isInitialStickyBroadcast()) {
                int mode = audio.getRingerMode();
                show(mode == AudioManager.RINGER_MODE_SILENT ? "🔕 সাইলেন্ট"
                        : mode == AudioManager.RINGER_MODE_VIBRATE ? "📳 ভাইব্রেট"
                        : "🔔 রিং");
            }
        }
    };

    @Override
    public void onListenerConnected() {
        if (island != null || !Settings.canDrawOverlays(this)) return;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        prefs = getSharedPreferences("island", MODE_PRIVATE);

        island = new TextView(this);
        island.setTextColor(Color.WHITE);
        island.setTextSize(13);
        island.setGravity(Gravity.CENTER);
        island.setSingleLine(true);
        island.setEllipsize(TextUtils.TruncateAt.END);
        island.setPadding(dp(14), 0, dp(14), 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.BLACK);
        bg.setCornerRadius(dp(40));
        island.setBackground(bg);
        island.setOnTouchListener(new View.OnTouchListener() {
            float x, y;
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    x = e.getRawX(); y = e.getRawY();
                } else if (e.getAction() == MotionEvent.ACTION_UP) {
                    float dx = e.getRawX() - x, dy = e.getRawY() - y;
                    if (Math.abs(dx) > dp(30)) {
                        media(dx > 0 ? KeyEvent.KEYCODE_MEDIA_NEXT
                                : KeyEvent.KEYCODE_MEDIA_PREVIOUS);
                    } else if (dy > dp(20)) {
                        media(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
                    } else {
                        startForegroundService(new Intent(IslandService.this,
                                PanelService.class).setAction("open"));
                    }
                }
                return true;
            }
        });
        wm.addView(island, params());
        prefs.registerOnSharedPreferenceChangeListener(changed);
        IntentFilter f = new IntentFilter(Intent.ACTION_POWER_CONNECTED);
        f.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
        registerReceiver(receiver, f);
        layout();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private WindowManager.LayoutParams params() {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                expanded ? dp(320) : dp(prefs.getInt("w", 110)),
                expanded ? dp(52) : dp(prefs.getInt("h", 30)),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        p.x = dp(prefs.getInt("x", 0));
        p.y = dp(prefs.getInt("y", 8));
        if (Build.VERSION.SDK_INT >= 28) p.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        return p;
    }

    private void layout() {
        if (island == null) return;
        if (!expanded) island.setText(audio.isMusicActive() ? music : "");
        wm.updateViewLayout(island, params());
    }

    private void show(String message) {
        if (island == null) return;
        expanded = true;
        island.setText(message);
        layout();
        island.setScaleX(0.6f);
        island.animate().scaleX(1f).setDuration(250);
        handler.removeCallbacks(collapse);
        handler.postDelayed(collapse, 4000);
    }

    private void media(int code) {
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
        handler.postDelayed(this::layout, 500);
    }

    @Override
    public void onNotificationPosted(StatusBarNotification s) {
        Bundle e = s.getNotification().extras;
        CharSequence title = e.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence text = e.getCharSequence(Notification.EXTRA_TEXT);
        if (title == null || s.getPackageName().equals(getPackageName())) return;
        if (e.containsKey(Notification.EXTRA_MEDIA_SESSION)) {
            String song = "🎵 " + title;
            if (!song.equals(music)) { music = song; show(song); }
        } else if (!s.isOngoing()) {
            show(title + (text == null ? "" : ": " + text));
        }
    }

    @Override
    public void onListenerDisconnected() {
        if (island == null) return;
        handler.removeCallbacksAndMessages(null);
        unregisterReceiver(receiver);
        prefs.unregisterOnSharedPreferenceChangeListener(changed);
        wm.removeView(island);
        island = null;
    }
}
