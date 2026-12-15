package com.dz.smartalarm;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;

/**
 * 闹钟到点。系统闹钟记录触发，App 没在跑也会被拉起。
 * 先记录本次闹钟（地点 + 提醒文字），再起响铃服务（声音/振动不依赖界面），
 * 最后尽力拉界面；界面被 ROM 拦掉时，仍然会响会震，通知里有「关闭 / 再睡」。
 */
public class WakeReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(final Context c, Intent intent) {
        PowerManager.WakeLock wl = null;
        try {
            PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "smart:wake");
                wl.acquire(20000);
                // 点亮屏幕：屏幕黑着时，界面和全屏通知都更容易被系统放行
                PowerManager.WakeLock sl = pm.newWakeLock(
                        PowerManager.SCREEN_BRIGHT_WAKE_LOCK
                                | PowerManager.ACQUIRE_CAUSES_WAKEUP
                                | PowerManager.ON_AFTER_RELEASE, "smart:screen");
                sl.acquire(10000);
            }
        } catch (Throwable ignored) { }

        final Prefs p = Prefs.get(c.getApplicationContext());
        String placeId = intent == null ? null : intent.getStringExtra("place_id");
        if (placeId == null || placeId.isEmpty() || !p.hasPlace(placeId)) {
            placeId = p.loc();
            if (placeId == null || placeId.isEmpty() || !p.hasPlace(placeId)) {
                placeId = p.defaultPlace().id;
            }
        }
        String alarmId = intent == null ? "" : intent.getStringExtra("alarm_id");
        String label = intent == null ? "" : intent.getStringExtra("alarm_label");
        int min = intent == null ? -1 : intent.getIntExtra("alarm_min", -1);
        if (alarmId == null) alarmId = "";
        if (label == null) label = "";
        p.setRingInfo(placeId, alarmId, min, label);

        try {
            Intent s = new Intent(c, RingService.class);
            s.setAction("com.dz.smartalarm.RING_START");
            s.putExtra("place_id", placeId);
            s.putExtra("ring_label", label);
            if (Build.VERSION.SDK_INT >= 26) {
                c.startForegroundService(s);
            } else {
                c.startService(s);
            }
        } catch (Throwable ignored) { }

        try {
            Intent i = new Intent(c, AlarmActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
            i.putExtra("place_id", placeId);
            i.putExtra("ring_label", label);
            c.startActivity(i);
        } catch (Throwable ignored) { }

        // 隔几秒再重排后续闹钟：避免同一天/同一时刻的其它闹钟被提前撤销
        try {
            final Context app = c.getApplicationContext();
            new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override
                public void run() {
                    try { Scheduler.refresh(app); } catch (Throwable ignored) { }
                }
            }, 4000L);
        } catch (Throwable ignored) { }

        if (wl != null) {
            try { if (wl.isHeld()) wl.release(); } catch (Throwable ignored) { }
        }
    }
}
