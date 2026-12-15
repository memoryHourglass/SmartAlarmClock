package com.dz.smartalarm;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Set;

public class Scheduler {

    public static final int REQ_WAKE = 1001;
    public static final int REQ_SHOW = 1002;
    public static final int REQ_ALARM_BASE = 1100;
    public static final int MAX_ALARM_SLOTS = 32;
    public static final int REQ_SNOOZE = 1300;
    public static final int REQ_TICK_1 = 2001;
    public static final int REQ_TICK_2 = 2002;
    public static final String ACTION_WAKE = "com.dz.smartalarm.WAKE";
    public static final String ACTION_TICK = "com.dz.smartalarm.TICK";

    /**
     * 算出今晚所有「生效中」的地点：
     * - 每个互斥组各自只取一个生效地点（手动锁定 > WiFi 命中 > 上次生效 > 默认 > 组内第一个）
     * - 所有启用的「常驻」地点全部生效
     * 不同互斥组之间、以及常驻地点，全部并存。
     */
    public static List<Prefs.Place> activePlaces(Context c) {
        Prefs p = Prefs.get(c);
        List<Prefs.Place> places = p.places();
        List<Prefs.Place> out = new ArrayList<>();
        String ssid = p.auto() ? WifiHelper.ssid(c) : null;
        Prefs.Match match = (ssid == null) ? null : p.matchPlace(ssid);
        String did = p.defaultPlaceId();

        for (Prefs.Group g : p.groups()) {
            List<Prefs.Place> members = new ArrayList<>();
            for (Prefs.Place pl : places) {
                if (g.id.equals(pl.groupId)) members.add(pl);
            }
            if (members.isEmpty()) continue;

            String chosen = "";
            // 1) 手动锁定（12 小时内）
            String manual = p.manualPlaceInGroup(g.id);
            if (!manual.isEmpty() && inGroup(members, manual)) chosen = manual;

            // 2) WiFi 命中这个组里的某个地点
            if (chosen.isEmpty() && match != null && g.id.equals(match.place.groupId)
                    && inGroup(members, match.place.id)) {
                chosen = match.place.id;
            }

            // 3) 上次生效且仍在组里
            if (chosen.isEmpty()) {
                String last = p.getActiveInGroup(g.id);
                if (!last.isEmpty() && inGroup(members, last)) chosen = last;
            }

            // 4) 默认地点在这个组里
            if (chosen.isEmpty() && inGroup(members, did)) chosen = did;

            // 5) 组内第一个
            if (chosen.isEmpty()) chosen = members.get(0).id;

            p.setActiveInGroup(g.id, chosen);
            Prefs.Place active = find(places, chosen);
            if (active != null) out.add(active);
        }

        // 常驻地点：启用的全部生效
        for (Prefs.Place pl : places) {
            if (pl.groupId == null || pl.groupId.isEmpty()) {
                if (pl.enabled) out.add(pl);
            }
        }
        return out;
    }

    private static boolean inGroup(List<Prefs.Place> members, String id) {
        if (id == null || id.isEmpty()) return false;
        for (Prefs.Place pl : members) {
            if (pl.id.equals(id)) return true;
        }
        return false;
    }

    private static Prefs.Place find(List<Prefs.Place> list, String id) {
        for (Prefs.Place pl : list) {
            if (pl.id.equals(id)) return pl;
        }
        return null;
    }

    /** 当前所有生效地点的 id 串，用来判断「生效组合」有没有变化 */
    public static String activeSig(Context c) {
        StringBuilder sb = new StringBuilder();
        for (Prefs.Place pl : activePlaces(c)) {
            if (sb.length() > 0) sb.append(',');
            sb.append(pl.id);
        }
        return sb.toString();
    }

    /** 兼容旧调用：返回第一个生效地点（没有就默认地点） */
    public static String resolveLoc(Context c) {
        List<Prefs.Place> ap = activePlaces(c);
        if (!ap.isEmpty()) return ap.get(0).id;
        return Prefs.get(c).defaultPlace().id;
    }

    /** 找出某个闹钟从 now 起、跳过休息日后的下一次触发时间 */
    private static long nextTrigger(Calendar now, int min, Set<String> rest) {
        for (int i = 0; i < 120; i++) {
            Calendar day = (Calendar) now.clone();
            day.add(Calendar.DAY_OF_YEAR, i);
            if (rest.contains(Util.dayKey(day))) continue;
            Calendar t = (Calendar) day.clone();
            t.set(Calendar.HOUR_OF_DAY, min / 60);
            t.set(Calendar.MINUTE, min % 60);
            t.set(Calendar.SECOND, 0);
            t.set(Calendar.MILLISECOND, 0);
            if (t.getTimeInMillis() <= now.getTimeInMillis() + 2000L) continue;
            return t.getTimeInMillis();
        }
        return -1;
    }

    /** 全量重算：所有生效地点（各互斥组一个 + 常驻）的全部闹钟都排进系统闹钟 */
    public static void refresh(Context c) {
        Context app = c.getApplicationContext();
        Prefs p = Prefs.get(app);
        AlarmManager am = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        // 贪睡中不要覆盖
        if (p.nextSub().startsWith("贪睡") && p.nextAt() > System.currentTimeMillis() + 30000L) {
            AlarmService.notifyChanged(app);
            return;
        }

        List<Prefs.Place> active = activePlaces(app);
        StringBuilder sigSb = new StringBuilder();
        for (Prefs.Place pl : active) {
            if (sigSb.length() > 0) sigSb.append(',');
            sigSb.append(pl.id);
        }
        p.setActiveSig(sigSb.toString());

        Set<String> rest = p.restDays();
        Calendar now = Calendar.getInstance();

        // 先撤销旧的闹钟槽位（贪睡用独立 requestCode，不受影响）
        for (int s = 0; s < MAX_ALARM_SLOTS; s++) {
            try {
                am.cancel(slotPi(app, s, null, null, null, -1));
            } catch (Throwable ignored) { }
        }

        long bestAt = -1;
        String bestLabel = "";
        String bestPlaceId = "";
        String bestPlaceName = "";
        int scheduled = 0;
        boolean exact = true;
        int slot = 0;

        for (Prefs.Place place : active) {
            if (slot >= MAX_ALARM_SLOTS) break;
            List<Prefs.Alarm> alarms = new ArrayList<>(place.alarms);
            for (Prefs.Alarm a : alarms) {
                if (slot >= MAX_ALARM_SLOTS) break;
                if (a.min < 0 || a.min > 1439) continue;
                long at = nextTrigger(now, a.min, rest);
                if (at < 0) continue;

                PendingIntent pi = slotPi(app, slot, place.id, a.id, a.label, a.min);
                try {
                    AlarmManager.AlarmClockInfo info = new AlarmManager.AlarmClockInfo(at, showPi(app));
                    am.setAlarmClock(info, pi);
                } catch (Throwable t) {
                    exact = false;
                    try {
                        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
                    } catch (Throwable t2) {
                        try { am.set(AlarmManager.RTC_WAKEUP, at, pi); } catch (Throwable ignored) { }
                    }
                }
                slot++;
                scheduled++;
                if (bestAt < 0 || at < bestAt) {
                    bestAt = at;
                    bestLabel = a.label == null ? "" : a.label;
                    bestPlaceId = place.id;
                    bestPlaceName = place.name;
                }
            }
        }

        if (bestAt < 0) {
            p.setNext(0, "--:--", "近期都是休息日");
            armTicks(app);
            AlarmService.notifyChanged(app);
            return;
        }

        // 保存一个代表地点，供轮询/提示兜底使用
        if (!bestPlaceId.isEmpty()) p.setLoc(bestPlaceId);

        Calendar bestDay = Calendar.getInstance();
        bestDay.setTimeInMillis(bestAt);
        String sub = Util.dayLabel(bestDay) + " · " + bestPlaceName;
        if (bestLabel != null && !bestLabel.isEmpty()) sub = sub + " · " + bestLabel;
        if (!exact) sub = sub + "（未获精确闹钟权限）";
        p.setNext(bestAt, Util.hhmm(bestAt), sub);
        armTicks(app);
        AlarmService.notifyChanged(app);
    }

    /**
     * 每天两个自愈检查点：21:30 确认今晚睡哪、05:10 醒来前复核。
     * 这两条同样是 AlarmManager 里的系统闹钟记录 —— App 进程被杀也照样触发，
     * 触发时重算位置并重排真闹钟，等于把「被杀了就永远错」补上。
     */
    public static void armTicks(Context c) {
        Context app = c.getApplicationContext();
        AlarmManager am = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        armAt(am, app, 21 * 60 + 30, REQ_TICK_1);
        armAt(am, app, 5 * 60 + 10, REQ_TICK_2);
    }

    private static void armAt(AlarmManager am, Context app, int minutes, int req) {
        Calendar t = Calendar.getInstance();
        t.set(Calendar.HOUR_OF_DAY, minutes / 60);
        t.set(Calendar.MINUTE, minutes % 60);
        t.set(Calendar.SECOND, 0);
        t.set(Calendar.MILLISECOND, 0);
        long at = t.getTimeInMillis();
        if (at <= System.currentTimeMillis() + 5000L) at += 24L * 3600 * 1000;

        Intent i = new Intent(app, TickReceiver.class);
        i.setAction(ACTION_TICK);
        PendingIntent pi = PendingIntent.getBroadcast(app, req, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        } catch (Throwable t2) {
            try { am.set(AlarmManager.RTC_WAKEUP, at, pi); } catch (Throwable ignored) { }
        }
    }

    public static void snooze(Context c, int minutes) {
        Context app = c.getApplicationContext();
        Prefs p = Prefs.get(app);
        AlarmManager am = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        long at = System.currentTimeMillis() + minutes * 60000L;

        String placeId = p.ringPlaceId();
        if (placeId.isEmpty() || !p.hasPlace(placeId)) placeId = p.loc();
        Intent i = new Intent(app, WakeReceiver.class);
        i.setAction(ACTION_WAKE);
        i.putExtra("place_id", placeId);
        i.putExtra("alarm_id", p.ringAlarmId());
        i.putExtra("alarm_min", p.ringMin());
        i.putExtra("alarm_label", p.ringLabel());
        PendingIntent pi = PendingIntent.getBroadcast(app, REQ_SNOOZE, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try {
            am.setAlarmClock(new AlarmManager.AlarmClockInfo(at, showPi(app)), pi);
        } catch (Throwable t) {
            try { am.set(AlarmManager.RTC_WAKEUP, at, pi); } catch (Throwable ignored) { }
        }
        p.setNext(at, Util.hhmm(at), "贪睡中，还能再睡 " + minutes + " 分钟");
        AlarmService.notifyChanged(app);
    }

    private static PendingIntent slotPi(Context c, int slot, String placeId,
                                        String alarmId, String label, int min) {
        Intent i = new Intent(c, WakeReceiver.class);
        i.setAction(ACTION_WAKE);
        if (placeId != null) {
            i.putExtra("place_id", placeId);
            i.putExtra("alarm_id", alarmId == null ? "" : alarmId);
            i.putExtra("alarm_label", label == null ? "" : label);
            i.putExtra("alarm_min", min);
        }
        return PendingIntent.getBroadcast(c, REQ_ALARM_BASE + slot, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    public static PendingIntent showPi(Context c) {
        Intent i = new Intent(c, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c, REQ_SHOW, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
