package com.hutch.netprobe;

import java.util.Locale;

/** 生成邮件正文 HTML 与 Excel（xlsx）附件：三个项目各自一张表 */
public class Report {

    public static String subject(TestResult r) {
        StringBuilder sb = new StringBuilder("NetProbe 测速报告 ");
        sb.append(r.timestamp).append(" | ").append(r.netType).append(" | ").append(r.carrier);
        if (r.pSt && r.st != null && r.st.ok()) {
            sb.append(" | 网页版 ").append(fmt(r.st.dl)).append("/").append(fmt(r.st.ul)).append("Mbps");
        }
        return sb.toString();
    }

    // ================= 邮件正文 =================

    public static String html(TestResult r) {
        StringBuilder sb = new StringBuilder();
        sb.append("<html><body style=\"margin:0;padding:18px;font-family:-apple-system,'PingFang SC','Microsoft YaHei',Arial;font-size:13px;color:#222;background:#fff\">");
        sb.append("<h2 style=\"margin:0 0 4px;font-size:19px;color:#0b5fff\">NetProbe 网络测速报告</h2>");
        sb.append("<p style=\"margin:0 0 14px;font-size:11px;color:#8a9099\">")
                .append(esc(r.timestamp)).append("　").append(esc(r.netType)).append("　")
                .append(esc(r.carrier)).append("　出口 ").append(esc(r.ip)).append("</p>");

        sb.append("<table cellspacing=\"0\" cellpadding=\"5\" style=\"border-collapse:collapse;font-size:12px;margin-bottom:6px\">");
        row2(sb, "设备", r.device);
        row2(sb, "主节点", r.mainNode);
        sb.append("</table>");

        if (r.pSt) {
            sb.append("<h3 style=\"font-size:14px;margin:18px 0 8px;color:#1f3864\">项目一　Speedtest 网页版</h3>");
            TestResult.StResult st = r.st;
            sb.append("<table cellspacing=\"0\" cellpadding=\"7\" style=\"border-collapse:collapse;font-size:12px;width:100%\">");
            sb.append("<tr style=\"background:#0b5fff;color:#fff\">")
                    .append("<th align=\"left\">服务器</th><th align=\"left\">运营商</th>")
                    .append("<th align=\"right\">下载 Mbps</th><th align=\"right\">上传 Mbps</th>")
                    .append("<th align=\"right\">Ping ms</th><th align=\"left\">状态</th></tr>");
            sb.append("<tr>");
            if (st == null) {
                sb.append("<td colspan=\"6\" style=\"color:#c62828\">未执行或执行失败</td>");
            } else {
                td(sb, st.server.length() > 0 ? st.server : "-", "left");
                td(sb, st.isp.length() > 0 ? st.isp : "-", "left");
                td(sb, st.dl >= 0 ? fmt(st.dl) : "-", "right");
                td(sb, st.ul >= 0 ? fmt(st.ul) : "-", "right");
                td(sb, st.ping >= 0 ? fmt(st.ping) : "-", "right");
                td(sb, st.ok() ? "OK" : ("失败: " + (st.err == null ? "未知" : st.err)),
                        st.ok() ? "left" : "left style=\"color:#c62828\"");
            }
            sb.append("</tr></table>");
            if (st != null && st.url != null && st.url.length() > 0) {
                sb.append("<p style=\"font-size:11px;color:#8a9099;margin:6px 0 0\">结果页：<a href=\"")
                        .append(esc(st.url)).append("\" style=\"color:#0b5fff\">").append(esc(st.url)).append("</a></p>");
            }
        }

        if (r.pNodes) {
            sb.append("<h3 style=\"font-size:14px;margin:20px 0 8px;color:#1f3864\">项目二　多节点测速</h3>");
            sb.append("<table cellspacing=\"0\" cellpadding=\"7\" style=\"border-collapse:collapse;font-size:12px;width:100%\">");
            sb.append("<tr style=\"background:#0b5fff;color:#fff\">")
                    .append("<th align=\"left\">城市</th><th align=\"left\">运营商</th><th align=\"left\">站点</th>")
                    .append("<th align=\"right\">延迟 ms</th><th align=\"right\">下载 Mbps</th>")
                    .append("<th align=\"right\">上传 Mbps</th><th align=\"right\">抖动 ms</th>")
                    .append("<th align=\"left\">状态</th></tr>");
            for (TestResult.SiteResult s : r.sites) {
                sb.append("<tr>");
                td(sb, nz(s.city), "left");
                td(sb, nz(s.isp), "left");
                td(sb, nz(s.name) + (s.main ? "　★主节点" : ""), "left");
                td(sb, s.rttMs >= 0 ? fmtInt(s.rttMs) : "-", "right");
                td(sb, s.dl >= 0 ? fmt(s.dl) : "-", "right");
                td(sb, s.ul >= 0 ? fmt(s.ul) : "N/A", "right");
                td(sb, s.jitter >= 0 ? fmtInt(s.jitter) : "-", "right");
                td(sb, s.ok() ? "OK" : ("失败: " + (s.err == null ? "未知" : s.err)),
                        s.ok() ? "left" : "left style=\"color:#c62828\"");
                sb.append("</tr>");
            }
            sb.append("</table>");
            sb.append("<p style=\"font-size:11px;color:#8a9099;margin:6px 0 0\">延迟为 TCP 握手 RTT；★ 为自动优选的最快节点，其余节点只测下载。内地镜像站不提供上传，上传需自建节点。</p>");
        }

        if (r.pPing) {
            sb.append("<h3 style=\"font-size:14px;margin:20px 0 8px;color:#1f3864\">项目三　Ping 检测</h3>");
            sb.append("<table cellspacing=\"0\" cellpadding=\"7\" style=\"border-collapse:collapse;font-size:12px;width:100%\">");
            sb.append("<tr style=\"background:#333;color:#fff\">")
                    .append("<th align=\"left\">目标</th><th align=\"left\">来源</th>")
                    .append("<th align=\"right\">丢包 %</th><th align=\"right\">最小 ms</th>")
                    .append("<th align=\"right\">平均 ms</th><th align=\"right\">最大 ms</th>")
                    .append("<th align=\"right\">抖动 ms</th><th align=\"left\">状态</th></tr>");
            for (TestResult.PingResult p : r.pings) {
                sb.append("<tr>");
                td(sb, nz(p.target), "left");
                td(sb, nz(p.source), "left");
                td(sb, p.loss >= 0 ? fmtInt(p.loss) : "-", "right");
                td(sb, p.min >= 0 ? String.valueOf(p.min) : "-", "right");
                td(sb, p.avg >= 0 ? String.valueOf(p.avg) : "-", "right");
                td(sb, p.max >= 0 ? String.valueOf(p.max) : "-", "right");
                td(sb, p.mdev >= 0 ? String.valueOf(p.mdev) : "-", "right");
                td(sb, p.ok() ? "OK" : ("失败: " + (p.err == null ? "超时" : p.err)),
                        p.ok() ? "left" : "left style=\"color:#c62828\"");
                sb.append("</tr>");
            }
            sb.append("</table>");
        }

        sb.append("<p style=\"font-size:11px;color:#a0a6ae;margin-top:22px\">附件为 Excel，按项目分三张工作表；本邮件由 NetProbe 自动发送。</p>");
        sb.append("<p style=\"font-size:11px;color:#c0c6cf;margin:4px 0 0\">© 2026 Power by JasonLiang</p>");
        sb.append("</body></html>");
        return sb.toString();
    }

    // ================= Excel =================

    public static byte[] xlsx(TestResult r) throws Exception {
        XlsxWriter wb = new XlsxWriter();

        // 一张表装三个项目，纵向分区，不分 sheet
        XlsxWriter.Sheet s = wb.addSheet("测速报告");
        s.widths(26, 12, 22, 30, 12, 14, 14, 12, 18).span(8);
        s.title("NetProbe 测速报告");
        s.sub("测试时间：" + r.timestamp + "　｜　设备：" + r.device + "　｜　"
                + r.netType + " / " + r.carrier + "　｜　出口 IP：" + r.ip);
        s.freezeTop(2);
        s.blank();

        // ---------- 项目一 ----------
        s.block("①　Speedtest 网页版测速");
        TestResult.StResult st = r.st;
        String way, server, page, status1;
        Object dl1 = "-", ul1 = "-", pg1 = "-", jt1 = "-";
        if (!r.pSt) {
            way = "本次未勾选";
            server = "-";
            page = "-";
            status1 = "未执行";
        } else if (st == null) {
            way = "网页自动化（speedtest.net）";
            server = "-";
            page = "-";
            status1 = "失败: 未返回结果";
        } else {
            way = (st.note != null && st.note.length() > 0)
                    ? st.note : "网页自动化（speedtest.net 网页版）";
            server = nz(st.server);
            page = nz(st.url);
            if (st.dl > 0) dl1 = dbl(st.dl);
            if (st.ul >= 0) ul1 = dbl(st.ul);
            if (st.ping >= 0) pg1 = dbl(st.ping);
            if (st.jitter > 0) jt1 = dbl(st.jitter);
            status1 = st.err == null ? "OK" : "失败: " + st.err;
        }
        s.kv("测试方式", way);
        s.kv("服务器", server);
        s.kv("结果页面", page);
        s.kv("下载 Mbps", dl1);
        s.kv("上传 Mbps", ul1);
        s.kv("Ping ms", pg1);
        s.kv("抖动 ms", jt1);
        s.kv("状态", status1);
        s.note("说明：由 APK 内隐藏 WebView 打开 speedtest.net 网页版，等官方选定服务器后自动点击 GO 并读取官方结果，"
                + "与手工在浏览器测速等价；若 100 秒内网页版未出数，会自动改用同一批 Ookla 官方节点做协议直测，"
                + "并在「测试方式」注明来源，保证一定有结果。");
        s.blank();

        // ---------- 项目二 ----------
        s.block("②　多节点测速（澳门 → 各城市 / 运营商）");
        s.head("排名", "城市", "运营商", "站点", "延迟 ms", "下载 Mbps", "上传 Mbps", "抖动 ms", "状态");
        int rank = 0;
        double bestDl = -1;
        String bestName = "";
        int okCnt = 0;
        for (TestResult.SiteResult sr : r.sites) {
            rank++;
            if (sr.ok()) {
                okCnt++;
                if (sr.dl > bestDl) {
                    bestDl = sr.dl;
                    bestName = nz(sr.city) + "·" + nz(sr.name);
                }
            }
            Object ulv;
            if (sr.ul >= 0) ulv = dbl(sr.ul);
            else if (sr.canUpload) ulv = "失败";
            else ulv = "无端点";
            s.row(rank, nz(sr.city), nz(sr.isp), nz(sr.name) + (sr.main ? " ★" : ""),
                    sr.rttMs >= 0 ? Integer.valueOf((int) Math.round(sr.rttMs)) : "-",
                    sr.dl >= 0 ? dbl(sr.dl) : "-",
                    ulv,
                    sr.jitter >= 0 ? Integer.valueOf((int) Math.round(sr.jitter)) : "-",
                    sr.ok() ? "OK" : ("失败: " + (sr.err == null ? "未知" : sr.err)));
        }
        s.blank();
        if (r.pNodes) {
            s.stat("节点 " + r.sites.size() + " 个，成功 " + okCnt + " 个，失败 " + (r.sites.size() - okCnt)
                    + " 个　｜　" + (bestDl >= 0 ? ("最快 " + bestName + " " + fmt(bestDl) + " Mbps") : "无成功节点")
                    + (r.mainNode.length() > 0 ? "　｜　主节点 " + r.mainNode : ""));
            s.note("说明：★ 为自动优选的最快节点（完整测上下行）。延迟为 TCP 三次握手 RTT，不受 ICMP 封禁影响。"
                    + "「无端点」表示该节点只提供下载文件、没有上传接收端（内地公开镜像多为此类）；"
                    + "要测指定城市 / 运营商的上行，按 README 自建节点或部署 LibreSpeed 后端后填写上传 URL。");
        } else {
            s.stat("本次未勾选「多节点测速」，未执行");
        }
        s.blank();

        // ---------- 项目三 ----------
        s.block("③　Ping 检测（节点 IP / 自定义目标）");
        s.head("目标", "来源", "丢包 %", "最小 ms", "平均 ms", "最大 ms", "抖动 ms", "状态");
        int okPing = 0;
        for (TestResult.PingResult p : r.pings) {
            if (p.ok()) okPing++;
            s.row(nz(p.target), nz(p.source),
                    p.loss >= 0 ? Integer.valueOf((int) Math.round(p.loss)) : "-",
                    p.min >= 0 ? Long.valueOf(p.min) : "-",
                    p.avg >= 0 ? Long.valueOf(p.avg) : "-",
                    p.max >= 0 ? Long.valueOf(p.max) : "-",
                    p.mdev >= 0 ? Long.valueOf(p.mdev) : "-",
                    p.ok() ? "OK" : ("失败: " + (p.err == null ? "超时" : p.err)));
        }
        s.blank();
        if (r.pPing) {
            s.stat("目标 " + r.pings.size() + " 个，通 " + okPing + " 个，不通 " + (r.pings.size() - okPing)
                    + " 个　｜　" + (okPing == r.pings.size() ? "全部可达" : "存在不可达"));
            s.note("说明：「节点」来源为本次勾选的测速节点主机名，用于确认 ICMP 可达性；「自定义」来源为设置里填写的 Ping 目标。"
                    + "部分节点或运营商封禁 ICMP，会出现丢包 100% 但 TCP 延迟正常的情况，属预期。");
        } else {
            s.stat("本次未勾选「Ping 检测」，未执行");
        }
        s.blank();
        s.note("© 2026 Power by JasonLiang　·　NetProbe 4.4　·　本表由 APK 本地生成，可直接导出或邮件发送");

        return wb.toBytes();
    }

    public static String fileName(TestResult r) {
        String t = r.timestamp.replaceAll("[^0-9]", "");
        if (t.length() > 14) t = t.substring(0, 14);
        return "netprobe_" + t + ".xlsx";
    }

    public static String plainSummary(TestResult r) {
        StringBuilder sb = new StringBuilder();
        if (r.pSt && r.st != null) {
            sb.append("网页版 ").append(r.st.ok() ? fmt(r.st.dl) + " / " + fmt(r.st.ul) + " Mbps" : "失败").append("\n");
        }
        for (TestResult.SiteResult s : r.sites) {
            sb.append(nz(s.city)).append(" ").append(nz(s.name)).append("  ");
            sb.append(s.ok() ? (fmt(s.dl) + " Mbps / " + fmtInt(s.rttMs) + " ms") : "失败");
            sb.append("\n");
        }
        for (TestResult.PingResult p : r.pings) {
            sb.append("ping ").append(nz(p.target)).append("  ");
            sb.append(p.ok() ? (p.avg + " ms") : "超时");
            sb.append("\n");
        }
        return sb.toString();
    }

    // ---- helpers ----

    private static Double dbl(double v) {
        return v >= 0 ? Double.valueOf(v) : null;
    }

    private static void row2(StringBuilder sb, String k, String v) {
        if (v == null || v.length() == 0) return;
        sb.append("<tr><td style=\"color:#8a9099;padding-right:14px;white-space:nowrap\">").append(esc(k)).append("</td>")
                .append("<td>").append(esc(v)).append("</td></tr>");
    }

    private static void td(StringBuilder sb, String v, String align) {
        sb.append("<td align=\"").append(align).append("\" style=\"border-bottom:1px solid #eef1f6\">")
                .append(esc(v == null ? "" : v)).append("</td>");
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static String fmt(double v) {
        if (v < 0) return "-";
        return String.format(Locale.US, "%.2f", v);
    }

    private static String fmtInt(double v) {
        if (v < 0) return "-";
        return String.valueOf(Math.round(v));
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
