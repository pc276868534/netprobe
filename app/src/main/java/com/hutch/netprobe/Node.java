package com.hutch.netprobe;

/** 测速节点。kind: ookla=标准 Ookla 节点(下载+上传)；http=普通 HTTP 下载；custom=自建 */
public class Node {
    public String id;
    public String region;   // 国家/地区，如 澳门 / 香港 / 中国
    public String city;     // 城市，如 北京
    public String isp;      // 运营商/机构
    public String name;     // 节点名
    public String dlUrl;
    public String ulUrl;
    public int distanceKm = -1;
    public boolean builtin;
    public String kind = "http";

    public Node() {
    }

    public Node(String id, String region, String city, String isp, String name,
                String dlUrl, String ulUrl, String kind) {
        this.id = id;
        this.region = region;
        this.city = city;
        this.isp = isp;
        this.name = name;
        this.dlUrl = dlUrl;
        this.ulUrl = ulUrl;
        this.kind = kind;
    }

    public String label() {
        StringBuilder sb = new StringBuilder();
        if (region != null && region.length() > 0 && !region.equals(city)) sb.append(region);
        if (city != null && city.length() > 0) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(city);
        }
        if (isp != null && isp.length() > 0) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(isp);
        }
        if (name != null && name.length() > 0 && !name.equals(isp)) {
            if (sb.length() > 0) sb.append(" ");
            sb.append(name);
        }
        return sb.length() == 0 ? "节点" : sb.toString();
    }

    public boolean hasUpload() {
        return ulUrl != null && ulUrl.trim().length() > 0;
    }

    public String serialize() {
        return esc(id) + "|" + esc(region) + "|" + esc(city) + "|" + esc(isp) + "|"
                + esc(name) + "|" + esc(dlUrl) + "|" + esc(ulUrl) + "|" + esc(kind);
    }

    public static Node deserialize(String line) {
        String[] p = line.split("\\|", -1);
        if (p.length < 8) return null;
        Node n = new Node(unesc(p[0]), unesc(p[1]), unesc(p[2]), unesc(p[3]),
                unesc(p[4]), unesc(p[5]), unesc(p[6]), unesc(p[7]));
        n.builtin = false;
        return n;
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("|", "\\p").replace("\n", "\\n");
    }

    private static String unesc(String s) {
        if (s == null) return "";
        return s.replace("\\n", "\n").replace("\\p", "|").replace("\\\\", "\\");
    }
}
