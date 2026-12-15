package com.dz.smartalarm;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * 自愈检查点（21:30 / 05:10）。
 * 由 AlarmManager 的系统闹钟记录触发，不依赖 App 是否还在后台。
 * 触发时：重算当前地点 -> 重排真闹钟 -> 尝试把前台服务拉起来 -> 重新排下一次检查。
 */
public class TickReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context c, Intent intent) {
        try { Scheduler.refresh(c); } catch (Throwable ignored) { }
        try { Scheduler.armTicks(c); } catch (Throwable ignored) { }

        try {
            Intent s = new Intent(c, AlarmService.class);
            if (Build.VERSION.SDK_INT >= 26) {
                c.startForegroundService(s);
            } else {
                c.startService(s);
            }
        } catch (Throwable ignored) { }
    }
}
