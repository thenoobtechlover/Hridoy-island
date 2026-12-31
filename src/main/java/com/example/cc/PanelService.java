package com.example.cc;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.os.*;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.function.IntConsumer;

public class PanelService extends Service {
    private static final int OFF = 0x33FFFFFF, ON = 0xFF3482FF;
    private WindowManager wm;
    private View handle, panel;
    private CameraManager camera;
    private AudioManager audio;
    private String torchId;
    private boolean torchOn;
    private TextView torchTile;

    private final CameraManager.TorchCallback torchCallback = new CameraManager.TorchCallback() {
        @Override
        public void onTorchModeChanged(String id, boolean on) {
            if (!id.equals(torchId)) return;
            torchOn = on;
            if (torchTile != null) paint(torchTile, on);
        }
    };

    @Override
    public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        if (i != null && "open".equals(i.getAction()) && wm != null) open();
        return START_STICKY;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationChannel ch = new NotificationChannel("cc", "Control Center",
                NotificationManager.IMPORTANCE_MIN);
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
        startForeground(1, new Notification.Builder(this, "cc")
                .setContentTitle("Control Center চালু আছে")
                .setSmallIcon(android.R.drawable.ic_menu_manage).build());
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return; }

        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        camera = (CameraManager) getSystemService(CAMERA_SERVICE);
        try {
            for (String id : camera.getCameraIdList()) {
                Boolean flash = camera.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (flash != null && flash) { torchId = id; break; }
            }
        } catch (Exception ignored) { }
        camera.registerTorchCallback(torchCallback, null);

        handle = new View(this);
        handle.setBackground(round(0x99FFFFFF, 6));
        handle.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_UP) open();
            return true;
        });
        WindowManager.LayoutParams p = params(dp(70), dp(10));
        p.gravity = Gravity.TOP | Gravity.END;
        p.x = dp(16);
        p.y = dp(36);
        wm.addView(handle, p);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private WindowManager.LayoutParams params(int w, int h) {
        return new WindowManager.LayoutParams(w, h,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private void paint(View v, boolean on) {
        v.setBackground(round(on ? ON : OFF, 28));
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

    private TextView tile(LinearLayout row, String label, int size, Runnable action) {
        TextView t = text(label, size);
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
        box.setBackgroundColor(0xCC101418);
        box.setOnClickListener(v -> close());

        LinearLayout top = row(box, 56);
        TextClock clock = new TextClock(this);
        clock.setTextColor(Color.WHITE);
        clock.setTextSize(34);
        put(top, clock, 1);
        BatteryManager bm = (BatteryManager) getSystemService(BATTERY_SERVICE);
        put(top, text("🔋 " + bm.getIntProperty(
                BatteryManager.BATTERY_PROPERTY_CAPACITY) + "%", 16), 1);

        LinearLayout big = row(box, 88);
        tile(big, "📶  Wi-Fi", 17, () -> go(new Intent(Build.VERSION.SDK_INT >= 29
                ? Settings.Panel.ACTION_WIFI : Settings.ACTION_WIFI_SETTINGS)));
        tile(big, "ᛒ  Bluetooth", 17,
                () -> go(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)));

        LinearLayout middle = row(box, 180);
        LinearLayout music = new LinearLayout(this);
        music.setOrientation(LinearLayout.VERTICAL);
        music.setBackground(round(OFF, 28));
        music.addView(text("🎵 Music", 16), new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout keys = row(music, 70);
        key(keys, "⏮", KeyEvent.KEYCODE_MEDIA_PREVIOUS);
        key(keys, "⏯", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
        key(keys, "⏭", KeyEvent.KEYCODE_MEDIA_NEXT);
        put(middle, music, 2);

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
        torchTile = tile(a, "🔦", 24, () -> {
            try {
                if (torchId != null) camera.setTorchMode(torchId, !torchOn);
            } catch (Exception e) { toast("টর্চ চালু করা গেল না"); }
        });
        paint(torchTile, torchOn);
        TextView[] vib = new TextView[1];
        vib[0] = tile(a, "📳", 24, () -> {
            try {
                boolean on = audio.getRingerMode() == AudioManager.RINGER_MODE_VIBRATE;
                audio.setRingerMode(on ? AudioManager.RINGER_MODE_NORMAL
                        : AudioManager.RINGER_MODE_VIBRATE);
                paint(vib[0], !on);
            } catch (Exception e) { toast("পরিবর্তন করা গেল না"); }
        });
        paint(vib[0], audio.getRingerMode() == AudioManager.RINGER_MODE_VIBRATE);
        TextView[] rot = new TextView[1];
        rot[0] = tile(a, "🔄", 24, () -> {
            if (!Settings.System.canWrite(this)) { toast("অনুমতি দিন"); return; }
            boolean on = rotating();
            Settings.System.putInt(getContentResolver(),
                    Settings.System.ACCELEROMETER_ROTATION, on ? 0 : 1);
            paint(rot[0], !on);
        });
        paint(rot[0], rotating());
        tile(a, "✈", 24,
                () -> go(new Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)));

        LinearLayout b = row(box, 84);
        tile(b, "📱\nData", 13,
                () -> go(new Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS)));
        tile(b, "📍", 24,
                () -> go(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)));
        tile(b, "📷", 24,
                () -> go(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)));
        tile(b, "🧮", 24, () -> go(Intent.makeMainSelectorActivity(
                Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR)));

        panel = box;
        WindowManager.LayoutParams p = params(-1, -1);
        if (Build.VERSION.SDK_INT >= 31) {
            p.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
            p.setBlurBehindRadius(dp(40));
        }
        wm.addView(panel, p);
        panel.setAlpha(0);
        panel.setTranslationY(-dp(60));
        panel.animate().alpha(1).translationY(0).setDuration(220);
    }

    private boolean rotating() {
        return Settings.System.getInt(getContentResolver(),
                Settings.System.ACCELEROMETER_ROTATION, 0) == 1;
    }

    private void key(LinearLayout row, String label, int code) {
        TextView t = text(label, 24);
        t.setOnClickListener(v -> {
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
        });
        put(row, t, 1);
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

    private void go(Intent intent) {
        close();
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) { toast("খোলা গেল না"); }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void close() {
        if (panel != null) wm.removeView(panel);
        panel = null;
        torchTile = null;
    }

    @Override
    public void onDestroy() {
        close();
        if (handle != null) wm.removeView(handle);
        if (camera != null) camera.unregisterTorchCallback(torchCallback);
        super.onDestroy();
    }
}
