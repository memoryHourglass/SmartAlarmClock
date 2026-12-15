package com.dz.smartalarm;

import android.content.Context;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;

import java.util.Locale;
import java.util.regex.Pattern;

public class WifiHelper {

    /**
     * 一个 WiFi 拆成多个 SSID 时，尾巴无非是编号或频段：
     * 例：HomeWiFi / HomeWiFi2 / HomeWiFi3 / HomeWiFi-5G / HomeWiFi_2.4G。
     * 只认数字（1~2 位）和频段标记 —— 尾巴是「Guest」这类文字的（如 HomeWiFiGuest）不剥，也就不会被误认。
     */
    private static final Pattern TAIL_ONE = Pattern.compile(
            "(?i)[-_ ]?(?:2\\.4g|5g|24g|\\d{1,2})$");

    public static String ssid(Context c) {
        try {
            WifiManager wm = (WifiManager) c.getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            if (wm == null) return null;
            WifiInfo info = wm.getConnectionInfo();
            if (info == null) return null;
            String s = info.getSSID();
            if (s == null) return null;
            s = s.trim();
            if (s.length() > 1 && s.startsWith("\"") && s.endsWith("\"")) {
                s = s.substring(1, s.length() - 1);
            }
            if (s.isEmpty()) return null;
            if (s.contains("<unknown")) return null;
            if (s.equalsIgnoreCase("0x")) return null;
            return s;
        } catch (Throwable t) {
            return null;
        }
    }

    private static String norm(String s) {
        if (s == null) return "";
        String t = s.trim().toLowerCase(Locale.US);
        if (t.length() > 1 && t.startsWith("\"") && t.endsWith("\"")) {
            t = t.substring(1, t.length() - 1).trim();
        }
        return t;
    }

    /** 反复剥掉结尾的编号/频段，剩下「基名」。剥到空就停，免得把名字剥没了。 */
    private static String base(String s) {
        String t = s;
        for (int i = 0; i < 3; i++) {
            java.util.regex.Matcher m = TAIL_ONE.matcher(t);
            if (!m.find()) break;
            String cut = t.substring(0, m.start()).trim();
            if (cut.isEmpty()) break;
            t = cut;
        }
        return t;
    }

    /**
     * 当前 WiFi 是否属于某个已保存的名字。
     * 剥掉编号/频段后比基名：「HomeWiFi」「HomeWiFi2」「HomeWiFi-5G」算同一组。
     * 但「HomeWiFiGuest」剥不动，基名不同，不会被误认。
     */
    public static boolean match(String cur, String saved) {
        String a = norm(cur);
        String b = norm(saved);
        if (a.isEmpty() || b.isEmpty()) return false;
        if (a.equals(b)) return true;
        String ba = base(a);
        String bb = base(b);
        return !ba.isEmpty() && ba.equals(bb);
    }
}
