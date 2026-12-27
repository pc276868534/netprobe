package com.hutch.netprobe;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/** HTTP 多线程下载/上传测速 + TCP 握手延迟，兼容 Ookla 的 307 跳转 */
public class SpeedEngine {

    public static final int DEFAULT_THREADS = 8;

    /** 实时速率回调（Mbps） */
    public interface Sample {
        void onRate(double mbps);
    }

    /** TCP 握手往返，3 次取最小，单位 ms */
    public static double tcpRttMs(String host, int port) {
        long best = Long.MAX_VALUE;
        int ok = 0;
        for (int i = 0; i < 3; i++) {
            Socket s = new Socket();
            try {
                long t0 = System.nanoTime();
                s.connect(new InetSocketAddress(host, port), 4000);
                long dt = System.nanoTime() - t0;
                if (dt < best) best = dt;
                ok++;
            } catch (Throwable ignored) {
            } finally {
                try { s.close(); } catch (Throwable ignored) { }
            }
        }
        return ok == 0 ? -1 : best / 1e6;
    }

    /** 多次握手，返回抖动（标准差，ms） */
    public static double jitterMs(String host, int port, int times) {
        List<Double> list = new ArrayList<Double>();
        for (int i = 0; i < times; i++) {
            Socket s = new Socket();
            try {
                long t0 = System.nanoTime();
                s.connect(new InetSocketAddress(host, port), 4000);
                list.add((System.nanoTime() - t0) / 1e6);
            } catch (Throwable ignored) {
            } finally {
                try { s.close(); } catch (Throwable ignored) { }
            }
        }
        if (list.size() < 2) return -1;
        double sum = 0;
        for (double d : list) sum += d;
        double avg = sum / list.size();
        double var = 0;
        for (double d : list) var += (d - avg) * (d - avg);
        return Math.sqrt(var / list.size());
    }

    public static double downloadMbps(final String url, final int threads,
                                      final double warmupSec, final double measureSec,
                                      final Sample cb) {
        final AtomicLong total = new AtomicLong(0);
        final AtomicBoolean running = new AtomicBoolean(true);
        final List<HttpURLConnection> conns =
                Collections.synchronizedList(new ArrayList<HttpURLConnection>());
        ExecutorService ex = Executors.newFixedThreadPool(threads);

        for (int i = 0; i < threads; i++) {
            ex.submit(new Runnable() {
                public void run() {
                    HttpURLConnection c = null;
                    try {
                        c = open(url, "NetProbe/2.0");
                        conns.add(c);
                        InputStream in = c.getInputStream();
                        byte[] buf = new byte[64 * 1024];
                        while (running.get()) {
                            int n = in.read(buf);
                            if (n < 0) break;
                            total.addAndGet(n);
                        }
                        try { in.close(); } catch (Throwable ignored) { }
                    } catch (Throwable ignored) {
                    } finally {
                        if (c != null) try { c.disconnect(); } catch (Throwable ignored) { }
                    }
                }
            });
        }

        return measure(total, warmupSec, measureSec, cb, new Runnable() {
            public void run() {
                running.set(false);
                synchronized (conns) {
                    for (HttpURLConnection c : conns) {
                        try { c.disconnect(); } catch (Throwable ignored) { }
                    }
                }
                ex.shutdownNow();
            }
        });
    }

    public static double uploadMbps(final String url, final int threads,
                                    final double warmupSec, final double measureSec,
                                    final Sample cb) {
        final AtomicLong total = new AtomicLong(0);
        final AtomicBoolean running = new AtomicBoolean(true);
        final List<HttpURLConnection> conns =
                Collections.synchronizedList(new ArrayList<HttpURLConnection>());
        ExecutorService ex = Executors.newFixedThreadPool(threads);

        for (int i = 0; i < threads; i++) {
            ex.submit(new Runnable() {
                public void run() {
                    HttpURLConnection c = null;
                    try {
                        c = open(url, "NetProbe/2.0");
                        c.setRequestMethod("POST");
                        c.setDoOutput(true);
                        c.setChunkedStreamingMode(64 * 1024);
                        c.setRequestProperty("Content-Type", "application/octet-stream");
                        conns.add(c);

                        OutputStream os = c.getOutputStream();
                        byte[] buf = new byte[64 * 1024];
                        new Random().nextBytes(buf);
                        int k = 0;
                        while (running.get()) {
                            os.write(buf);
                            if ((++k & 7) == 0) os.flush();
                            total.addAndGet(buf.length);
                        }
                        try { os.flush(); os.close(); } catch (Throwable ignored) { }
                    } catch (Throwable ignored) {
                    } finally {
                        if (c != null) try { c.disconnect(); } catch (Throwable ignored) { }
                    }
                }
            });
        }

        return measure(total, warmupSec, measureSec, cb, new Runnable() {
            public void run() {
                running.set(false);
                synchronized (conns) {
                    for (HttpURLConnection c : conns) {
                        try { c.disconnect(); } catch (Throwable ignored) { }
                    }
                }
                ex.shutdownNow();
            }
        });
    }

    /** 统一计时：预热后取稳定段均值，期间每 200ms 回调瞬时速率 */
    private static double measure(AtomicLong total, double warmupSec, double measureSec,
                                  Sample cb, Runnable stop) {
        int warmTicks = (int) Math.round(warmupSec * 5);
        int totalTicks = warmTicks + (int) Math.round(measureSec * 5);

        long prevBytes = 0;
        long b0 = 0;
        long t0 = 0;

        for (int i = 1; i <= totalTicks; i++) {
            try { Thread.sleep(200); } catch (InterruptedException ignored) { }
            long b = total.get();
            double inst = (b - prevBytes) * 8.0 / 0.2 / 1e6;
            prevBytes = b;
            if (cb != null) {
                try { cb.onRate(inst); } catch (Throwable ignored) { }
            }
            if (i == warmTicks) {
                b0 = b;
                t0 = System.nanoTime();
            }
        }
        long b1 = total.get();
        long t1 = System.nanoTime();

        stop.run();

        double sec = (t1 - t0) / 1e9;
        if (sec <= 0.2) return -1;
        return (b1 - b0) * 8.0 / sec / 1e6;
    }

    /** 发起请求并自动跟随 301/302/303/307/308（含 http→https） */
    private static HttpURLConnection open(String url, String ua) throws IOException {
        String cur = url;
        for (int i = 0; i < 4; i++) {
            HttpURLConnection c = (HttpURLConnection) new URL(cur).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(8000);
            c.setReadTimeout(6000);
            c.setUseCaches(false);
            c.setRequestProperty("User-Agent", ua);
            int code = c.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null) throw new IOException("redirect without location");
                cur = new URL(new URL(cur), loc).toString();
                continue;
            }
            if (code >= 400) {
                c.disconnect();
                throw new IOException("HTTP " + code);
            }
            return c;
        }
        throw new IOException("too many redirects");
    }

    public static String hostOf(String url) {
        try {
            return new URL(url).getHost();
        } catch (Throwable t) {
            return null;
        }
    }

    public static int portOf(String url) {
        try {
            URL u = new URL(url);
            if (u.getPort() > 0) return u.getPort();
            return "https".equalsIgnoreCase(u.getProtocol()) ? 443 : 80;
        } catch (Throwable t) {
            return 443;
        }
    }
}
