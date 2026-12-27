package com.hutch.netprobe;

import java.util.ArrayList;
import java.util.List;

/** 内置节点：港澳 Ookla 节点（下载+上传）+ 全国镜像站（下载） */
public class Nodes {

    private static final String MIRROR = "/ubuntu-releases/22.04/ubuntu-22.04.5-desktop-amd64.iso";

    public static List<Node> builtin() {
        List<Node> l = new ArrayList<Node>();

        // ---- 澳门本地（Ookla 协议，支持上传）----
        l.add(ookla("ctm-m", "澳门", "澳门", "CTM", "CTM Mobile", "speedtest2.macau.ctm.net", 8080));
        l.add(ookla("ctm-b", "澳门", "澳门", "CTM", "CTM Broadband", "speedtest6.macau.ctm.net", 8080));
        l.add(ookla("mtel", "澳门", "澳门", "MTel", "MTel", "mtelspeedtest2.cyberpig.tech", 8080));

        // ---- 香港（Ookla 协议，支持上传）----
        l.add(ookla("hk-pccw", "香港", "香港", "HKT", "Netvigator", "hkspeedtest.netvigator.com", 8080));
        l.add(ookla("hk-csl", "香港", "香港", "CSL", "CSL", "csl.hkspeedtest.com", 8080));
        l.add(ookla("hk-cmhk", "香港", "香港", "CMHK", "CMHK", "speedtest.hk.chinamobile.com", 8080));
        l.add(ookla("hk-3", "香港", "香港", "3HK", "Hutchison", "speedtest.three.com.hk", 8080));
        l.add(ookla("hk-hkbn", "香港", "香港", "HKBN", "HKBN", "speedtest21.hkbn.net", 8080));
        l.add(ookla("hk-smt", "香港", "香港", "SmarTone", "SmarTone", "kami.smartone.com", 8080));

        // ---- 内地镜像站（仅下载，2026-12 实测可用）----
        mirror(l, "bfsu", "中国", "北京", "教育网", "北外镜像", "mirrors.bfsu.edu.cn");
        mirror(l, "tuna", "中国", "北京", "教育网", "清华 TUNA", "mirrors.tuna.tsinghua.edu.cn");
        mirror(l, "sjtu", "中国", "上海", "教育网", "上海交大", "mirrors.sjtug.sjtu.edu.cn");
        mirror(l, "nju", "中国", "南京", "教育网", "南京大学", "mirrors.nju.edu.cn");
        mirror(l, "zju", "中国", "杭州", "教育网", "浙江大学", "mirrors.zju.edu.cn");
        mirror(l, "netease", "中国", "杭州", "多线", "网易镜像", "mirrors.163.com");
        mirror(l, "ustc", "中国", "合肥", "教育网", "中科大", "mirrors.ustc.edu.cn");
        mirror(l, "hust", "中国", "武汉", "教育网", "华中科大", "mirrors.hust.edu.cn");
        mirror(l, "hit", "中国", "哈尔滨", "教育网", "哈工大", "mirrors.hit.edu.cn");
        mirror(l, "xjtu", "中国", "西安", "教育网", "西安交大", "mirrors.xjtu.edu.cn");
        mirror(l, "sustech", "中国", "深圳", "教育网", "南方科大", "mirrors.sustech.edu.cn");
        mirror(l, "jlu", "中国", "长春", "教育网", "吉林大学", "mirrors.jlu.edu.cn");
        mirror(l, "huawei", "中国", "全国", "华为云 CDN", "华为云镜像", "mirrors.huaweicloud.com");

        // ---- 境外基准（支持上传）----
        // 注意：Cloudflare __down 的 bytes 上限约 75 MB，超过会返回 403，故用 50 MB。
        l.add(new Node("cf", "境外", "-", "Cloudflare", "Cloudflare",
                "https://speed.cloudflare.com/__down?bytes=50000000",
                "https://speed.cloudflare.com/__up", "http"));

        // ---- 内网自建（AIDLUX 上传端点，上下行都能测）----
        // 服务端脚本见 tools/aidlux/speedtest_server.py，默认监听 8001。
        // 注意：同一 Wi-Fi 下测的是内网吞吐，不等于宽带上行。请改成你自己的地址。
        l.add(new Node("lan-aidlux", "内网", "局域网", "AIDLUX", "AIDLUX 192.168.0.x",
                "http://192.168.0.x:8001/down?size=100000000",
                "http://192.168.0.x:8001/up", "http"));

        return l;
    }

    private static Node ookla(String id, String region, String city, String isp, String name,
                              String host, int port) {
        String base = "http://" + host + ":" + port;
        return new Node(id, region, city, isp, name,
                base + "/speedtest/download?size=25000000",
                base + "/speedtest/upload.php", "ookla");
    }

    private static void mirror(List<Node> l, String id, String region, String city,
                               String isp, String name, String host) {
        l.add(new Node(id, region, city, isp, name,
                "https://" + host + MIRROR, null, "http"));
    }

    public static String[] defaultSelectedIds() {
        // ctm-b / hk-pccw 走 Ookla 协议，cf 走 Cloudflare 公开端点，均为上下行；
        // lan-aidlux 是自建 AIDLUX 端点，保证「上传」一列一定有数（同一 Wi-Fi 才可达）。
        return new String[]{"ctm-b", "hk-pccw", "cf", "tuna", "lan-aidlux"};
    }

    public static final String[] defaultPingTargets = new String[]{
            "223.5.5.5", "119.29.29.29", "114.114.114.114",
            "180.76.76.76", "1.1.1.1", "8.8.8.8"
    };
}
