package com.dz.smartalarm;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

public class AlarmService extends Service {

    private static final String CH_ID = "smart_alarm_guard";
    private static final int NOTI_ID = 7;
    private static AlarmService running;

    private final Handler h = new Handler(Looper.getMainLooper());
    private ConnectivityManager.NetworkCallback netCb;
    private BroadcastReceiver screenRx;

    private final Runnable kick = new Runnable() {
        @Override
        public void run() {
            check();
        }
    };

    /** 兜底轮询：15 分钟一次（原来 4 分钟），只防事件漏了 */
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            check();
            h.postDelayed(this, 15L * 60 * 1000);
        }
    };

    private void check() {
        try {
            Prefs p = Prefs.get(this);
            String now = Scheduler.activeSig(this);
            if (!now.equals(p.activeSig())) {
                Scheduler.refresh(this);
            }
        } catch (Throwable ignored) { }
        updateNotification();
    }

    public static void notifyChanged(Context c) {
        AlarmService s = running;
        if (s != null) {
            try { s.updateNotification(); } catch (Throwable ignored) { }
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = this;
        createChannel();
        try { startForeground(NOTI_ID, buildNotification()); } catch (Throwable ignored) { }
        try { Scheduler.refresh(this); } catch (Throwable ignored) { }
        watchEvents();
        h.post(tick);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        updateNotification();
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        running = null;
        h.removeCallbacks(tick);
        h.removeCallbacks(kick);
        try {
            if (netCb != null) {
                ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
                if (cm != null) cm.unregisterNetworkCallback(netCb);
            }
        } catch (Throwable ignored) { }
        netCb = null;
        try {
            if (screenRx != null) unregisterReceiver(screenRx);
        } catch (Throwable ignored) { }
        screenRx = null;
        super.onDestroy();
    }

    /** 事件源：WiFi/网络变化 + 亮屏解锁，事件一到立刻重算 */
    private void watchEvents() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm != null) {
                netCb = new ConnectivityManager.NetworkCallback() {
                    @Override
                    public void onAvailable(Network n) { h.post(kick); }

                    @Override
                    public void onLost(Network n) { h.post(kick); }
                };
                NetworkRequest req = new NetworkRequest.Builder()
                        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                        .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                        .build();
                cm.registerNetworkCallback(req, netCb);
            }
        } catch (Throwable ignored) { }

        try {
            screenRx = new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent i) { h.post(kick); }
            };
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_USER_PRESENT);
            registerReceiver(screenRx, f);
        } catch (Throwable ignored) { }
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm == null) return;
            NotificationChannel ch = new NotificationChannel(
                    CH_ID, "闹钟守护", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            ch.setSound(null, null);
            ch.enableVibration(false);
            nm.createNotificationChannel(ch);
        }
    }

    private Notification buildNotification() {
        Intent i = new Intent(this, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 2, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Prefs p = Prefs.get(this);
        String title = "下次闹钟 " + p.nextText();
        String text = p.nextSub();
        if (text == null || text.isEmpty()) text = "正在守护";

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(this, CH_ID);
        } else {
            b = new Notification.Builder(this);
        }
        b.setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(pi)
                .setPriority(Notification.PRIORITY_LOW);
        return b.build();
    }

    private void updateNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTI_ID, buildNotification());
        } catch (Throwable ignored) { }
    }
}
