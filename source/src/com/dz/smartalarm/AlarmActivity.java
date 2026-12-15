package com.dz.smartalarm;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

/**
 * 响铃界面：只负责显示和按钮。
 * 声音/振动由 RingService 负责，所以这个界面被系统拦掉也照样响。
 */
public class AlarmActivity extends Activity {

    /** 界面是否真的在前台（同进程共享，响铃服务靠它决定要不要继续尝试拉起界面） */
    public static volatile boolean VISIBLE = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_alarm);

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
                | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }

        TextView tvClock = (TextView) findViewById(R.id.tvClock);
        TextView tvWhere = (TextView) findViewById(R.id.tvWhere);
        Prefs p = Prefs.get(this);
        tvClock.setText(Util.hhmm(System.currentTimeMillis()));
        String pid = p.ringPlaceId();
        if (pid == null || pid.isEmpty() || !p.hasPlace(pid)) pid = p.loc();
        Prefs.Place pl = p.place(pid);
        String label = p.ringLabel();
        tvWhere.setText((label == null || label.trim().isEmpty())
                ? pl.name + " · 闹钟时间到"
                : pl.name + " · " + label.trim());

        // 保险：万一响铃服务没起来，这里再拉一次
        if (!RingService.RINGING) {
            try {
                Intent s = new Intent(this, RingService.class);
                s.setAction("com.dz.smartalarm.RING_START");
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(s);
                else startService(s);
            } catch (Throwable ignored) { }
        }

        findViewById(R.id.btnStop).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                send(RingService.ACTION_STOP);
                try { Scheduler.refresh(AlarmActivity.this); } catch (Throwable ignored) { }
                finish();
            }
        });

        findViewById(R.id.btnSnooze).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                send(RingService.ACTION_SNOOZE);
                finish();
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        VISIBLE = true;
        RingOverlay.hide();   // 界面起来了，就不需要悬浮窗兜底了
    }

    @Override
    protected void onPause() {
        VISIBLE = false;
        super.onPause();
    }

    private void send(String action) {
        try {
            Intent i = new Intent(this, RingService.class);
            i.setAction(action);
            startService(i);
        } catch (Throwable ignored) { }
    }

    @Override
    public void onBackPressed() {
        // 按返回键不能关掉闹钟
    }
}
