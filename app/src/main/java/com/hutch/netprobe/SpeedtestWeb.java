package com.hutch.netprobe;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.ConsoleMessage;
import android.webkit.GeolocationPermissions;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 项目一：用隐藏 WebView 打开 speedtest.net，自动点 GO，读官方结果。
 *
 * 4.2 实测结论（真页验证，不要再改回去）：
 * 1. 首页加载后前端会先做 "Finding optimal server..."，需要 geolocation 权限；
 *    WebView 若不回 onGeolocationPermissionsShowPrompt，该调用永远 pending，页面就永久卡在找服务器。
 * 2. 服务器选定（约 9-13 秒）后，button[aria-label*="start speed test"] 才可点；
 *    在此之前点击无效。所以点击必须"按时间重试"，不能点一次写死标记。
 * 3. 开测后该按钮消失，表盘 h1 出现数字；测速完成后页面**不跳 /result/**，
 *    而是在正文输出
 *    "Your download speed is 94.09, Your upload speed is 0.00, and your ping time ... is 12"
 *    中文版为"下载速度…上传速度…ping 时间…"。解析这句话比抓 .result-data-value 可靠。
 * 4. /run 与 /run?serverId= 都会被重定向回首页且不自动开测，不能当兜底。
 */
public class SpeedtestWeb {

    public interface Log {
        void onLog(String s);
    }

    /** 阶段进度（界面上实时显示） */
    public interface Progress {
        void onPhase(String s, double valueMbps);
    }

    public static class Result {
        public double dl = -1, ul = -1, ping = -1;
        public String server = "", isp = "", url = "", err = null, note = "";
        public boolean aborted = false;

        public boolean ok() {
            return err == null && dl > 0;
        }
    }

    private static final String UA =
            "Mozilla/5.0 (Linux; Android 13; SM-G991B) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/120.0.0.0 Mobile Safari/537.36";

    private static final String HOME = "https://www.speedtest.net/";

    /** 单轮探针：找按钮/找服务器/读表盘/读完成句 */
    private static final String JS_TICK =
            "(function(){"
                    + "function tx(e){return e?(e.textContent||'').replace(/\\s+/g,' ').trim():'';}"
                    + "var o={u:'',b:0,f:0,g:'',d:'',up:'',pg:'',done:0,sv:'',txt:''};"
                    + "try{o.u=location.href;}catch(e){}"
                    + "try{var bt=document.querySelector('button[aria-label*=\"start speed test\" i]');o.b=bt?1:0;}catch(e){}"
                    + "var txt='';try{txt=((document.body&&document.body.innerText)||'').replace(/\\s+/g,' ');}catch(e){}"
                    + "o.txt=txt.slice(0,200);"
                    + "o.f=/Finding optimal server|正在寻找最佳服务器|寻找最佳服务器/i.test(txt)?1:0;"
                    + "var arr=[],i,s;"
                    + "var gEl=document.querySelector('[class*=\"gauge-number\"],[class*=\"gauge\"] [class*=\"number\"],[class*=\"speed-text\"]');"
                    + "if(gEl){s=tx(gEl);if(/^[0-9]{1,4}(\\.[0-9]{1,2})?$/.test(s))arr.push(s);}"
                    + "if(!arr.length){var hs=document.querySelectorAll('h1');"
                    + "for(i=0;i<hs.length;i++){s=tx(hs[i]);if(/^[0-9]{1,4}(\\.[0-9]{1,2})?$/.test(s))arr.push(s);}}"
                    + "o.g=arr.join('|');"
                    + "var m=txt.match(/download speed is\\s*([0-9]+(?:\\.[0-9]+)?)/i);if(m)o.d=m[1];"
                    + "m=txt.match(/upload speed is\\s*([0-9]+(?:\\.[0-9]+)?)/i);if(m)o.up=m[1];"
                    + "m=txt.match(/ping[^0-9]{0,26}?([0-9]+(?:\\.[0-9]+)?)/i);if(m)o.pg=m[1];"
                    + "m=txt.match(/下载速度(?:为|是)?\\s*([0-9]+(?:\\.[0-9]+)?)/);if(m&&!o.d)o.d=m[1];"
                    + "m=txt.match(/上传速度(?:为|是)?\\s*([0-9]+(?:\\.[0-9]+)?)/);if(m&&!o.up)o.up=m[1];"
                    + "m=txt.match(/(?:ping ?时间|延迟)(?:为|是)?\\s*([0-9]+(?:\\.[0-9]+)?)/i);if(m&&!o.pg)o.pg=m[1];"
                    + "o.done=/(has completed|测试完成|已完成)/i.test(txt)?1:0;"
                    + "var re=/([A-Z\\u4e00-\\u9fa5][A-Za-z .&'+-\\u4e00-\\u9fa5]{1,26})\\s+(Hong Kong|Macau|Macao|澳门|香港)/g,mm,last='';"
                    + "while((mm=re.exec(txt))){var c=mm[1].trim();"
                    + "if(/Speedtest|Ookla|Unicom|Telecom|Mobile|China\\s*$/i.test(c)){re.lastIndex=mm.index+1;continue;}"
                    + "last=c+' '+mm[2];}"
                    + "if(last)o.sv=last;"
                    + "return JSON.stringify(o);})()";

    /** 点 GO（每轮可重复调用，失败返回原因） */
    private static final String JS_CLICK =
            "(function(){var b=document.querySelector('button[aria-label*=\"start speed test\" i]');"
                    + "if(!b)return 'NOBTN';"
                    + "try{b.scrollIntoView({block:'center'});}catch(e){}"
                    + "var r={width:0,height:0};try{r=b.getBoundingClientRect();}catch(e){}"
                    + "if(r.width<8||r.height<8)return 'SMALL '+Math.round(r.width)+'x'+Math.round(r.height);"
                    + "try{b.click();return 'OK '+Math.round(r.width)+'x'+Math.round(r.height);}catch(e){return 'ERR '+e;}})()";

    /** 关闭 cookie/隐私同意弹层 */
    private static final String JS_CONSENT =
            "(function(){var bs=document.querySelectorAll('button');"
                    + "for(var i=0;i<bs.length;i++){var t=(bs[i].textContent||'').trim();"
                    + "if(/^(Accept All|Accept all|同意全部|全部同意|Accept|同意|Agree)$/.test(t)){try{bs[i].click();return t;}catch(e){}}}"
                    + "return '';})()";

    public static Result run(final Activity act, final ViewGroup host, final Log log,
                             final Progress prog, final AtomicBoolean cancel) {
        final Result r = new Result();
        final Handler h = new Handler(Looper.getMainLooper());
        final CountDownLatch created = new CountDownLatch(1);
        final AtomicReference<WebView> ref = new AtomicReference<WebView>();
        final AtomicReference<String> pageErr = new AtomicReference<String>("");
        final AtomicReference<String> consoleErr = new AtomicReference<String>("");

        h.post(new Runnable() {
            public void run() {
                try {
                    WebView wv = new WebView(act);
                    WebSettings ws = wv.getSettings();
                    ws.setJavaScriptEnabled(true);
                    ws.setDomStorageEnabled(true);
                    ws.setDatabaseEnabled(true);
                    ws.setGeolocationEnabled(true);          // 关键：允许前端定位选服务器
                    ws.setJavaScriptCanOpenWindowsAutomatically(true);
                    ws.setSupportMultipleWindows(false);
                    ws.setUserAgentString(UA);
                    ws.setUseWideViewPort(true);
                    ws.setLoadWithOverviewMode(true);
                    ws.setCacheMode(WebSettings.LOAD_DEFAULT);
                    ws.setMediaPlaybackRequiresUserGesture(false);
                    ws.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
                    wv.setBackgroundColor(0xFF0A0F18);
                    wv.setAlpha(0.02f);

                    wv.setWebChromeClient(new WebChromeClient() {
                        @Override
                        public void onGeolocationPermissionsShowPrompt(String origin,
                                                                       GeolocationPermissions.Callback cb) {
                            // 不弹框，直接授权，否则页面会永久停在 "Finding optimal server..."
                            try { cb.invoke(origin, true, false); } catch (Throwable ignored) { }
                        }

                        @Override
                        public boolean onConsoleMessage(ConsoleMessage cm) {
                            if (cm != null && cm.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                                String m = cm.message();
                                if (m != null && consoleErr.get().length() == 0) {
                                    consoleErr.set(m.length() > 120 ? m.substring(0, 120) : m);
                                }
                            }
                            return true;
                        }
                    });

                    wv.setWebViewClient(new WebViewClient() {
                        @Override
                        public void onReceivedError(WebView v, int code, String desc, String url) {
                            if (pageErr.get().length() == 0) pageErr.set(desc + " (" + code + ")");
                        }

                        @Override
                        public boolean shouldOverrideUrlLoading(WebView v, String url) {
                            return false;
                        }
                    });

                    host.addView(wv, new ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                    wv.loadUrl(HOME);
                    ref.set(wv);
                } catch (Throwable t) {
                    r.err = "WebView 初始化失败: " + t;
                } finally {
                    created.countDown();
                }
            }
        });

        try {
            created.await(15, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
        }
        if (ref.get() == null) {
            if (r.err == null) r.err = "WebView 初始化超时";
            return r;
        }

        if (log != null) log.onLog("  打开 speedtest.net（已放行定位，供其选择最近服务器）");

        final long t0 = System.currentTimeMillis();
        final long deadline = t0 + 100000L;   // 硬上限 100 秒，含找服务器
        long lastClick = 0;
        long startedAt = 0;
        long lastLogAt = 0;
        long lastProgAt = 0;
        int clicks = 0;
        boolean started = false;
        boolean saidServer = false;
        String lastBtnState = "";
        String lastSig = "";
        int same = 0;

        try {
            while (System.currentTimeMillis() < deadline) {
                if (cancel != null && cancel.get()) {
                    r.aborted = true;
                    if (log != null) log.onLog("  已终止网页版测速");
                    break;
                }
                sleep(700);

                final long now = System.currentTimeMillis();
                final long el = (now - t0) / 1000;
                String json = eval(h, ref.get(), JS_TICK);
                if (json == null) continue;

                JSONObject o;
                try {
                    o = new JSONObject(json);
                } catch (Throwable t) {
                    continue;
                }

                boolean hasBtn = o.optInt("b", 0) == 1;
                boolean finding = o.optInt("f", 0) == 1;
                boolean doneTxt = o.optInt("done", 0) == 1;
                String gauge = o.optString("g", "");
                String sv = o.optString("sv", "");
                String u = o.optString("u", "");
                String dS = o.optString("d", "");
                String uS = o.optString("up", "");
                String pS = o.optString("pg", "");

                double dDl = parse(dS), dUl = parse(uS), dPg = parse(pS);

                if (u.indexOf("/result/") >= 0) r.url = u;
                if (sv.length() > 0) r.server = sv;

                // 表盘实时速度
                double live = -1;
                if (gauge.length() > 0) {
                    String first = gauge.split("\\|")[0];
                    live = parse(first);
                }

                // 三项数字只在「已完成」时采纳，避免测速中途误抓
                if (doneTxt) {
                    if (dDl > 0) r.dl = dDl;
                    if (uS.length() > 0 && dUl >= 0) r.ul = dUl;
                    if (pS.length() > 0 && dPg >= 0) r.ping = dPg;
                }

                // 开测判定：按钮消失即视为已开始
                if (!started && !hasBtn) {
                    started = true;
                    startedAt = now;
                    if (log != null) log.onLog("  已开测（GO 按钮消失，表盘开始跳数）");
                }

                // 找服务器完成提示
                if (!saidServer && sv.length() > 0 && finding == false) {
                    saidServer = true;
                    if (log != null) log.onLog("  已选服务器 " + sv);
                }

                // 完成判定：完成句 + 下载有值，连续两轮一致即收
                if (doneTxt && r.dl > 0) {
                    String sig = r.dl + "/" + r.ul + "/" + r.ping;
                    if (sig.equals(lastSig)) same++;
                    else {
                        same = 0;
                        lastSig = sig;
                    }
                    if (same >= 1) break;
                }

                // 点击策略：服务器找完 + 按钮在 + 距上次点击 ≥5s，最多 10 次
                if (!started && hasBtn && !finding && clicks < 10 && now - lastClick >= 5000) {
                    String rr = eval(h, ref.get(), JS_CLICK);
                    lastClick = now;
                    clicks++;
                    if (rr != null && rr.startsWith("OK")) {
                        if (log != null) log.onLog("  点击 GO（第 " + clicks + " 次，按钮 "
                                + rr.substring(3) + "）");
                    } else if (rr != null && !"NOBTN".equals(rr)) {
                        if (log != null) log.onLog("  点击未生效: " + rr);
                        eval(h, ref.get(), JS_CONSENT);
                    }
                }

                // 找服务器超过 22 秒 → 说明定位/服务器接口异常，尝试关同意弹层并强制点一次
                if (!started && finding && el > 22 && clicks == 0) {
                    String c = eval(h, ref.get(), JS_CONSENT);
                    if (c != null && c.length() > 0 && log != null) log.onLog("  关闭同意弹层: " + c);
                    String rr = eval(h, ref.get(), JS_CLICK);
                    lastClick = now;
                    clicks++;
                    if (log != null) log.onLog("  找服务器超时，强制点击一次 → " + rr);
                }

                // 阶段文字
                String ph;
                double val = -1;
                if (doneTxt && r.dl > 0) {
                    ph = "官方测速完成";
                    val = r.dl;
                } else if (started) {
                    long sp = (now - startedAt) / 1000;
                    ph = "官方测速中 " + sp + "s";
                    if (live > 0) {
                        val = live;
                        ph = "官方测速中 " + sp + "s · " + fmt(live) + " Mbps";
                    }
                } else if (finding) {
                    ph = "等待官方选择服务器 " + el + "s";
                } else if (hasBtn) {
                    ph = "已定位 GO 按钮，点击中…";
                } else {
                    ph = "页面加载中 " + el + "s";
                }
                if (prog != null) {
                    if (!ph.equals(lastBtnState) || val > 0) {
                        lastBtnState = ph;
                        prog.onPhase(ph, val);
                    }
                }

                // 每 8 秒一条心跳日志，让用户看得见没有卡死
                if (now - lastLogAt > 8000) {
                    lastLogAt = now;
                    if (log != null && !started) {
                        String txt = o.optString("txt", "");
                        if (txt.length() > 90) txt = txt.substring(0, 90) + "…";
                        log.onLog("  [" + el + "s] 按钮" + (hasBtn ? "在" : "未出现")
                                + (finding ? " · 仍在找服务器" : "") + " · " + txt);
                    }
                }
                // 开测后每 5 秒报一次实时速度
                if (started && !doneTxt && val > 0 && now - lastProgAt > 5000) {
                    lastProgAt = now;
                    if (log != null) log.onLog("  实时 " + fmt(val) + " Mbps");
                }
            }
        } finally {
            final WebView wv = ref.get();
            if (wv != null) {
                h.post(new Runnable() {
                    public void run() {
                        try {
                            if (wv.getParent() instanceof ViewGroup) {
                                ((ViewGroup) wv.getParent()).removeView(wv);
                            }
                            wv.stopLoading();
                            wv.destroy();
                        } catch (Throwable ignored) {
                        }
                    }
                });
            }
        }

        if (r.aborted) return r;

        // 兜底：完成句没解析出来时，用表盘三个数字
        if (r.dl <= 0) {
            // 页面可能已跳 /result/ 或表盘停在最终值，这里不再猜，交给上层降级
        }

        if (r.dl <= 0 && r.err == null) {
            String pe = pageErr.get();
            String ce = consoleErr.get();
            StringBuilder sb = new StringBuilder("网页版未返回结果");
            sb.append(started ? "（已开测但未读出数字）" : "（未开测）");
            if (pe.length() > 0) sb.append(" · 页面错误: ").append(pe);
            if (ce.length() > 0) sb.append(" · 脚本错误: ").append(ce);
            r.err = sb.toString();
        }
        return r;
    }

    private static double parse(String s) {
        if (s == null || s.length() == 0) return -1;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= '0' && c <= '9') || c == '.') sb.append(c);
        }
        if (sb.length() == 0) return -1;
        try {
            return Double.parseDouble(sb.toString());
        } catch (Throwable t) {
            return -1;
        }
    }

    private static String fmt(double v) {
        return String.format(java.util.Locale.US, "%.2f", v);
    }

    private static String eval(Handler h, final WebView wv, final String js) {
        final CountDownLatch done = new CountDownLatch(1);
        final AtomicReference<String> out = new AtomicReference<String>();
        h.post(new Runnable() {
            public void run() {
                try {
                    wv.evaluateJavascript(js, new ValueCallback<String>() {
                        public void onReceiveValue(String v) {
                            out.set(unquote(v));
                            done.countDown();
                        }
                    });
                } catch (Throwable t) {
                    done.countDown();
                }
            }
        });
        try {
            done.await(8, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
        }
        return out.get();
    }

    private static String unquote(String v) {
        if (v == null || "null".equals(v)) return null;
        try {
            Object o = new org.json.JSONTokener(v).nextValue();
            return o == null ? null : String.valueOf(o);
        } catch (Throwable t) {
            return v;
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
        }
    }
}
