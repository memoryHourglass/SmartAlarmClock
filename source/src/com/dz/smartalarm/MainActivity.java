package com.dz.smartalarm;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Set;

public class MainActivity extends Activity {

    private TextView tvTime, tvSub, tvRest, tvSetupNow, tvActiveCount, tvWifiStatus;
    private Switch swRest;
    private View cardSetup;
    private LinearLayout llPlaces, llActive;
    private PullRefreshView svMain;
    private boolean askedPerms;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);

        tvTime = (TextView) findViewById(R.id.tvTime);
        tvSub = (TextView) findViewById(R.id.tvSub);
        tvRest = (TextView) findViewById(R.id.tvRest);
        swRest = (Switch) findViewById(R.id.swRest);
        tvSetupNow = (TextView) findViewById(R.id.tvSetupNow);
        cardSetup = findViewById(R.id.cardSetup);
        llPlaces = (LinearLayout) findViewById(R.id.llPlaces);
        llActive = (LinearLayout) findViewById(R.id.llActive);
        tvActiveCount = (TextView) findViewById(R.id.tvActiveCount);
        tvWifiStatus = (TextView) findViewById(R.id.tvWifiStatus);
        svMain = (PullRefreshView) findViewById(R.id.svMain);
        svMain.setOnRefreshListener(new PullRefreshView.OnRefreshListener() {
            public void onRefresh() { doRefresh(); }
        });

        findViewById(R.id.btnSetPlaceNow).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { pickPlaceForCurrentWifi(); }
        });
        findViewById(R.id.btnSettings).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            }
        });
        findViewById(R.id.btnTest).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { testRing(); }
        });

        swRest.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton btn, boolean checked) {
                Prefs p = Prefs.get(MainActivity.this);
                String k = tomorrowKey();
                if (checked) p.addRestDay(k);
                else p.removeRestDay(k);
                Scheduler.refresh(MainActivity.this);
                bind();
                Toast.makeText(MainActivity.this,
                        checked ? "已开启明天休息：全部闹钟不响" : "已关闭明天休息：闹钟正常响", Toast.LENGTH_SHORT).show();
            }
        });

        if (!Prefs.get(this).guideDone()) {
            startActivity(new Intent(this, GuideActivity.class));
        }
        startKeeper();
    }

    /** 下拉刷新：重读 WiFi、重算生效地点与闹钟 */
    private void doRefresh() {
        try { Scheduler.refresh(this); } catch (Throwable ignored) { }
        bind();
        svMain.postDelayed(new Runnable() {
            public void run() { svMain.finishRefresh(); }
        }, 450);
    }

    @Override
    protected void onResume() {
        super.onResume();
        try { Scheduler.refresh(this); } catch (Throwable ignored) { }
        bind();
        if (!askedPerms && Prefs.get(this).guideDone()) {
            askedPerms = true;
            askPermissions();
        }
    }

    /** 顶部卡片「当前生效」：每个生效地点一行，左边地点名、右边闹钟时间，底部一行 WiFi 状态 */
    private void bindActive(List<Prefs.Place> active, Prefs.Match match, String ssid, Prefs p) {
        llActive.removeAllViews();
        int alarmCount = 0;
        for (Prefs.Place pl : active) alarmCount += pl.alarms.size();
        tvActiveCount.setText(active.isEmpty() ? "无" : active.size() + " 个地点 · " + alarmCount + " 个闹钟");

        if (active.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("当前没有生效的闹钟");
            empty.setTextColor(0xFFA6B0C3);
            empty.setTextSize(12);
            empty.setPadding(0, dp(6), 0, dp(2));
            llActive.addView(empty);
        } else {
            for (Prefs.Place pl : active) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, dp(6), 0, dp(6));

                TextView name = new TextView(this);
                name.setText(pl.name);
                name.setTextColor(0xFFF6F7FA);
                name.setTextSize(14);
                name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                name.setSingleLine(true);
                name.setEllipsize(TextUtils.TruncateAt.END);
                name.setMaxWidth(dp(120));
                row.addView(name);

                StringBuilder tb = new StringBuilder();
                for (Prefs.Alarm a : pl.alarms) {
                    if (tb.length() > 0) tb.append("  ·  ");
                    tb.append(Util.fmt(a.min));
                    if (a.label != null && !a.label.trim().isEmpty()) {
                        tb.append(" ").append(a.label.trim());
                    }
                }
                if (tb.length() == 0) tb.append("未设闹钟");
                TextView times = new TextView(this);
                times.setText(tb.toString());
                times.setTextColor(0xFFA6B0C3);
                times.setTextSize(13);
                times.setGravity(Gravity.RIGHT);
                times.setSingleLine(true);
                times.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                tp.leftMargin = dp(12);
                tp.weight = 1f;
                tp.width = 0;
                row.addView(times, tp);

                llActive.addView(row);
            }
        }

        String wifi;
        if (ssid == null) {
            wifi = "WiFi：未连接或未授权定位";
        } else if (match != null) {
            wifi = "WiFi：" + ssid + "  →  " + match.place.name;
        } else if (p.anySsidSaved()) {
            wifi = "WiFi：" + ssid + "  ·  未匹配，沿用上次判断";
        } else {
            wifi = "WiFi：" + ssid + "  ·  还没设置地点";
        }
        tvWifiStatus.setText(wifi);
    }

    /** 主页「生效地点」：每个互斥组一张卡片（分段选择），常驻地点一张卡片（开关） */
    private void bindTonight() {
        llPlaces.removeAllViews();
        final Prefs p = Prefs.get(this);
        final List<Prefs.Place> active = Scheduler.activePlaces(this);

        // 互斥组
        for (final Prefs.Group g : p.groups()) {
            final List<Prefs.Place> members = p.placesInGroup(g.id);
            if (members.isEmpty()) continue;

            View card = getLayoutInflater().inflate(R.layout.item_group_card, llPlaces, false);
            TextView tvName = (TextView) card.findViewById(R.id.tvGroupName);
            TextView tvBadge = (TextView) card.findViewById(R.id.tvGroupBadge);
            TextView tvHint = (TextView) card.findViewById(R.id.tvGroupHint);
            LinearLayout llChips = (LinearLayout) card.findViewById(R.id.llGroupPlaces);
            card.findViewById(R.id.btnGroupAddPlace).setVisibility(View.GONE);
            card.findViewById(R.id.btnGroupRename).setVisibility(View.GONE);
            card.findViewById(R.id.btnGroupDelete).setVisibility(View.GONE);

            tvName.setText(g.name);
            tvBadge.setText("只生效一个");
            tvHint.setText("点一下切换");

            String activeId = p.getActiveInGroup(g.id);
            if (activeId.isEmpty() || !inList(members, activeId)) {
                // 兜底取 active 列表里的同组地点
                for (Prefs.Place pl : active) {
                    if (g.id.equals(pl.groupId)) { activeId = pl.id; break; }
                }
            }

            LinearLayout row = null;
            for (int i = 0; i < members.size(); i++) {
                final Prefs.Place pl = members.get(i);
                if (i % 2 == 0) {
                    row = new LinearLayout(this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT);
                    rp.topMargin = dp(i == 0 ? 8 : 8);
                    llChips.addView(row, rp);
                }
                Button chip = (Button) getLayoutInflater().inflate(R.layout.item_place_chip, row, false);
                boolean selected = pl.id.equals(activeId);
                String txt = pl.name + " " + Util.fmt(pl.min);
                if (pl.alarms.size() > 1) txt = txt + " +" + (pl.alarms.size() - 1);
                chip.setText(txt);
                chip.setBackgroundResource(selected
                        ? R.drawable.bg_pill_selected : R.drawable.bg_pill);
                chip.setTextColor(selected ? 0xFFFFB08E : 0xFFF6F7FA);
                chip.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        Prefs.get(MainActivity.this).setManualGroup(g.id, pl.id);
                        Scheduler.refresh(MainActivity.this);
                        bind();
                        Toast.makeText(MainActivity.this,
                                "已切到「" + pl.name + "」· 12 小时内不随 WiFi 自动变化",
                                Toast.LENGTH_SHORT).show();
                    }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                if (i % 2 == 1) lp.leftMargin = dp(8);
                row.addView(chip, lp);

                if (i % 2 == 0 && i == members.size() - 1) {
                    View pad = new View(this);
                    LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, 1, 1f);
                    sp.leftMargin = dp(8);
                    row.addView(pad, sp);
                }
            }
            llPlaces.addView(card);
        }

        // 常驻地点
        final List<Prefs.Place> always = p.alwaysPlaces();
        if (!always.isEmpty()) {
            View card = getLayoutInflater().inflate(R.layout.item_group_card, llPlaces, false);
            TextView tvName = (TextView) card.findViewById(R.id.tvGroupName);
            TextView tvBadge = (TextView) card.findViewById(R.id.tvGroupBadge);
            TextView tvHint = (TextView) card.findViewById(R.id.tvGroupHint);
            LinearLayout llRows = (LinearLayout) card.findViewById(R.id.llGroupPlaces);
            card.findViewById(R.id.btnGroupAddPlace).setVisibility(View.GONE);
            card.findViewById(R.id.btnGroupRename).setVisibility(View.GONE);
            card.findViewById(R.id.btnGroupDelete).setVisibility(View.GONE);

            tvName.setText("常驻");
            tvBadge.setText("始终生效");
            tvHint.setText("和上面的生效地点同时响");

            for (final Prefs.Place pl : always) {
                View row = getLayoutInflater().inflate(R.layout.item_always_row, llRows, false);
                TextView av = (TextView) row.findViewById(R.id.tvAlwaysAvatar);
                TextView name = (TextView) row.findViewById(R.id.tvAlwaysName);
                TextView badge = (TextView) row.findViewById(R.id.tvAlwaysBadge);
                TextView sub = (TextView) row.findViewById(R.id.tvAlwaysSub);
                Switch sw = (Switch) row.findViewById(R.id.swAlways);

                av.setText(pl.name.isEmpty() ? "常" : pl.name.substring(0, 1));
                name.setText(pl.name);
                badge.setText("常驻");
                Prefs.Alarm first = pl.alarms.get(0);
                String s = Util.fmt(first.min);
                if (first.label != null && !first.label.isEmpty()) s += " · " + first.label;
                if (pl.alarms.size() > 1) s += " · 共 " + pl.alarms.size() + " 个";
                sub.setText(s);

                sw.setOnCheckedChangeListener(null);
                sw.setChecked(pl.enabled);
                sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                    public void onCheckedChanged(CompoundButton btn, boolean checked) {
                        Prefs.get(MainActivity.this).setPlaceEnabled(pl.id, checked);
                        Scheduler.refresh(MainActivity.this);
                        bind();
                        Toast.makeText(MainActivity.this,
                                checked ? "「" + pl.name + "」已开启，常驻生效"
                                        : "「" + pl.name + "」已关闭，不再响",
                                Toast.LENGTH_SHORT).show();
                    }
                });
                llRows.addView(row);
            }
            llPlaces.addView(card);
        }
    }

    private boolean inList(List<Prefs.Place> list, String id) {
        for (Prefs.Place pl : list) {
            if (pl.id.equals(id)) return true;
        }
        return false;
    }

    /** 主页卡片按钮：当前 WiFi 还没被任何地点认领 → 选一个地点（或新建）把当前 WiFi 记进去 */
    private void pickPlaceForCurrentWifi() {
        final String ssid = WifiHelper.ssid(this);
        if (ssid == null) {
            Toast.makeText(this, "现在读不到 WiFi：先连上要记的 WiFi，并允许定位权限再点",
                    Toast.LENGTH_LONG).show();
            return;
        }
        final Prefs p = Prefs.get(this);
        final List<Prefs.Place> list = p.places();
        final List<String> items = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            Prefs.Place pl = list.get(i);
            String info = pl.alarms.size() > 1
                    ? pl.alarms.size() + " 个闹钟"
                    : Util.fmt(pl.min);
            String gname = pl.groupId == null || pl.groupId.isEmpty()
                    ? "常驻" : p.groupName(pl.groupId);
            items.add(pl.name + "  ·  " + gname + "  ·  " + info);
        }
        items.add("＋ 新建一个地点…");

        Util.chooseList(this, "「" + ssid + "」是哪里？",
                "选一个地点，以后连上这个 WiFi 就按它的闹钟响",
                items, "", new Util.OnItem() {
                    public void on(int which) {
                        if (which == list.size()) {
                            promptNewPlace(ssid);
                            return;
                        }
                        Prefs.Place pl = list.get(which);
                        p.addSsidToPlace(pl.id, ssid);
                        p.setLocManual(pl.id);
                        Scheduler.refresh(MainActivity.this);
                        bind();
                        Toast.makeText(MainActivity.this,
                                "已记住：连上「" + ssid + "」就算「" + pl.name + "」",
                                Toast.LENGTH_LONG).show();
                    }
                });
    }

    /** 新建地点：输入标签名 → 选时间滚轮 → 写提醒文字（可留空），并把当前 WiFi 记进去 */
    private void promptNewPlace(final String ssid) {
        Util.promptText(this, "新建地点", "给这个地点起个标签名，如 父母家 / 出差酒店",
                "", false, new Util.OnText() {
                    public void on(String name) {
                        if (name == null || name.trim().isEmpty()) return;
                        final Prefs p = Prefs.get(MainActivity.this);
                        if (p.nameTaken(name, null)) {
                            Toast.makeText(MainActivity.this, "已经有叫「" + name + "」的地点了",
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        List<Prefs.Group> gs = p.groups();
                        String gid = gs.isEmpty() ? "" : gs.get(0).id;
                        final Prefs.Place pl = p.addPlace(name, 7 * 60, gid);
                        final String alarmId = pl.alarms.get(0).id;
                        if (ssid != null) p.addSsidToPlace(pl.id, ssid);
                        if (!gid.isEmpty()) p.setManualGroup(gid, pl.id);
                        Scheduler.refresh(MainActivity.this);
                        bind();

                        Util.pickTime(MainActivity.this, pl.name + " · 第一个闹钟时间", pl.min,
                                new Util.OnTime() {
                                    public void on(final int min) {
                                        Prefs.get(MainActivity.this).updateAlarm(pl.id, alarmId, min, "");
                                        Scheduler.refresh(MainActivity.this);
                                        bind();
                                        Util.promptText(MainActivity.this, "提醒文字（可留空）",
                                                "响铃时显示，比如 起床 / 带伞 / 吃药", "", true,
                                                new Util.OnText() {
                                                    public void on(String text) {
                                                        Prefs.get(MainActivity.this)
                                                                .updateAlarm(pl.id, alarmId, min, text);
                                                        Scheduler.refresh(MainActivity.this);
                                                        bind();
                                                        Toast.makeText(MainActivity.this,
                                                                "已创建「" + pl.name + "」",
                                                                Toast.LENGTH_SHORT).show();
                                                    }
                                                });
                                    }
                                });
                    }
                });
    }

    /** 响铃自检：10 秒后真响一次，不动明天的安排（用来验证权限是否够） */
    private void testRing() {
        try {
            AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
            if (am == null) return;
            Prefs p = Prefs.get(this);
            Intent i = new Intent(this, WakeReceiver.class);
            i.setAction("com.dz.smartalarm.TEST");
            i.putExtra("place_id", p.place(p.loc()).id);
            i.putExtra("alarm_id", "test");
            i.putExtra("alarm_label", "响铃自检（测试）");
            i.putExtra("alarm_min", -1);
            PendingIntent pi = PendingIntent.getBroadcast(this, 3001, i,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            long at = System.currentTimeMillis() + 10000L;
            try {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            } catch (Throwable t) {
                am.set(AlarmManager.RTC_WAKEUP, at, pi);
            }
            Toast.makeText(this, "10 秒后响铃，现在可以锁屏；测完点「关闭闹钟」",
                    Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            Toast.makeText(this, "设测试闹钟失败", Toast.LENGTH_SHORT).show();
        }
    }

    private String tomorrowKey() {
        Calendar t = Calendar.getInstance();
        t.add(Calendar.DAY_OF_YEAR, 1);
        return Util.dayKey(t);
    }

    private void bind() {
        Prefs p = Prefs.get(this);

        long at = p.nextAt();
        if (at > 0 && at < System.currentTimeMillis()) {
            tvTime.setText("--:--");
            tvSub.setText("已过时间，正在重算…");
        } else {
            tvTime.setText(p.nextText());
            tvSub.setText(p.nextSub());
        }

        String ssid = WifiHelper.ssid(this);
        Prefs.Match match = p.matchPlace(ssid);

        bindActive(Scheduler.activePlaces(this), match, ssid, p);

        boolean needCard;
        if (ssid == null) needCard = !p.anySsidSaved();
        else needCard = (match == null);
        if (needCard) {
            cardSetup.setVisibility(View.VISIBLE);
            if (ssid == null) {
                tvSetupNow.setText("现在读不到 WiFi。请到常去的地点连上 WiFi，并允许「位置信息」权限，再回来点这个按钮。");
            } else {
                tvSetupNow.setText("当前 WiFi 是「" + ssid + "」。如果这是某个常去地点的 WiFi，点下面按钮认领它 —— 带 2、3、-5G 的同类名称会自动认出来，也可以之后在设置里手动加别的 WiFi 名。");
            }
        } else {
            cardSetup.setVisibility(View.GONE);
        }

        bindTonight();

        Set<String> rest = p.restDays();
        if (rest.isEmpty()) {
            tvRest.setText("没有休息日 · 到点正常响");
        } else {
            StringBuilder sb = new StringBuilder("休息日（不响）：");
            int n = 0;
            for (String d : rest) {
                if (n > 0) sb.append("、");
                sb.append(d.length() >= 10 ? d.substring(5) : d);
                n++;
                if (n >= 8) { sb.append(" …"); break; }
            }
            tvRest.setText(sb.toString());
        }
        boolean restTomorrow = p.isRest(tomorrowKey());
        swRest.setOnCheckedChangeListener(null);
        swRest.setChecked(restTomorrow);
        swRest.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton btn, boolean checked) {
                Prefs pp = Prefs.get(MainActivity.this);
                String k = tomorrowKey();
                if (checked) pp.addRestDay(k);
                else pp.removeRestDay(k);
                Scheduler.refresh(MainActivity.this);
                bind();
                Toast.makeText(MainActivity.this,
                        checked ? "已开启明天休息：全部闹钟不响" : "已关闭明天休息：闹钟正常响", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void startKeeper() {
        try {
            Intent s = new Intent(this, AlarmService.class);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(s);
            else startService(s);
        } catch (Throwable ignored) { }
    }

    private void askPermissions() {
        if (Build.VERSION.SDK_INT < 23) return;
        List<String> need = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            need.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                != PackageManager.PERMISSION_GRANTED) {
            need.add("android.permission.POST_NOTIFICATIONS");
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.NEARBY_WIFI_DEVICES")
                != PackageManager.PERMISSION_GRANTED) {
            need.add("android.permission.NEARBY_WIFI_DEVICES");
        }
        if (!need.isEmpty()) {
            try {
                requestPermissions(need.toArray(new String[0]), 100);
            } catch (Throwable ignored) { }
        }
    }
}
