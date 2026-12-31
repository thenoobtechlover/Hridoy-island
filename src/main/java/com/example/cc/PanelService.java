package com.example.cc;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.function.IntConsumer;

public class PanelService extends Service {
    private static final int OFF = 0x33FFFFFF, ON = 0xFF3482FF;
    private WindowManager wm;
    private View panel;
    private CameraManager camera;
    private AudioManager audio;
    private boolean torchOn;
    private TextView torchTile;

    private final CameraManager.TorchCallback torchCallback = new CameraManager.TorchCallback() {
        @Override
        public void onTorchModeChanged(String id, boolean on) {
            if (!id.equals("0")) return;
            torchOn = on;
            if (torchTile != null) paint(torchTile, on);
        }
    };

    @Override
    public IBinder onBind(Intent i) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationChannel ch = new NotificationChannel("cc", "Control Center",
                NotificationManager.IMPORTANCE_MIN);
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
        startForeground(1, new Notification.Builder(this, "cc")
                .setContentTitle("Control Center")
                .setSmallIcon(android.R.drawable.ic_menu_manage).build());
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        camera = (CameraManager) getSystemService(CAMERA_SERVICE);
        camera.registerTorchCallback(torchCallback, null);
    }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        if (i != null && "open".equals(i.getAction())
                && Settings.canDrawOverlays(this)) open();
        else stopSelf();
        return START_NOT_STICKY;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable round(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(28));
        return d;
    }

    private void paint(View v, boolean on) {
        v.setBackground(round(on ? ON : OFF));
    }

    private TextView text(String s, int size) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private LinearLayout row(LinearLayout parent, int height) {
        LinearLayout r = new LinearLayout(this);
        parent.addView(r, new LinearLayout.LayoutParams(-1, dp(height)));
        return r;
    }

    private void put(LinearLayout row, View v, int weight) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, weight);
        lp.setMargins(dp(6), dp(6), dp(6), dp(6));
        row.addView(v, lp);
    }

    private TextView tile(LinearLayout row, String label, Runnable action) {
        TextView t = text(label, 20);
        paint(t, false);
        t.setOnClickListener(v -> action.run());
        put(row, t, 1);
        return t;
    }

    private void open() {
        if (panel != null) return;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(18), dp(30), dp(18), dp(30));
        box.setBackgroundColor(0xDD101418);
        box.setOnClickListener(v -> close());

        TextClock clock = new TextClock(this);
        clock.setTextColor(Color.WHITE);
        clock.setTextSize(34);
        clock.setGravity(Gravity.CENTER);
        box.addView(clock);

        LinearLayout big = row(box, 88);
        tile(big, "📶 Wi-Fi", () -> go(Settings.ACTION_WIFI_SETTINGS));
        tile(big, "ᛒ Bluetooth", () -> go(Settings.ACTION_BLUETOOTH_SETTINGS));

        LinearLayout middle = row(box, 180);
        int id = getResources().getIdentifier(
                "config_screenBrightnessSettingMaximum", "integer", "android");
        int max = id != 0 ? getResources().getInteger(id) : 255;
        put(middle, new Slider("☀", max, Settings.System.getInt(getContentResolver(),
                Settings.System.SCREEN_BRIGHTNESS, max / 2), value -> {
            if (!Settings.System.canWrite(this)) return;
            Settings.System.putInt(getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS_MODE, 0);
            Settings.System.putInt(getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS, Math.max(1, value));
        }), 1);
        put(middle, new Slider("🔊", audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
                audio.getStreamVolume(AudioManager.STREAM_MUSIC),
                value -> audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)), 1);

        LinearLayout a = row(box, 84);
        torchTile = tile(a, "🔦", () -> {
            try { camera.setTorchMode("0", !torchOn); } catch (Exception ignored) { }
        });
        paint(torchTile, torchOn);
        tile(a, "✈", () -> go(Settings.ACTION_AIRPLANE_MODE_SETTINGS));
        tile(a, "📍", () -> go(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
        tile(a, "📱", () -> go(Settings.ACTION_NETWORK_OPERATOR_SETTINGS));

        panel = box;
        wm.addView(panel, new WindowManager.LayoutParams(-1, -1,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT));
    }

    private class Slider extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String icon;
        private final int max;
        private final IntConsumer change;
        private float level;

        Slider(String icon, int max, int now, IntConsumer change) {
            super(PanelService.this);
            this.icon = icon;
            this.max = max;
            this.change = change;
            level = Math.min(1f, now / (float) max);
        }

        @Override
        protected void onDraw(Canvas c) {
            Path clip = new Path();
            clip.addRoundRect(0, 0, getWidth(), getHeight(), dp(28), dp(28),
                    Path.Direction.CW);
            c.clipPath(clip);
            c.drawColor(OFF);
            paint.setColor(0xEEFFFFFF);
            c.drawRect(0, getHeight() * (1 - level), getWidth(), getHeight(), paint);
            paint.setColor(0xFF777777);
            paint.setTextSize(dp(22));
            paint.setTextAlign(Paint.Align.CENTER);
            c.drawText(icon, getWidth() / 2f, getHeight() - dp(20), paint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            level = Math.max(0, Math.min(1, 1 - e.getY() / getHeight()));
            change.accept(Math.round(level * max));
            invalidate();
            return true;
        }
    }

    private void go(String action) {
        try {
            startActivity(new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignored) { }
        close();
    }

    private void close() {
        if (panel != null) wm.removeView(panel);
        panel = null;
        torchTile = null;
        stopSelf();
    }

    @Override
    public void onDestroy() {
        if (panel != null) wm.removeView(panel);
        camera.unregisterTorchCallback(torchCallback);
        super.onDestroy();
    }
}
