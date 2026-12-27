package com.hutch.netprobe;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.telephony.TelephonyManager;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

/** 采集当前链路信息：运营商、网络类型、公网出口 IP、机型 */
public class NetInfo {

    public static String deviceName() {
        String m = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER;
        String d = Build.MODEL == null ? "" : Build.MODEL;
        return (m + " " + d).trim() + " / Android " + Build.VERSION.RELEASE;
    }

    public static String netType(Context ctx) {
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            Network n = cm.getActiveNetwork();
            if (n == null) return "无网络";
            NetworkCapabilities nc = cm.getNetworkCapabilities(n);
            if (nc == null) return "未知";
            if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "Wi-Fi";
            if (nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return "有线以太网";
            if (nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                return "移动数据 " + cellularGen(ctx);
            }
            if (nc.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return "VPN";
            return "其他";
        } catch (Throwable t) {
            return "未知";
        }
    }

    private static String cellularGen(Context ctx) {
        try {
            TelephonyManager tm = (TelephonyManager) ctx.getSystemService(Context.TELEPHONY_SERVICE);
            int t = tm.getDataNetworkType();
            switch (t) {
                case TelephonyManager.NETWORK_TYPE_NR: return "5G";
                case TelephonyManager.NETWORK_TYPE_LTE: return "4G";
                case TelephonyManager.NETWORK_TYPE_UMTS:
                case TelephonyManager.NETWORK_TYPE_HSDPA:
                case TelephonyManager.NETWORK_TYPE_HSUPA:
                case TelephonyManager.NETWORK_TYPE_HSPA:
                case TelephonyManager.NETWORK_TYPE_HSPAP:
                case TelephonyManager.NETWORK_TYPE_EVDO_0:
                case TelephonyManager.NETWORK_TYPE_EVDO_A:
                case TelephonyManager.NETWORK_TYPE_EVDO_B:
                    return "3G";
                case TelephonyManager.NETWORK_TYPE_EDGE:
                case TelephonyManager.NETWORK_TYPE_GPRS:
                case TelephonyManager.NETWORK_TYPE_CDMA:
                case TelephonyManager.NETWORK_TYPE_1xRTT:
                    return "2G";
                default:
                    return "移动网络";
            }
        } catch (Throwable t) {
            return "移动网络";
        }
    }

    public static String carrier(Context ctx) {
        try {
            TelephonyManager tm = (TelephonyManager) ctx.getSystemService(Context.TELEPHONY_SERVICE);
            String op = tm.getNetworkOperatorName();
            if (op != null && op.trim().length() > 0) return op.trim();
        } catch (Throwable ignored) {
        }
        return "未知";
    }

    /** 公网出口 IP，优先国内接口 */
    public static String publicIp() {
        String a = httpGetText("https://myip.ipip.net", 6000);
        if (a != null) {
            int i = a.indexOf("IP");
            String s = a.trim();
            // 形如：当前 IP：1.2.3.4  来自于：中国 广东 中山  电信
            String[] parts = s.split("\\s+");
            for (String p : parts) {
                if (p.matches("\\d{1,3}(\\.\\d{1,3}){3}")) {
                    return p + "  " + s.replaceAll(".*来自于：", "").trim();
                }
            }
            if (s.length() > 0 && s.length() < 120) return s;
        }
        String b = httpGetText("https://api.ipify.org", 6000);
        if (b != null) return b.trim();
        return "获取失败";
    }

    private static String httpGetText(String url, int timeoutMs) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(timeoutMs);
            c.setReadTimeout(timeoutMs);
            c.setRequestProperty("User-Agent", "NetProbe/1.0");
            if (c.getResponseCode() != 200) return null;
            BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            int lines = 0;
            while ((line = br.readLine()) != null && lines++ < 5) sb.append(line).append(' ');
            br.close();
            String s = sb.toString().trim();
            return s.length() == 0 ? null : s;
        } catch (Throwable t) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
