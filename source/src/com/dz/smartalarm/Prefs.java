package com.dz.smartalarm;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class Prefs {

    public static final String DEFAULT_GROUP_ID = "g_sleep";
    public static final String DEFAULT_GROUP_NAME = "地点切换";

    /** 一个闹钟：时间 + 提醒文字（可为空） */
    public static class Alarm {
        public String id;
        public int min;
        public String label;

        public Alarm(String id, int min, String label) {
            this.id = id;
            this.min = min;
            this.label = label == null ? "" : label.trim();
        }
    }

    /** 互斥组：同组的地点只生效一个；不同组和常驻地点可以并存 */
    public static class Group {
        public String id;
        public String name;

        public Group(String id, String name) {
            this.id = id;
            this.name = name == null ? "" : name;
        }
    }

    /** 一个「地点」：标签名 + 多个闹钟 + 互斥组（空 = 常驻）+ WiFi 名单 */
    public static class Place {
        public String id;
        public String name;
        /** 第一个闹钟的时间，保留给旧逻辑/快捷显示 */
        public int min;
        /** "" = 常驻（始终生效）；否则属于某个互斥组 */
        public String groupId = "";
        public boolean enabled = true;
        public Set<String> ssids = new LinkedHashSet<>();
        public List<Alarm> alarms = new ArrayList<>();

        public Place(String id, String name, int min) {
            this.id = id;
            this.name = name;
            this.min = min;
        }

        /** 保证至少有一个闹钟，并按时间排好序 */
        public Place normalize() {
            if (alarms.isEmpty()) {
                alarms.add(new Alarm("a" + Long.toHexString(System.nanoTime()), min, ""));
            }
            sortAlarms(this);
            for (Alarm a : alarms) {
                if (a.id == null || a.id.isEmpty()) {
                    a.id = "a" + Long.toHexString(System.nanoTime());
                }
                if (a.label == null) a.label = "";
            }
            min = alarms.get(0).min;
            if (groupId == null) groupId = "";
            return this;
        }
    }

    /** WiFi 命中结果：命中了哪个地点、名单里哪个名字 */
    public static class Match {
        public Place place;
        public String ssid;
    }

    private static Prefs inst;
    private final SharedPreferences sp;

    public static synchronized Prefs get(Context c) {
        if (inst == null) inst = new Prefs(c.getApplicationContext());
        return inst;
    }

    private Prefs(Context c) {
        sp = c.getSharedPreferences("smart_alarm_cfg", Context.MODE_PRIVATE);
    }

    private static void sortAlarms(Place pl) {
        Collections.sort(pl.alarms, new Comparator<Alarm>() {
            public int compare(Alarm a, Alarm b) {
                if (a.min != b.min) return a.min - b.min;
                return 0;
            }
        });
    }

    // ==================== 互斥组 ====================

    public List<Group> groups() {
        List<Group> list = parseGroups(sp.getString("groups_v1", ""));
        if (list.isEmpty()) {
            list.add(new Group(DEFAULT_GROUP_ID, DEFAULT_GROUP_NAME));
            saveGroups(list);
        }
        return list;
    }

    public void saveGroups(List<Group> list) {
        try {
            JSONArray arr = new JSONArray();
            for (Group g : list) {
                JSONObject o = new JSONObject();
                o.put("id", g.id);
                o.put("name", g.name);
                arr.put(o);
            }
            sp.edit().putString("groups_v1", arr.toString()).apply();
        } catch (Throwable ignored) { }
    }

    private List<Group> parseGroups(String raw) {
        List<Group> list = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return list;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id", "");
                if (id.isEmpty()) continue;
                String name = o.optString("name", "互斥组");
                if (name == null || name.trim().isEmpty()) name = "互斥组";
                list.add(new Group(id, name));
            }
        } catch (Throwable ignored) { }
        return list;
    }

    public Group group(String id) {
        if (id == null || id.isEmpty()) return null;
        for (Group g : groups()) {
            if (g.id.equals(id)) return g;
        }
        return null;
    }

    public String groupName(String id) {
        Group g = group(id);
        return g == null ? "" : g.name;
    }

    public boolean groupNameTaken(String name, String exceptId) {
        if (name == null) return false;
        String t = name.trim();
        if (t.isEmpty()) return false;
        for (Group g : groups()) {
            if (exceptId != null && exceptId.equals(g.id)) continue;
            if (g.name.equalsIgnoreCase(t)) return true;
        }
        return false;
    }

    public Group addGroup(String name) {
        List<Group> list = groups();
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) n = "互斥组";
        Group g = new Group("g" + Long.toHexString(System.nanoTime()), n);
        list.add(g);
        saveGroups(list);
        return g;
    }

    public void renameGroup(String id, String name) {
        if (id == null || name == null || name.trim().isEmpty()) return;
        List<Group> list = groups();
        for (Group g : list) {
            if (g.id.equals(id)) g.name = name.trim();
        }
        saveGroups(list);
    }

    /** 删除互斥组：组内地点全部转为「常驻」，不会删掉地点和闹钟 */
    public boolean removeGroup(String id) {
        if (id == null || id.isEmpty()) return false;
        List<Group> list = groups();
        boolean removed = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(id)) {
                list.remove(i);
                removed = true;
                break;
            }
        }
        if (!removed) return false;
        saveGroups(list);
        List<Place> ps = places();
        for (Place pl : ps) {
            if (id.equals(pl.groupId)) pl.groupId = "";
        }
        savePlaces(ps);
        setActiveInGroup(id, "");
        setManualGroupRaw(id, "", 0);
        return true;
    }

    // ==================== 地点列表 ====================

    public List<Place> places() {
        List<Place> list = parse(sp.getString("places_v2", ""));
        if (list.isEmpty()) {
            list = migrateOld();
            savePlaces(list);
        }
        // 组 id 已不存在（被删）或还没迁移过：兜底为常驻/默认组
        List<Group> gs = groups();
        boolean changed = false;
        String firstGid = gs.isEmpty() ? "" : gs.get(0).id;
        for (Place pl : list) {
            if (!pl.groupId.isEmpty() && group(pl.groupId) == null) {
                pl.groupId = firstGid;
                changed = true;
            }
        }
        if (changed) savePlaces(list);
        return list;
    }

    public void savePlaces(List<Place> list) {
        try {
            JSONArray arr = new JSONArray();
            for (Place pl : list) {
                pl.normalize();
                JSONObject o = new JSONObject();
                o.put("id", pl.id);
                o.put("name", pl.name);
                o.put("min", pl.min);
                o.put("group", pl.groupId == null ? "" : pl.groupId);
                o.put("enabled", pl.enabled);
                JSONArray als = new JSONArray();
                for (Alarm a : pl.alarms) {
                    JSONObject ao = new JSONObject();
                    ao.put("id", a.id);
                    ao.put("min", a.min);
                    ao.put("label", a.label == null ? "" : a.label);
                    als.put(ao);
                }
                o.put("alarms", als);
                JSONArray ss = new JSONArray();
                for (String s : pl.ssids) {
                    if (s != null && !s.trim().isEmpty()) ss.put(s.trim());
                }
                o.put("ssids", ss);
                arr.put(o);
            }
            sp.edit().putString("places_v2", arr.toString()).apply();
        } catch (Throwable ignored) { }
    }

    private List<Place> parse(String raw) {
        List<Place> list = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return list;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id", "");
                if (id.isEmpty()) continue;
                String name = o.optString("name", "地点");
                if (name == null || name.trim().isEmpty()) name = "地点";
                int legacyMin = o.optInt("min", 7 * 60);
                Place pl = new Place(id, name, legacyMin);
                // 老版本没有 group 字段：放进默认互斥组（和以前“只有一个生效”一致）
                if (o.has("group")) pl.groupId = o.optString("group", "");
                else pl.groupId = DEFAULT_GROUP_ID;
                pl.enabled = o.optBoolean("enabled", true);
                JSONArray als = o.optJSONArray("alarms");
                if (als != null) {
                    for (int k = 0; k < als.length(); k++) {
                        JSONObject ao = als.optJSONObject(k);
                        if (ao == null) continue;
                        int m = ao.optInt("min", legacyMin);
                        if (m < 0 || m > 1439) continue;
                        String aid = ao.optString("id", "");
                        if (aid.isEmpty()) aid = "a" + Long.toHexString(System.nanoTime());
                        pl.alarms.add(new Alarm(aid, m, ao.optString("label", "")));
                    }
                }
                JSONArray ss = o.optJSONArray("ssids");
                if (ss != null) {
                    for (int j = 0; j < ss.length(); j++) {
                        String v = ss.optString(j, "").trim();
                        if (!v.isEmpty()) pl.ssids.add(v);
                    }
                }
                pl.normalize();
                list.add(pl);
            }
        } catch (Throwable ignored) { }
        return list;
    }

    /**
     * 首次安装的初始地点，以及旧版 home_* / dorm_* 配置的迁移。
     * 默认只给两个通用示例「家 07:00」「公司 08:00」（同属默认互斥组），名字、时间和 WiFi 都可改。
     */
    private List<Place> migrateOld() {
        boolean legacy = sp.contains("home_ssid") || sp.contains("home_ssids")
                || sp.contains("home_min") || sp.contains("dorm_ssid")
                || sp.contains("dorm_ssids") || sp.contains("dorm_min");
        List<Place> list = new ArrayList<>();
        Place home = new Place("home", "家", sp.getInt("home_min", 7 * 60));
        home.groupId = DEFAULT_GROUP_ID;
        home.ssids.addAll(names("home_ssids", "home_ssid"));
        home.normalize();
        Place company = new Place("dorm", "公司", sp.getInt("dorm_min", 8 * 60));
        company.groupId = DEFAULT_GROUP_ID;
        company.ssids.addAll(names("dorm_ssids", "dorm_ssid"));
        company.normalize();
        list.add(home);
        list.add(company);
        if (!sp.contains("default_place")) {
            sp.edit().putString("default_place", legacy ? "dorm" : "home").apply();
        }
        return list;
    }

    public List<Place> placesInGroup(String groupId) {
        List<Place> out = new ArrayList<>();
        for (Place pl : places()) {
            if (groupId != null && groupId.equals(pl.groupId)) out.add(pl);
        }
        return out;
    }

    /** 常驻地点（不属于任何互斥组，始终生效） */
    public List<Place> alwaysPlaces() {
        List<Place> out = new ArrayList<>();
        for (Place pl : places()) {
            if (pl.groupId == null || pl.groupId.isEmpty()) out.add(pl);
        }
        return out;
    }

    /** 取地点；id 找不到就回落到默认地点。永远不返回 null（列表至少保留一个地点） */
    public Place place(String id) {
        List<Place> list = places();
        if (id != null) {
            for (Place pl : list) {
                if (pl.id.equals(id)) return pl;
            }
        }
        String did = defaultPlaceId();
        for (Place pl : list) {
            if (pl.id.equals(did)) return pl;
        }
        return list.get(0);
    }

    public boolean hasPlace(String id) {
        if (id == null || id.isEmpty()) return false;
        for (Place pl : places()) {
            if (pl.id.equals(id)) return true;
        }
        return false;
    }

    public String defaultPlaceId() {
        String s = sp.getString("default_place", "");
        return s == null ? "" : s;
    }

    public void setDefaultPlaceId(String id) {
        sp.edit().putString("default_place", id == null ? "" : id).apply();
    }

    public Place defaultPlace() {
        List<Place> list = places();
        String did = defaultPlaceId();
        for (Place pl : list) {
            if (pl.id.equals(did)) return pl;
        }
        return list.get(0);
    }

    public boolean nameTaken(String name, String exceptId) {
        if (name == null) return false;
        String t = name.trim();
        if (t.isEmpty()) return false;
        for (Place pl : places()) {
            if (exceptId != null && exceptId.equals(pl.id)) continue;
            if (pl.name.equalsIgnoreCase(t)) return true;
        }
        return false;
    }

    public Place addPlace(String name, int min) {
        String gid = "";
        List<Group> gs = groups();
        if (!gs.isEmpty()) gid = gs.get(0).id;
        return addPlace(name, min, gid);
    }

    /** groupId 传 "" 表示常驻 */
    public Place addPlace(String name, int min, String groupId) {
        List<Place> list = places();
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) n = "新地点";
        Place pl = new Place("p" + Long.toHexString(System.nanoTime()), n, min);
        pl.groupId = groupId == null ? "" : groupId;
        pl.normalize();
        list.add(pl);
        if (defaultPlaceId().isEmpty() || !hasPlace(defaultPlaceId())) {
            setDefaultPlaceId(list.get(0).id);
        }
        savePlaces(list);
        return pl;
    }

    public boolean removePlace(String id) {
        List<Place> list = places();
        if (list.size() <= 1) return false;
        boolean wasDefault = id.equals(defaultPlaceId());
        boolean removed = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(id)) {
                list.remove(i);
                removed = true;
                break;
            }
        }
        if (!removed) return false;
        savePlaces(list);
        if (wasDefault || !hasPlace(defaultPlaceId())) {
            setDefaultPlaceId(list.get(0).id);
        }
        if (id.equals(loc())) {
            setLoc(defaultPlaceId());
        }
        if (id.equals(ringPlaceId())) {
            setRingInfo("", "", -1, "");
        }
        // 清理组生效记录里指向它的条目
        Map<String, String> am = activeMap();
        boolean dirty = false;
        for (Iterator<Map.Entry<String, String>> it = am.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, String> e = it.next();
            if (id.equals(e.getValue())) {
                it.remove();
                dirty = true;
            }
        }
        if (dirty) saveActiveMap(am);
        Map<String, String> mm = manualMap();
        for (Iterator<Map.Entry<String, String>> it = mm.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, String> e = it.next();
            if (id.equals(valuePlace(e.getValue()))) it.remove();
        }
        saveManualMap(mm);
        return true;
    }

    public void renamePlace(String id, String name) {
        if (name == null || name.trim().isEmpty()) return;
        List<Place> list = places();
        for (Place pl : list) {
            if (pl.id.equals(id)) pl.name = name.trim();
        }
        savePlaces(list);
    }

    public void setPlaceGroup(String placeId, String groupId) {
        List<Place> list = places();
        for (Place pl : list) {
            if (pl.id.equals(placeId)) {
                pl.groupId = groupId == null ? "" : groupId;
            }
        }
        savePlaces(list);
    }

    public void setPlaceEnabled(String placeId, boolean enabled) {
        List<Place> list = places();
        for (Place pl : list) {
            if (pl.id.equals(placeId)) pl.enabled = enabled;
        }
        savePlaces(list);
    }

    public void setPlaceMin(String id, int min) {
        List<Place> list = places();
        for (Place pl : list) {
            if (pl.id.equals(id)) {
                if (pl.alarms.isEmpty()) {
                    pl.alarms.add(new Alarm("a" + Long.toHexString(System.nanoTime()), min, ""));
                } else {
                    Alarm a = pl.alarms.get(0);
                    a.min = min;
                }
                pl.min = min;
            }
        }
        savePlaces(list);
    }

    // ==================== 地点下的多个闹钟 ====================

    public Alarm addAlarm(String placeId, int min, String label) {
        List<Place> list = places();
        Alarm created = new Alarm("a" + Long.toHexString(System.nanoTime()), min, label);
        for (Place pl : list) {
            if (pl.id.equals(placeId)) {
                pl.alarms.add(created);
                pl.normalize();
            }
        }
        savePlaces(list);
        return created;
    }

    public void updateAlarm(String placeId, String alarmId, int min, String label) {
        List<Place> list = places();
        for (Place pl : list) {
            if (!pl.id.equals(placeId)) continue;
            for (Alarm a : pl.alarms) {
                if (a.id.equals(alarmId)) {
                    a.min = min;
                    a.label = label == null ? "" : label.trim();
                    break;
                }
            }
            pl.normalize();
        }
        savePlaces(list);
    }

    /** 删除一个闹钟。只剩一个时不允许删（至少保留一个） */
    public boolean removeAlarm(String placeId, String alarmId) {
        List<Place> list = places();
        boolean removed = false;
        for (Place pl : list) {
            if (!pl.id.equals(placeId)) continue;
            if (pl.alarms.size() <= 1) return false;
            for (int i = 0; i < pl.alarms.size(); i++) {
                if (pl.alarms.get(i).id.equals(alarmId)) {
                    pl.alarms.remove(i);
                    removed = true;
                    break;
                }
            }
            pl.normalize();
        }
        if (removed) savePlaces(list);
        return removed;
    }

    // ==================== 每组当前生效地点 / 手动锁定 ====================

    private Map<String, String> activeMap() {
        Map<String, String> map = new LinkedHashMap<>();
        try {
            String raw = sp.getString("group_active", "");
            if (raw == null || raw.isEmpty()) return map;
            JSONObject o = new JSONObject(raw);
            Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String k = it.next();
                String v = o.optString(k, "");
                if (v != null && !v.isEmpty()) map.put(k, v);
            }
        } catch (Throwable ignored) { }
        return map;
    }

    private void saveActiveMap(Map<String, String> map) {
        try {
            JSONObject o = new JSONObject();
            for (Map.Entry<String, String> e : map.entrySet()) {
                if (e.getValue() != null && !e.getValue().isEmpty()) {
                    o.put(e.getKey(), e.getValue());
                }
            }
            sp.edit().putString("group_active", o.toString()).apply();
        } catch (Throwable ignored) { }
    }

    public String getActiveInGroup(String groupId) {
        if (groupId == null || groupId.isEmpty()) return "";
        String v = activeMap().get(groupId);
        return v == null ? "" : v;
    }

    public void setActiveInGroup(String groupId, String placeId) {
        if (groupId == null || groupId.isEmpty()) return;
        Map<String, String> m = activeMap();
        if (placeId == null || placeId.isEmpty()) m.remove(groupId);
        else m.put(groupId, placeId);
        saveActiveMap(m);
    }

    /** 手动锁定某个互斥组的生效地点（12 小时不被 WiFi 判断覆盖） */
    public void setManualGroup(String groupId, String placeId) {
        if (groupId == null || groupId.isEmpty() || placeId == null || placeId.isEmpty()) return;
        setActiveInGroup(groupId, placeId);
        setManualGroupRaw(groupId, placeId, System.currentTimeMillis() + 12L * 3600 * 1000);
        sp.edit().putString("loc", placeId).putLong("loc_ts", System.currentTimeMillis()).apply();
    }

    private String valuePlace(String v) {
        if (v == null || v.isEmpty()) return "";
        int p = v.indexOf('|');
        return p < 0 ? v : v.substring(0, p);
    }

    private Map<String, String> manualMap() {
        Map<String, String> map = new LinkedHashMap<>();
        try {
            String raw = sp.getString("group_manual", "");
            if (raw == null || raw.isEmpty()) return map;
            JSONObject o = new JSONObject(raw);
            Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String k = it.next();
                String v = o.optString(k, "");
                if (v != null && !v.isEmpty()) map.put(k, v);
            }
        } catch (Throwable ignored) { }
        return map;
    }

    private void saveManualMap(Map<String, String> map) {
        try {
            JSONObject o = new JSONObject();
            for (Map.Entry<String, String> e : map.entrySet()) {
                if (e.getValue() != null && !e.getValue().isEmpty()) {
                    o.put(e.getKey(), e.getValue());
                }
            }
            sp.edit().putString("group_manual", o.toString()).apply();
        } catch (Throwable ignored) { }
    }

    private void setManualGroupRaw(String groupId, String placeId, long until) {
        if (groupId == null || groupId.isEmpty()) return;
        Map<String, String> m = manualMap();
        if (placeId == null || placeId.isEmpty() || until <= 0) m.remove(groupId);
        else m.put(groupId, placeId + "|" + until);
        saveManualMap(m);
    }

    /** 该组手动锁定到期的地点 id，没有则返回 "" */
    public String manualPlaceInGroup(String groupId) {
        if (groupId == null || groupId.isEmpty()) return "";
        String v = manualMap().get(groupId);
        if (v == null || v.isEmpty()) return "";
        int p = v.indexOf('|');
        if (p < 0) return "";
        long until;
        try { until = Long.parseLong(v.substring(p + 1)); } catch (Throwable t) { return ""; }
        if (until < System.currentTimeMillis()) return "";
        String pid = v.substring(0, p);
        // 手动指定的地点必须还在这个组里才算数
        for (Place pl : places()) {
            if (pl.id.equals(pid) && groupId.equals(pl.groupId)) return pid;
        }
        return "";
    }

    // ==================== WiFi 名单（同一地点可匹配多个不同名字） ====================

    public void addSsidToPlace(String id, String ssid) {
        if (ssid == null || ssid.trim().isEmpty()) return;
        List<Place> list = places();
        for (Place pl : list) {
            if (pl.id.equals(id)) pl.ssids.add(ssid.trim());
        }
        savePlaces(list);
    }

    public void removeSsidFromPlace(String id, String ssid) {
        if (ssid == null) return;
        List<Place> list = places();
        for (Place pl : list) {
            if (pl.id.equals(id)) pl.ssids.remove(ssid);
        }
        savePlaces(list);
    }

    public void clearPlaceSsids(String id) {
        List<Place> list = places();
        for (Place pl : list) {
            if (pl.id.equals(id)) pl.ssids.clear();
        }
        savePlaces(list);
    }

    public boolean anySsidSaved() {
        for (Place pl : places()) {
            if (!pl.ssids.isEmpty()) return true;
        }
        return false;
    }

    /** 当前 WiFi 命中哪个地点（按地点顺序，先匹配到的算） */
    public Match matchPlace(String cur) {
        if (cur == null) return null;
        for (Place pl : places()) {
            for (String s : pl.ssids) {
                if (WifiHelper.match(cur, s)) {
                    Match m = new Match();
                    m.place = pl;
                    m.ssid = s;
                    return m;
                }
            }
        }
        return null;
    }

    // ---------- 旧版单名字段的读取与迁移 ----------

    private Set<String> names(String key, String oldKey) {
        Set<String> out = new LinkedHashSet<>();
        try {
            Set<String> s = sp.getStringSet(key, null);
            if (s != null) {
                for (String v : s) {
                    if (v != null && !v.trim().isEmpty()) out.add(v.trim());
                }
            }
        } catch (Throwable ignored) { }
        if (out.isEmpty()) {
            String old = sp.getString(oldKey, "");
            if (old != null && !old.trim().isEmpty()) {
                out.add(old.trim());
            }
        }
        return out;
    }

    // ==================== 其它设置 ====================

    public boolean auto() {
        return sp.getBoolean("auto", true);
    }

    public void setAuto(boolean v) {
        sp.edit().putBoolean("auto", v).apply();
    }

    public String loc() {
        String s = sp.getString("loc", "");
        return s == null ? "" : s;
    }

    public void setLoc(String loc) {
        sp.edit().putString("loc", loc == null ? "" : loc)
                .putLong("loc_ts", System.currentTimeMillis()).apply();
    }

    /** 手动指定地点（旧接口，作为全局手动锁定） */
    public void setLocManual(String loc) {
        long now = System.currentTimeMillis();
        sp.edit()
                .putString("loc", loc == null ? "" : loc)
                .putLong("loc_ts", now)
                .putLong("manual_until", now + 12L * 3600 * 1000)
                .apply();
        // 同步锁定它所在的互斥组
        for (Place pl : places()) {
            if (pl.id.equals(loc) && pl.groupId != null && !pl.groupId.isEmpty()) {
                setManualGroup(pl.groupId, loc);
                break;
            }
        }
    }

    public long manualUntil() {
        return sp.getLong("manual_until", 0);
    }

    /** 上次计算出的所有生效地点 id（用于检测变化） */
    public String activeSig() {
        String s = sp.getString("active_sig", "");
        return s == null ? "" : s;
    }

    public void setActiveSig(String sig) {
        sp.edit().putString("active_sig", sig == null ? "" : sig).apply();
    }

    public String nextText() {
        return sp.getString("next_text", "--:--");
    }

    public String nextSub() {
        return sp.getString("next_sub", "");
    }

    public long nextAt() {
        return sp.getLong("next_at", 0);
    }

    public void setNext(long at, String text, String sub) {
        sp.edit()
                .putLong("next_at", at)
                .putString("next_text", text)
                .putString("next_sub", sub)
                .apply();
    }

    // ==================== 当前正在响的闹钟信息 ====================

    public void setRingInfo(String placeId, String alarmId, int min, String label) {
        sp.edit()
                .putString("ring_place", placeId == null ? "" : placeId)
                .putString("ring_alarm", alarmId == null ? "" : alarmId)
                .putInt("ring_min", min)
                .putString("ring_label", label == null ? "" : label)
                .apply();
    }

    public String ringPlaceId() {
        String s = sp.getString("ring_place", "");
        return s == null ? "" : s;
    }

    public String ringAlarmId() {
        String s = sp.getString("ring_alarm", "");
        return s == null ? "" : s;
    }

    public int ringMin() {
        return sp.getInt("ring_min", -1);
    }

    public String ringLabel() {
        String s = sp.getString("ring_label", "");
        return s == null ? "" : s;
    }

    public Set<String> restDays() {
        String s = sp.getString("rest_days", "");
        Set<String> out = new LinkedHashSet<>();
        if (s != null && !s.isEmpty()) {
            for (String p : s.split(",")) {
                if (!p.isEmpty()) out.add(p);
            }
        }
        return out;
    }

    public void setRestDays(Set<String> days) {
        StringBuilder sb = new StringBuilder();
        for (String d : days) {
            if (sb.length() > 0) sb.append(',');
            sb.append(d);
        }
        sp.edit().putString("rest_days", sb.toString()).apply();
    }

    public boolean isRest(String dayKey) {
        return restDays().contains(dayKey);
    }

    /** 上次响铃界面怎么出来的：activity / overlay / none / 空=还没响过 */
    public String ringPath() {
        String s = sp.getString("ring_path", "");
        return s == null ? "" : s;
    }

    public void setRingPath(String v) {
        sp.edit().putString("ring_path", v == null ? "" : v).apply();
    }

    public void addRestDay(String dayKey) {
        Set<String> s = new LinkedHashSet<>(restDays());
        s.add(dayKey);
        setRestDays(s);
    }

    public void removeRestDay(String dayKey) {
        Set<String> s = new LinkedHashSet<>(restDays());
        s.remove(dayKey);
        setRestDays(s);
    }
    /** 首次启动引导是否已完成 */
    public boolean guideDone() {
        return sp.getBoolean("guide_done", false);
    }

    public void setGuideDone(boolean v) {
        sp.edit().putBoolean("guide_done", v).apply();
    }
}
