package com.dz.smartalarm;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 响铃兜底界面（悬浮窗）。
 *
 * 为什么需要它：Android 10 起禁止后台 startActivity，国产 ROM 还多一层「后台弹出界面」开关。
 * startActivity 被拦时**不报错也不回调**，所以只能靠重试猜。
 * 但只要拿到「显示在其他应用上层」，就能绕过 Activity 启动这条路，
 * 直接把一个全屏 View 挂到 WindowManager 上 —— 这一步系统不拦，也不需要任何启动权限。
 */
public class RingOverlay {

    private static View view;
    private static WindowManager wm;

    /** 是否具备挂悬浮窗的条件 */
    public static boolean canShow(Context c) {
        try {
            if (Build.VERSION.SDK_INT < 23) return true;
            return Settings.canDrawOverlays(c);
        } catch (Throwable t) {
            return false;
        }
    }

    public static synchronized void show(Context ctx) {
        if (view != null) return;
        if (!canShow(ctx)) return;

        Context c = ctx.getApplicationContext();
        try {
            wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
            if (wm == null) return;

            int type = Build.VERSION.SDK_INT >= 26
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;

            int flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                    | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                    | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD;

            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    type, flags, PixelFormat.OPAQUE);
            lp.gravity = Gravity.CENTER;
            lp.screenBrightness = 0.9f;

            view = build(c);
            wm.addView(view, lp);
        } catch (Throwable t) {
            view = null;
            wm = null;
        }
    }

    public static synchronized boolean shown() {
        return view != null;
    }

    public static synchronized void hide() {
        try {
            if (wm != null && view != null) wm.removeViewImmediate(view);
        } catch (Throwable ignored) { }
        view = null;
        wm = null;
    }

    private static View build(final Context c) {
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0B0D12);
        root.setGravity(Gravity.CENTER);
        root.setPadding(dp(c, 32), dp(c, 32), dp(c, 32), dp(c, 32));

        TextView title = new TextView(c);
        title.setText("闹钟响了");
        title.setTextColor(0xFFFF7A45);
        title.setTextSize(16);
        title.setGravity(Gravity.CENTER);
        title.setLetterSpacing(0.1f);

        Prefs p = Prefs.get(c);
        String pid = p.ringPlaceId();
        if (pid == null || pid.isEmpty() || !p.hasPlace(pid)) pid = p.loc();
        Prefs.Place pl = p.place(pid);
        String label = p.ringLabel();
        TextView where = new TextView(c);
        where.setText((label == null || label.trim().isEmpty())
                ? pl.name + " · 闹钟时间到"
                : pl.name + " · " + label.trim());
        where.setTextColor(0xFF8A93A6);
        where.setTextSize(17);
        where.setGravity(Gravity.CENTER);

        TextView clock = new TextView(c);
        clock.setText(Util.hhmm(System.currentTimeMillis()));
        clock.setTextColor(Color.WHITE);
        clock.setTextSize(80);
        clock.setGravity(Gravity.CENTER);
        clock.setPadding(0, dp(c, 12), 0, dp(c, 42));

        Button stop = mkBtn(c, "关闭闹钟", 0xFFFF7A45, true);
        stop.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                send(c, RingService.ACTION_STOP);
                hide();
            }
        });

        Button snooze = mkBtn(c, "稍后提醒（5 分钟）", 0xFF1B2230, false);
        snooze.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                send(c, RingService.ACTION_SNOOZE);
                hide();
            }
        });

        root.addView(title);
        root.addView(where);
        root.addView(clock);
        root.addView(stop);
        root.addView(snooze);
        return root;
    }

    private static void send(Context c, String action) {
        try {
            Intent i = new Intent(c, RingService.class);
            i.setAction(action);
            c.startService(i);
        } catch (Throwable ignored) { }
    }

    private static Button mkBtn(Context c, String text, int bg, boolean accent) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bg);
        gd.setCornerRadius(dp(c, 18));
        if (!accent) gd.setStroke(dp(c, 1), 0xFF2A3344);
        Button b = new Button(c);
        b.setText(text);
        b.setTextSize(19);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setBackground(gd);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(c, 62));
        p.topMargin = dp(c, 14);
        b.setLayoutParams(p);
        return b;
    }

    private static int dp(Context c, int v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }
}
