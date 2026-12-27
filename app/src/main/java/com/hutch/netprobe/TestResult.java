package com.hutch.netprobe;

import java.util.ArrayList;
import java.util.List;

/** 一次完整测试的结果 */
public class TestResult {

    public String timestamp = "";
    public String device = "";
    public String carrier = "";
    public String netType = "";
    public String ip = "";
    public double dlMain = -1;   // 主节点下载
    public double jitter = -1;   // 延迟抖动
    public String mainNode = "";

    public boolean pSt = false;       // 本次是否执行了「Speedtest 网页版」
    public boolean pNodes = false;    // 本次是否执行了「多节点测速」
    public boolean pPing = false;     // 本次是否执行了「Ping 检测」

    public StResult st;               // 项目一结果
    public List<SiteResult> sites = new ArrayList<SiteResult>();
    public List<PingResult> pings = new ArrayList<PingResult>();

    /** 项目一：Speedtest 网页版单次结果 */
    public static class StResult {
        public String server = "";
        public String isp = "";
        public String url = "";
        public double dl = -1;
        public double ul = -1;
        public double ping = -1;
        public double jitter = -1;
        public String err;
        public String note = "";

        public boolean ok() {
            return err == null && dl >= 0;
        }
    }

    /** 项目二：单个测速站点结果 */
    public static class SiteResult {
        public String city;
        public String isp;
        public String name;
        public double rttMs = -1;   // TCP 握手 RTT
        public double dl = -1;      // Mbps
        public double ul = -1;      // Mbps
        public double jitter = -1;  // ms
        public boolean main = false;
        public boolean canUpload = false;  // 该节点是否有上传端点
        public String err;          // 失败原因，null 表示成功

        public boolean ok() {
            return err == null && dl >= 0;
        }
    }

    /** 项目三：单个 ping 目标结果 */
    public static class PingResult {
        public String target;
        public String host = "";       // 解析到的主机
        public String source = "";     // 节点 / 自定义
        public double loss = -1;       // 0-100
        public long min = -1, avg = -1, max = -1, mdev = -1;
        public String err;

        public boolean ok() {
            return err == null && avg >= 0;
        }
    }
}
