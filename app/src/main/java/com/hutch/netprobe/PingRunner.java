package com.hutch.netprobe;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 调用系统 ping 命令并解析 min/avg/max/mdev 与丢包率 */
public class PingRunner {

    private static final Pattern P_LOSS = Pattern.compile("([0-9]+(?:\\.[0-9]+)?)%\\s*packet loss");
    /** 兼容 iputils 的 min/avg/max/mdev 与 toybox 的 min/avg/max（无 mdev） */
    private static final Pattern P_RTT = Pattern.compile(
            "=\\s*([0-9.]+)/([0-9.]+)/([0-9.]+)(?:/([0-9.]+))?\\s*ms");

    public static TestResult.PingResult ping(String target, int count) {
        TestResult.PingResult r = new TestResult.PingResult();
        r.target = target;

        String out = exec(new String[]{
                "/system/bin/ping", "-c", String.valueOf(count), "-i", "0.2", "-W", "2", target
        }, 20000);

        if (out == null || out.indexOf("packet loss") < 0) {
            out = exec(new String[]{
                    "/system/bin/ping", "-c", String.valueOf(count), "-W", "2", target
            }, 30000);
        }

        if (out == null || out.trim().length() == 0) {
            r.err = "无输出";
            return r;
        }

        Matcher ml = P_LOSS.matcher(out);
        if (ml.find()) {
            try { r.loss = Double.parseDouble(ml.group(1)); } catch (Throwable ignored) { }
        }

        Matcher mr = P_RTT.matcher(out);
        if (mr.find()) {
            try {
                r.min = Math.round(Double.parseDouble(mr.group(1)));
                r.avg = Math.round(Double.parseDouble(mr.group(2)));
                r.max = Math.round(Double.parseDouble(mr.group(3)));
                if (mr.group(4) != null) {
                    r.mdev = Math.round(Double.parseDouble(mr.group(4)));
                }
            } catch (Throwable ignored) { }
        }

        if (r.loss < 0) {
            r.err = "解析失败";
        } else if (r.avg < 0) {
            r.err = r.loss >= 100 ? "全部超时" : "无 RTT";
        }
        return r;
    }

    private static String exec(String[] cmd, int timeoutMs) {
        Process p = null;
        try {
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.redirectErrorStream(true);
            p = pb.start();

            StringBuilder sb = new StringBuilder();
            BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line;

            long deadline = System.currentTimeMillis() + timeoutMs;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
                if (System.currentTimeMillis() > deadline) {
                    try { p.destroy(); } catch (Throwable ignored) { }
                    break;
                }
            }
            p.waitFor(2, TimeUnit.SECONDS);
            return sb.toString();
        } catch (Throwable t) {
            return null;
        } finally {
            if (p != null) {
                try { p.destroy(); } catch (Throwable ignored) { }
            }
        }
    }
}
