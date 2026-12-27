package com.hutch.netprobe;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 与 Speedtest 官方同一套节点发现机制：
 * GET https://www.speedtest.net/api/js/servers 返回按地理位置排序的节点，
 * 每个节点的 upload.php 同目录下即有 download 端点，延迟用 TCP 握手测。
 */
public class OoklaApi {

    private static final String API = "https://www.speedtest.net/api/js/servers?engine=js&limit=";
    private static final Pattern OBJ = Pattern.compile("\\{[^{}]*\\}");
    private static final Pattern KV = Pattern.compile("\"([a-z_]+)\"\\s*:\\s*\"([^\"]*)\"");

    /** 拉取距离最近的节点；失败返回空列表 */
    public static List<Node> fetch(int limit) {
        List<Node> out = new ArrayList<Node>();
        String body = get(API + limit);
        if (body == null || body.length() < 10) return out;

        Matcher m = OBJ.matcher(body);
        while (m.find()) {
            String o = m.group();
            String url = kv(o, "url");
            String id = kv(o, "id");
            if (url == null || id == null) continue;

            String city = kv(o, "name");
            String country = kv(o, "country");
            String sponsor = kv(o, "sponsor");
            String dist = kv(o, "distance");

            String base;
            try {
                URL u = new URL(url);
                int port = u.getPort() > 0 ? u.getPort() : 8080;
                base = u.getProtocol() + "://" + u.getHost() + ":" + port;
            } catch (Throwable t) {
                continue;
            }

            Node n = new Node(
                    "ok_" + id,
                    country == null ? "" : country,
                    city == null ? "" : city,
                    sponsor == null ? "" : sponsor,
                    sponsor == null ? "" : sponsor,
                    base + "/speedtest/download?size=25000000",
                    base + "/speedtest/upload.php",
                    "ookla");
            n.builtin = true;
            if (dist != null) {
                try { n.distanceKm = Math.round(Float.parseFloat(dist)); } catch (Throwable ignored) { }
            }
            out.add(n);
        }
        return out;
    }

    private static String kv(String obj, String key) {
        Matcher m = KV.matcher(obj);
        while (m.find()) {
            if (key.equals(m.group(1))) {
                try {
                    return URLDecoder.decode(m.group(2).replace("\\/", "/"), "UTF-8");
                } catch (Throwable t) {
                    return m.group(2).replace("\\/", "/");
                }
            }
        }
        return null;
    }

    private static String get(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(12000);
            c.setRequestProperty("User-Agent",
                    "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36");
            c.setRequestProperty("Referer", "https://www.speedtest.net/");
            c.setRequestProperty("Accept", "application/json");
            if (c.getResponseCode() != 200) return null;
            BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
            return sb.toString();
        } catch (Throwable t) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
