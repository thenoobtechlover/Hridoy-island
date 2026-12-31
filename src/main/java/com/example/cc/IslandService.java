package com.example.cc;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraManager;
import android.media.*;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.*;
import android.os.*;
import android.provider.Settings;
import android.service.notification.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.*;

public class IslandService extends NotificationListenerService {
    private WindowManager wm;
    private LinearLayout root, body;
    private TextView pill;
    private AudioManager audio;
    private CameraManager camera;
    private SharedPreferences prefs;
    private boolean open, torch, camOn, micOn;
    private String message, speed = "";
    private long messageEnd, timerEnd, swStart, lastBytes;
    private StatusBarNotification call;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable tick = new Runnable() {
        public void run() {
            long bytes = TrafficStats.getTotalRxBytes() + TrafficStats.getTotalTxBytes();
            long kb = Math.max(0, bytes - lastBytes) / 1024;
            lastBytes = bytes;
            speed = kb < 5 ? "" : kb < 1024 ? "⇅ " + kb + " KB/s"
                    : String.format(Locale.US, "⇅ %.1f MB/s", kb / 1024f);
            if (timerEnd > 0 && SystemClock.elapsedRealtime() >= timerEnd) {
                timerEnd = 0;
                RingtoneManager.getRingtone(IslandService.this,
                        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)).play();
                show("⏰ টাইমার শেষ");
            }
            refresh();
            handler.postDelayed(this, 1000);
        }
    };

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_POWER_CONNECTED.equals(i.getAction())) {
                show("⚡ চার্জিং " + battery() + "%");
                pill.setAlpha(0.2f);
                pill.animate().alpha(1).setDuration(900);
            } else if (i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
                    == AudioManager.STREAM_MUSIC) {
                int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                int n = audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 10 / max;
                show("🔊 " + "●●●●●●●●●●".substring(0, n)
                        + "○○○○○○○○○○".substring(n));
            }
        }
    };

    private final CameraManager.AvailabilityCallback cameraWatch =
            new CameraManager.AvailabilityCallback() {
        public void onCameraUnavailable(String id) { camOn = true; refresh(); }
        public void onCameraAvailable(String id) { camOn = false; refresh(); }
    };

    private final CameraManager.TorchCallback torchWatch = new CameraManager.TorchCallback() {
        public void onTorchModeChanged(String id, boolean on) {
            if (id.equals("0")) torch = on;
        }
    };

    private final AudioManager.AudioRecordingCallback micWatch =
            new AudioManager.AudioRecordingCallback() {
        public void onRecordingConfigChanged(List<AudioRecordingConfiguration> list) {
            micOn = !list.isEmpty();
            refresh();
        }
    };

    @Override
    public void onListenerConnected() {
        if (root != null || !Settings.canDrawOverlays(this)) return;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        camera = (CameraManager) getSystemService(CAMERA_SERVICE);
        prefs = getSharedPreferences("island", MODE_PRIVATE);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.BLACK);
        bg.setCornerRadius(dp(28));
        root.setBackground(bg);
        pill = text("");
        pill.setSingleLine(true);
        pill.setEllipsize(TextUtils.TruncateAt.END);
        pill.setMaxWidth(dp(320));
        pill.setOnClickListener(v -> { open = !open; message = null; build(); });
        pill.setOnLongClickListener(v -> {
            open = false;
            build();
            startForegroundService(new Intent(this, PanelService.class).setAction("open"));
            return true;
        });
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        root.addView(pill);
        root.addView(body);
        root.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_OUTSIDE && open) {
                open = false;
                build();
            }
            return false;
        });
        wm.addView(root, params());

        IntentFilter f = new IntentFilter(Intent.ACTION_POWER_CONNECTED);
        f.addAction("android.media.VOLUME_CHANGED_ACTION");
        registerReceiver(receiver, f);
        camera.registerAvailabilityCallback(cameraWatch, handler);
        camera.registerTorchCallback(torchWatch, handler);
        audio.registerAudioRecordingCallback(micWatch, handler);

        // layout সম্পন্ন হওয়ার পর cutout ইনফরমেশন পাওয়ার জন্য একটু দেরিতে build
        root.post(() -> build());
        handler.post(tick);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private int battery() {
        return ((BatteryManager) getSystemService(BATTERY_SERVICE))
                .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
    }

    private TextView text(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(Color.WHITE);
        t.setTextSize(13);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(10), 0, dp(10), 0);
        return t;
    }

    /**
     * ক্যামেরা গর্তের উপরের নিরাপদ উচ্চতা (px) বের করে।
     */
    private int cutoutTopPx() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && root != null) {
            WindowInsets wi = root.getRootWindowInsets();
            if (wi != null) {
                DisplayCutout dc = wi.getDisplayCutout();
                if (dc != null) return dc.getSafeInsetTop();
            }
        }
        return 0;
    }

    private WindowManager.LayoutParams params() {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                open ? dp(330) : -2, -2,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);

        // ক্যামেরা গর্তের এলাকায় ঢোকার অনুমতি
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            p.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            if (Build.VERSION.SDK_INT >= 35) {
                p.layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            }
        }

        p.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        p.x = dp(prefs.getInt("x", 0));

        // cutoutTop বের করে ডিফল্ট Y ঠিক করা
        int cutoutTop = cutoutTopPx();

        // ডিফল্ট: ক্যামেরা গর্তের ঠিক মাঝ বরাবর (উপরের অর্ধেকটায়)
        int defaultYpx = -(cutoutTop / 2);

        // prefs-এ "y" থাকলে সেটাই (dp-তে সেভ করা), নাহলে ডিফল্ট
        if (prefs.contains("y")) {
            p.y = dp(prefs.getInt("y", 0));
        } else {
            p.y = defaultYpx;
        }

        // যদি স্লাইডার এখনো নেগেটিভ না দেয়, তাহলে cutoutTop-এর চেয়ে কম হলে
        // জোর করে উপরে ঠেলে দাও (ক্যামেরার সাথে মেলাতে)
        if (p.y > 0 && cutoutTop > 0) {
            // ইউজার যদি positive Y দেয়, তবে সেটা cutout-এর নিচে যাবে
            // কিন্তু ক্যামেরার সাথে মেলাতে চাইলে উপরে ঠেলে দিন
            p.y = Math.max(p.y, -cutoutTop / 2);
        }

        return p;
    }

    private String clock(long ms) {
        long s = Math.max(0, ms) / 1000;
        return String.format(Locale.US, "%02d:%02d", s / 60, s % 60);
    }

    private MediaController player() {
        List<MediaController> list = ((MediaSessionManager)
                getSystemService(MEDIA_SESSION_SERVICE))
                .getActiveSessions(new ComponentName(this, IslandService.class));
        return list.isEmpty() ? null : list.get(0);
    }

    private String song() {
        MediaController m = player();
        if (m == null || m.getMetadata() == null) return "কোনো গান নেই";
        return "🎵 " + m.getMetadata().getString(MediaMetadata.METADATA_KEY_TITLE);
    }

    private String net() {
        ConnectivityManager c = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        NetworkCapabilities n = c.getNetworkCapabilities(c.getActiveNetwork());
        if (n == null) return "ইন্টারনেট নেই";
        return n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? "Wi-Fi" : "Mobile data";
    }

    private void refresh() {
        if (pill == null) return;
        long now = SystemClock.elapsedRealtime();
        String s;
        if (open) s = "🔋 " + battery() + "%   " + net() + "   " + speed;
        else if (message != null && now < messageEnd) s = message;
        else if (call != null) {
            Notification n = call.getNotification();
            s = "📞 " + (n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)
                    ? clock(System.currentTimeMillis() - n.when)
                    : String.valueOf(n.extras.getCharSequence(Notification.EXTRA_TITLE)));
        } else if (timerEnd > 0) s = "⏳ " + clock(timerEnd - now);
        else if (swStart > 0) s = "⏱ " + clock(now - swStart);
        else s = audio.isMusicActive() ? song() : speed;
        if (camOn) s = "🟢 " + s;
        if (micOn) s = "🟠 " + s;
        pill.setText(s);
    }

    private void build() {
        body.removeAllViews();
        pill.setMinWidth(dp(prefs.getInt("w", 110)));
        pill.setMinHeight(dp(prefs.getInt("h", 30)));
        if (call != null && (open || message != null)) {
            Notification.Action[] a = call.getNotification().actions;
            if (a != null) {
                LinearLayout r = row();
                for (Notification.Action x : a) button(r, x.title.toString(), () -> {
                    try { x.actionIntent.send(); } catch (Exception ignored) { }
                });
            }
        }
        if (open) {
            body.addView(text(song()));
            LinearLayout m = row();
            button(m, "⏮", () -> control(0));
            button(m, "⏯", () -> control(1));
            button(m, "⏭", () -> control(2));
            LinearLayout t = row();
            button(t, timerEnd > 0 ? "টাইমার বন্ধ" : "টাইমার ১ মি",
                    () -> timer(timerEnd > 0 ? 0 : 1));
            button(t, "টাইমার ৫ মি", () -> timer(5));
            button(t, swStart > 0 ? "স্টপ" : "স্টপওয়াচ", () ->
                    swStart = swStart > 0 ? 0 : SystemClock.elapsedRealtime());
            LinearLayout q = row();
            button(q, "Wi-Fi", () -> go(Settings.ACTION_WIFI_SETTINGS));
            button(q, "BT", () -> go(Settings.ACTION_BLUETOOTH_SETTINGS));
            button(q, "🔦", () -> {
                try { camera.setTorchMode("0", !torch); } catch (Exception ignored) { }
            });
            button(q, "DND", () -> {
                boolean off = getCurrentInterruptionFilter()
                        == NotificationManager.INTERRUPTION_FILTER_ALL;
                requestInterruptionFilter(off
                        ? NotificationManager.INTERRUPTION_FILTER_PRIORITY
                        : NotificationManager.INTERRUPTION_FILTER_ALL);
                Toast.makeText(this, off ? "DND চালু" : "DND বন্ধ",
                        Toast.LENGTH_SHORT).show();
            });
        }
        refresh();
        if (wm != null && root != null) {
            wm.updateViewLayout(root, params());
        }
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        body.addView(r, new LinearLayout.LayoutParams(-1, dp(48)));
        return r;
    }

    private void button(LinearLayout r, String label, Runnable action) {
        TextView t = text(label);
        GradientDrawable d = new GradientDrawable();
        d.setColor(0xFF2C2C2E);
        d.setCornerRadius(dp(18));
        t.setBackground(d);
        t.setOnClickListener(v -> {
            action.run();
            handler.postDelayed(this::build, 400);
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
        p.setMargins(dp(4), dp(4), dp(4), dp(4));
        r.addView(t, p);
    }

    private void control(int what) {
        MediaController m = player();
        if (m == null) return;
        PlaybackState s = m.getPlaybackState();
        if (what == 0) m.getTransportControls().skipToPrevious();
        else if (what == 2) m.getTransportControls().skipToNext();
        else if (s != null && s.getState() == PlaybackState.STATE_PLAYING)
            m.getTransportControls().pause();
        else m.getTransportControls().play();
    }

    private void timer(int minutes) {
        timerEnd = minutes == 0 ? 0 : SystemClock.elapsedRealtime() + minutes * 60000L;
    }

    private void go(String action) {
        open = false;
        startActivity(new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private void show(String s) {
        if (root == null || open) return;
        message = s;
        messageEnd = SystemClock.elapsedRealtime() + 3500;
        refresh();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification s) {
        if (root == null || s.getPackageName().equals(getPackageName())) return;
        Notification n = s.getNotification();
        if (Notification.CATEGORY_CALL.equals(n.category)) {
            boolean first = call == null;
            call = s;
            if (first) { open = true; build(); }
            return;
        }
        Ranking r = new Ranking();
        CharSequence title = n.extras.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence message = n.extras.getCharSequence(Notification.EXTRA_TEXT);
        if (title != null && !s.isOngoing()
                && getCurrentRanking().getRanking(s.getKey(), r)
                && r.getImportance() >= NotificationManager.IMPORTANCE_DEFAULT) {
            show(title + (message == null ? "" : ": " + message));
        }
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification s) {
        if (call != null && call.getKey().equals(s.getKey())) {
            call = null;
            open = false;
            build();
        }
    }

    @Override
    public void onListenerDisconnected() {
        if (root == null) return;
        handler.removeCallbacksAndMessages(null);
        unregisterReceiver(receiver);
        camera.unregisterAvailabilityCallback(cameraWatch);
        camera.unregisterTorchCallback(torchWatch);
        audio.unregisterAudioRecordingCallback(micWatch);
        wm.removeView(root);
        root = null;
        pill = null;
    }
}
