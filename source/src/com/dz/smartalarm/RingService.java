package com.dz.smartalarm;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.os.VibrationEffect;
import android.os.Vibrator;

/**
 * 响铃服务：声音和振动全在这里，不依赖界面。
 * 界面（AlarmActivity）起不来、被 ROM 拦掉后台启动时，照样会响会震，
 * 通知里带「关闭 / 稍后提醒（5 分钟）」两个动作，点通知也能进界面。
 */
public class RingService extends Service {

    public static final String CH_RING = "smart_alarm_ring_v2";
    public static final String CH_RING_OLD = "smart_alarm_ring";
    public static final int NOTI_RING = 99;
    public static final String ACTION_STOP = "com.dz.smartalarm.RING_STOP";
    public static final String ACTION_SNOOZE = "com.dz.smartalarm.RING_SNOOZE";

    /** 正在响（同进程内共享，界面用它判断是否需要再拉一次服务） */
    public static volatile boolean RINGING = false;

    private MediaPlayer mp;
    private Vibrator vib;
    private String curPlaceId;
    private String curLabel;

    private final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
    private int tries;

    /**
     * 让界面出现的两条路，从硬到软依次尝试：
     *   ① startActivity —— 拿不到「悬浮窗」权限时会被系统静默拦掉
     *   ② 悬浮窗套一层 View —— 不走 Activity 启动，系统不拦
     * 只要有一条成功就行；两条都失败，至少还有声音、振动和带按钮的通知。
     */
    private final Runnable showUi = new Runnable() {
        @Override
        public void run() {
            if (!RINGING) return;
            if (AlarmActivity.VISIBLE) {
                RingOverlay.hide();
                Prefs.get(RingService.this).setRingPath("activity");
                return;
            }
            if (RingOverlay.shown()) return;   // 已经有界面了，别再拉

            try {
                Intent i = new Intent(RingService.this, AlarmActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                startActivity(i);
            } catch (Throwable ignored) { }

            tries++;
            // 第 2 次重试还起不来，说明 Activity 这条路走不通，改用悬浮窗
            if (tries >= 2 && !AlarmActivity.VISIBLE) {
                RingOverlay.show(RingService.this);
                if (RingOverlay.shown()) {
                    Prefs.get(RingService.this).setRingPath("overlay");
                } else {
                    Prefs.get(RingService.this).setRingPath("none");
                    updateNoti();   // 把缺什么写进通知，用户不用猜
                }
            }
            if (tries < 10 && RINGING) h.postDelayed(this, 2000);
        }
    };

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent == null ? null : intent.getAction();

        if (ACTION_STOP.equals(a)) {
            stopAll();
            try { Scheduler.refresh(this); } catch (Throwable ignored) { }
            return START_NOT_STICKY;
        }
        if (ACTION_SNOOZE.equals(a)) {
            stopAll();
            try { Scheduler.snooze(this, 5); } catch (Throwable ignored) { }
            return START_NOT_STICKY;
        }

        if (intent != null) {
            curPlaceId = intent.getStringExtra("place_id");
            curLabel = intent.getStringExtra("ring_label");
        }
        try { startForeground(NOTI_RING, buildNotification()); } catch (Throwable ignored) { }
        if (!RINGING) startRinging();
        h.removeCallbacks(showUi);
        tries = 0;
        h.postDelayed(showUi, 400);
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        stopSound();
        RingOverlay.hide();
        super.onDestroy();
    }

    private String whereText() {
        Prefs p = Prefs.get(this);
        String pid = curPlaceId != null && !curPlaceId.isEmpty() ? curPlaceId : p.ringPlaceId();
        if (pid == null || pid.isEmpty()) pid = p.loc();
        String label = curLabel != null ? curLabel : p.ringLabel();
        Prefs.Place pl = p.place(pid);
        if (label == null || label.trim().isEmpty()) return pl.name + " · 闹钟时间到";
        return pl.name + " · " + label.trim();
    }

    private void startRinging() {
        RINGING = true;

        // 闹钟音量太低时抬到 70%，避免"响了但听不见"
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null) {
                int max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM);
                int cur = am.getStreamVolume(AudioManager.STREAM_ALARM);
                if (max > 0 && cur < (max * 7) / 10) {
                    am.setStreamVolume(AudioManager.STREAM_ALARM, Math.max(1, (max * 7) / 10), 0);
                }
            }
        } catch (Throwable ignored) { }

        try {
            Uri u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (u == null) u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
            if (u != null) {
                mp = new MediaPlayer();
                mp.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build());
                mp.setDataSource(this, u);
                mp.setLooping(true);
                mp.prepare();
                mp.start();
            }
        } catch (Throwable ignored) { }

        try {
            vib = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (vib != null) {
                long[] pattern = {0, 700, 450, 700, 450};
                if (Build.VERSION.SDK_INT >= 26) {
                    vib.vibrate(VibrationEffect.createWaveform(pattern, 0));
                } else {
                    vib.vibrate(pattern, 0);
                }
            }
        } catch (Throwable ignored) { }
    }

    private void stopSound() {
        RINGING = false;
        try {
            if (mp != null) {
                if (mp.isPlaying()) mp.stop();
                mp.release();
            }
        } catch (Throwable ignored) { }
        mp = null;
        try {
            if (vib != null) vib.cancel();
        } catch (Throwable ignored) { }
        vib = null;
    }

    private void stopAll() {
        h.removeCallbacks(showUi);
        RingOverlay.hide();
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(NOTI_RING);
        } catch (Throwable ignored) { }
        stopSound();
        try { stopForeground(true); } catch (Throwable ignored) { }
        stopSelf();
    }

    /** 全屏通知 / 悬浮窗 两个开关的当前状态，直接写进通知，缺什么一眼看到 */
    private String permDiag() {
        boolean fsi = true;
        if (Build.VERSION.SDK_INT >= 34) {
            try {
                NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                fsi = nm != null && nm.canUseFullScreenIntent();
            } catch (Throwable ignored) { }
        }
        boolean ov = RingOverlay.canShow(this);
        return "全屏通知 " + (fsi ? "已开" : "未开") + " · 悬浮窗 " + (ov ? "已开" : "未开");
    }

    private void updateNoti() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTI_RING, buildNotification());
        } catch (Throwable ignored) { }
    }

    private Notification buildNotification() {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                if (nm != null) {
                    // 旧的「闹钟响铃」频道重要性一旦被系统/用户降过就升不回来，
                    // 全屏通知会因此失效，所以换新频道 id，保证是 IMPORTANCE_HIGH
                    try { nm.deleteNotificationChannel(CH_RING_OLD); } catch (Throwable ignored) { }
                    NotificationChannel ch = new NotificationChannel(
                            CH_RING, "闹钟响铃", NotificationManager.IMPORTANCE_HIGH);
                    ch.setSound(null, null);
                    ch.enableVibration(false);
                    ch.setShowBadge(false);
                    ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
                    nm.createNotificationChannel(ch);
                }
            }
        } catch (Throwable ignored) { }

        Intent full = new Intent(this, AlarmActivity.class);
        full.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent fpi = PendingIntent.getActivity(this, 3, full,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent si = new Intent(this, RingService.class);
        si.setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 4, si,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent ni = new Intent(this, RingService.class);
        ni.setAction(ACTION_SNOOZE);
        PendingIntent snoozePi = PendingIntent.getService(this, 5, ni,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        boolean ov = RingOverlay.canShow(this);
        String diag = permDiag();
        String hint = ov ? "" : "\n界面弹不出来：缺「显示在其他应用上层」权限";

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(this, CH_RING);
        } else {
            b = new Notification.Builder(this);
        }
        b.setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle(ov ? "闹钟响了 · 点这里关闭" : "闹钟响了 · 缺悬浮窗权限，界面弹不出来")
                .setContentText(whereText())
                .setSubText(diag)
                .setStyle(new Notification.BigTextStyle().bigText(
                        whereText() + "（点这里进入关闭界面）\n" + diag + hint))
                .setFullScreenIntent(fpi, true)
                .setContentIntent(fpi)
                .setOngoing(true)
                .setAutoCancel(false)
                .setPriority(Notification.PRIORITY_MAX)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC);

        try {
            Icon ic = Icon.createWithResource(this, R.drawable.ic_launcher);
            b.addAction(new Notification.Action.Builder(ic, "关闭", stopPi).build());
            b.addAction(new Notification.Action.Builder(ic, "稍后提醒（5 分钟）", snoozePi).build());
        } catch (Throwable ignored) { }

        return b.build();
    }
}
