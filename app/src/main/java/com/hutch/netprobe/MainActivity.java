package com.hutch.netprobe;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainActivity extends Activity {

    private static final int DL_SEC = 8;
    private static final int UL_SEC = 8;
    private static final int THREADS = 8;
    private static final int PING_COUNT = 10;

    private static final String VER = "4.4";
    private static final int BUILD = 8;

    private SharedPreferences sp;

    private final List<Node> allNodes = new ArrayList<Node>();
    private final List<Node> customNodes = new ArrayList<Node>();
    private final Set<String> selectedIds = new HashSet<String>();
    private final Set<String> hiddenIds = new HashSet<String>();
    private final List<Node> overrides = new ArrayList<Node>();

    // 首页
    private FrameLayout layer;
    private FrameLayout webHost;
    private TextView tvEnv, tvNodeTitle, tvNodeSub, tvLog, btnStart;
    private LinearLayout progBox, barTrack;
    private View barFill, barRest;
    private TextView tvEta, tvPct, tvStage;
    private View envDot;
    private GaugeView gauge;
    private TextView tvDl, tvUl, tvPing;
    private ScrollView svLog;
    private TextView chipSt, chipNodes, chipPing;

    // 设置页
    private View settingsPanel;
    private EditText eHost, ePort, eUser, ePass, eTo, ePing;
    private TextView swMail, modeSsl, modeTls, modeNone, mailNote;
    private LinearLayout nodeListBox, mailFields;

    // 状态
    private volatile boolean running = false;
    private final AtomicBoolean cancel = new AtomicBoolean(false);
    private final Handler ui = new Handler(Looper.getMainLooper());

    // 进度条状态
    private volatile int estSec = 0;          // 预计总秒数
    private volatile long runStartAt = 0;     // 开始时间戳
    private volatile double pctFloor = 0;     // 阶段下限（0-1）
    private volatile boolean progActive = false;
    private Runnable progTick;

    private String mailHost = "smtp.139.com";
    private int mailPort = 465;
    private int mailMode = SmtpMailer.MODE_SSL;
    private String mailFrom = "", mailPass = "", mailTo = "";
    private boolean mailOn = false;
    private String pingTargets = TextUtils.join("\n", Nodes.defaultPingTargets);
    private String lastExport = "";

    private boolean projSt = true, projNodes = true, projPing = true;

    // ================= lifecycle =================

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = getSharedPreferences("netprobe", MODE_PRIVATE);
        loadState();
        setContentView(buildUi());
        refreshChips();
        refreshNodeLabel();
        refreshNetInfo();

        log("NetProbe " + VER + " · 内置节点 " + allNodes.size() + " 个，自建 " + customNodes.size() + " 个");
        log("已选 " + selectedIds.size() + " 个节点 · Ping 目标 " + parseTargets(pingTargets).size() + " 个");
        log(mailReady() ? "邮件：已配置，测完自动发送" : "邮件：未配置，测完仅导出 Excel 到本机");
        log("提示：点「测速节点」多选城市，长按可批量选择");
        discoverNodes();
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveState();
    }

    // ================= state =================

    private void loadState() {
        // 被隐藏（删除）的内置节点
        hiddenIds.clear();
        String hv = sp.getString("hidden_ids", "");
        if (hv.length() > 0) {
            for (String id : hv.split(",")) {
                if (id.trim().length() > 0) hiddenIds.add(id.trim());
            }
        }

        // 内置节点的自定义修改
        overrides.clear();
        String ov = sp.getString("node_overrides", "");
        if (ov.length() > 0) {
            for (String line : ov.split("\n")) {
                if (line.trim().length() == 0) continue;
                Node n = Node.deserialize(line);
                if (n != null) overrides.add(n);
            }
        }

        customNodes.clear();
        String cn = sp.getString("custom_nodes", "");
        if (cn.length() > 0) {
            for (String line : cn.split("\n")) {
                if (line.trim().length() == 0) continue;
                Node n = Node.deserialize(line);
                if (n != null) customNodes.add(n);
            }
        }

        rebuildNodes();

        selectedIds.clear();
        String sel = sp.getString("selected_ids", "");
        if (sel.length() == 0) {
            for (String id : Nodes.defaultSelectedIds()) selectedIds.add(id);
        } else {
            for (String id : sel.split(",")) {
                if (id.trim().length() > 0) selectedIds.add(id.trim());
            }
        }

        mailHost = sp.getString("mail_host", "smtp.139.com");
        mailPort = sp.getInt("mail_port", 465);
        mailMode = sp.getInt("mail_mode", SmtpMailer.MODE_SSL);
        mailFrom = sp.getString("mail_from", "");
        mailPass = sp.getString("mail_pass", "");
        mailTo = sp.getString("mail_to", "");
        mailOn = sp.getBoolean("mail_on", false);
        pingTargets = sp.getString("ping_targets", TextUtils.join("\n", Nodes.defaultPingTargets));
        projSt = sp.getBoolean("proj_st", true);
        projNodes = sp.getBoolean("proj_nodes", true);
        projPing = sp.getBoolean("proj_ping", true);
    }

    private void saveState() {
        SharedPreferences.Editor e = sp.edit();

        StringBuilder sb = new StringBuilder();
        for (Node n : customNodes) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(n.serialize());
        }
        e.putString("custom_nodes", sb.toString());

        StringBuilder hn = new StringBuilder();
        for (String id : hiddenIds) {
            if (hn.length() > 0) hn.append(',');
            hn.append(id);
        }
        e.putString("hidden_ids", hn.toString());

        StringBuilder ovs = new StringBuilder();
        for (Node n : overrides) {
            if (ovs.length() > 0) ovs.append('\n');
            ovs.append(n.serialize());
        }
        e.putString("node_overrides", ovs.toString());

        StringBuilder ids = new StringBuilder();
        for (String id : selectedIds) {
            if (ids.length() > 0) ids.append(',');
            ids.append(id);
        }
        e.putString("selected_ids", ids.toString());

        e.putString("mail_host", mailHost);
        e.putInt("mail_port", mailPort);
        e.putInt("mail_mode", mailMode);
        e.putString("mail_from", mailFrom);
        e.putString("mail_pass", mailPass);
        e.putString("mail_to", mailTo);
        e.putBoolean("mail_on", mailOn);
        e.putString("ping_targets", pingTargets);
        e.putBoolean("proj_st", projSt);
        e.putBoolean("proj_nodes", projNodes);
        e.putBoolean("proj_ping", projPing);
        e.apply();
    }

    // ================= 首页 UI =================

    private View buildUi() {
        layer = new FrameLayout(this);
        layer.setBackground(Ui.page(this));

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(20), dp(16), dp(16));
        sv.addView(root, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        // ---- 标题 ----
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("NETPROBE");
        title.setTextSize(19);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(Ui.TXT);
        title.setLetterSpacing(0.14f);
        header.addView(title);

        TextView ver = new TextView(this);
        ver.setText("v" + VER);
        ver.setTextSize(9.5f);
        ver.setTypeface(null, Typeface.BOLD);
        ver.setTextColor(Ui.CY);
        ver.setGravity(Gravity.CENTER);
        ver.setBackground(Ui.box(this, 0x1A25E1FF, 6, 0x5525E1FF, 1));
        ver.setPadding(dp(6), dp(2), dp(6), dp(2));
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        vlp.leftMargin = dp(8);
        header.addView(ver, vlp);

        View spacer = new View(this);
        header.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        TextView btnSet = new TextView(this);
        btnSet.setText("设置");
        btnSet.setTextSize(12);
        btnSet.setTextColor(Ui.SUB);
        btnSet.setGravity(Gravity.CENTER);
        btnSet.setBackground(Ui.box(this, Ui.FIELD, 9, Ui.LINE, 1));
        btnSet.setPadding(dp(13), dp(7), dp(13), dp(7));
        btnSet.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openSettings();
            }
        });
        header.addView(btnSet);
        root.addView(header);

        // ---- 环境 ----
        LinearLayout env = new LinearLayout(this);
        env.setGravity(Gravity.CENTER_VERTICAL);
        env.setBackground(Ui.box(this, Ui.CARD, 12, Ui.LINE, 1));
        env.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        elp.topMargin = dp(14);
        root.addView(env, elp);

        envDot = new View(this);
        envDot.setBackground(Ui.dot(this, Ui.SUB));
        env.addView(envDot, new LinearLayout.LayoutParams(dp(7), dp(7)));

        tvEnv = new TextView(this);
        tvEnv.setTextSize(11.5f);
        tvEnv.setTextColor(Ui.SUB);
        tvEnv.setText("正在读取网络环境…");
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(9);
        env.addView(tvEnv, tlp);

        // ---- 仪表盘 ----
        LinearLayout gaugeCard = new LinearLayout(this);
        gaugeCard.setOrientation(LinearLayout.VERTICAL);
        gaugeCard.setBackground(Ui.box(this, Ui.CARD, 20, Ui.LINE, 1));
        gaugeCard.setPadding(dp(6), dp(10), dp(6), dp(6));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        glp.topMargin = dp(12);
        root.addView(gaugeCard, glp);

        gauge = new GaugeView(this);
        gaugeCard.addView(gauge, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // ---- 三指标 ----
        LinearLayout metrics = new LinearLayout(this);
        metrics.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = dp(12);
        root.addView(metrics, mlp);

        tvDl = metric(metrics, "下载 Mbps");
        tvUl = metric(metrics, "上传 Mbps");
        tvPing = metric(metrics, "延迟 ms");

        // ---- 项目 ----
        LinearLayout projRow = new LinearLayout(this);
        projRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(16);
        root.addView(projRow, plp);

        TextView pLabel = new TextView(this);
        pLabel.setText("测试项目");
        pLabel.setTextSize(11);
        pLabel.setTextColor(Ui.DIM);
        pLabel.setPadding(0, 0, dp(8), 0);
        projRow.addView(pLabel);

        chipSt = chip(projRow, "网页版", 0);
        chipNodes = chip(projRow, "多节点", 1);
        chipPing = chip(projRow, "Ping", 2);

        // ---- 节点 ----
        LinearLayout nodeCard = new LinearLayout(this);
        nodeCard.setOrientation(LinearLayout.VERTICAL);
        nodeCard.setBackground(Ui.box(this, Ui.CARD, 14, Ui.LINE, 1));
        nodeCard.setPadding(dp(13), dp(12), dp(13), dp(12));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = dp(12);
        root.addView(nodeCard, nlp);
        nodeCard.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showNodePicker();
            }
        });
        nodeCard.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                showNodeMenu();
                return true;
            }
        });

        LinearLayout nodeHead = new LinearLayout(this);
        nodeHead.setGravity(Gravity.CENTER_VERTICAL);

        tvNodeTitle = new TextView(this);
        tvNodeTitle.setTextSize(13);
        tvNodeTitle.setTypeface(null, Typeface.BOLD);
        tvNodeTitle.setTextColor(Ui.TXT);
        tvNodeTitle.setText("测速节点");
        nodeHead.addView(tvNodeTitle, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView manage = new TextView(this);
        manage.setText("管理 ›");
        manage.setTextSize(11.5f);
        manage.setTextColor(Ui.CY);
        nodeHead.addView(manage);
        nodeCard.addView(nodeHead);

        tvNodeSub = new TextView(this);
        tvNodeSub.setTextSize(10.5f);
        tvNodeSub.setTextColor(Ui.SUB);
        tvNodeSub.setPadding(0, dp(5), 0, 0);
        tvNodeSub.setText("点此多选，长按批量操作");
        nodeCard.addView(tvNodeSub);

        // ---- 开始 ----
        btnStart = new TextView(this);
        btnStart.setText("开始测速");
        btnStart.setTextSize(16);
        btnStart.setLetterSpacing(0.10f);
        btnStart.setTypeface(null, Typeface.BOLD);
        btnStart.setTextColor(0xFF04121E);
        btnStart.setGravity(Gravity.CENTER);
        btnStart.setBackground(Ui.grad(this, Ui.CY, 0xFF3FA8FF, 16));
        btnStart.setPadding(0, dp(17), 0, dp(17));
        btnStart.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (running) {
                    cancel.set(true);
                    log("  已请求终止，正在收尾…");
                } else {
                    startTest();
                }
            }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(14);
        root.addView(btnStart, blp);

        // ---- 进度条（仅测速中出现）----
        progBox = new LinearLayout(this);
        progBox.setOrientation(LinearLayout.VERTICAL);
        progBox.setVisibility(View.GONE);
        LinearLayout.LayoutParams pglp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        pglp.topMargin = dp(11);
        root.addView(progBox, pglp);

        LinearLayout etaRow = new LinearLayout(this);
        etaRow.setOrientation(LinearLayout.HORIZONTAL);
        etaRow.setGravity(Gravity.CENTER_VERTICAL);

        tvEta = new TextView(this);
        tvEta.setTextSize(10.5f);
        tvEta.setTextColor(Ui.SUB);
        tvEta.setText("预计 --");
        etaRow.addView(tvEta, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        tvPct = new TextView(this);
        tvPct.setTextSize(11);
        tvPct.setTypeface(null, Typeface.BOLD);
        tvPct.setTextColor(Ui.CY);
        tvPct.setText("0%");
        etaRow.addView(tvPct);
        progBox.addView(etaRow);

        barTrack = new LinearLayout(this);
        barTrack.setOrientation(LinearLayout.HORIZONTAL);
        barTrack.setBackground(Ui.box(this, 0xFF102031, 3, 0x00000000, 0));
        LinearLayout.LayoutParams btlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(6));
        btlp.topMargin = dp(7);
        progBox.addView(barTrack, btlp);

        barFill = new View(this);
        barFill.setBackground(Ui.box(this, Ui.CY, 3, 0x00000000, 0));
        barTrack.addView(barFill, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 0.001f));

        barRest = new View(this);
        barRest.setBackground(null);
        barTrack.addView(barRest, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 99.999f));

        tvStage = new TextView(this);
        tvStage.setTextSize(10.5f);
        tvStage.setTextColor(Ui.DIM);
        tvStage.setText("准备中…");
        tvStage.setPadding(0, dp(6), 0, 0);
        tvStage.setSingleLine(true);
        tvStage.setEllipsize(android.text.TextUtils.TruncateAt.END);
        progBox.addView(tvStage);

        // ---- 日志 ----
        LinearLayout logCard = new LinearLayout(this);
        logCard.setOrientation(LinearLayout.VERTICAL);
        logCard.setBackground(Ui.box(this, 0xFF0A1524, 14, Ui.LINE, 1));
        logCard.setPadding(dp(12), dp(10), dp(12), dp(8));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        llp.topMargin = dp(12);
        root.addView(logCard, llp);

        TextView logHead = new TextView(this);
        logHead.setText("RUN LOG");
        logHead.setTextSize(9);
        logHead.setLetterSpacing(0.12f);
        logHead.setTextColor(Ui.DIM);
        logCard.addView(logHead);

        svLog = new ScrollView(this);
        tvLog = new TextView(this);
        tvLog.setTextSize(10);
        tvLog.setTypeface(Typeface.MONOSPACE);
        tvLog.setTextColor(0xFF9FB6D2);
        tvLog.setTextIsSelectable(true);
        tvLog.setLineSpacing(0, 1.18f);
        tvLog.setPadding(0, dp(6), 0, 0);
        svLog.addView(tvLog);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(150));
        logCard.addView(svLog, slp);

        // ---- 版权 ----
        TextView credit = new TextView(this);
        credit.setText("© 2026 Power by JasonLiang");
        credit.setTextSize(9.5f);
        credit.setTextColor(Ui.DIM);
        credit.setGravity(Gravity.CENTER);
        credit.setPadding(0, dp(14), 0, dp(4));
        root.addView(credit);

        // ---- 隐藏 WebView 容器（给足尺寸，否则页面按 1px 排版点不到按钮）----
        webHost = new FrameLayout(this);
        webHost.setAlpha(0.01f);
        webHost.setClickable(false);

        layer.addView(webHost, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        layer.addView(sv);

        settingsPanel = buildSettings();
        settingsPanel.setVisibility(View.GONE);
        layer.addView(settingsPanel, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        return layer;
    }

    private TextView metric(LinearLayout parent, String label) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.box(this, Ui.CARD2, 13));
        box.setPadding(0, dp(11), 0, dp(11));

        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(10);
        t.setTextColor(Ui.DIM);
        t.setGravity(Gravity.CENTER);
        box.addView(t);

        TextView v = new TextView(this);
        v.setText("--");
        v.setTextSize(18);
        v.setTypeface(null, Typeface.BOLD);
        v.setTextColor(Ui.DIM);
        v.setGravity(Gravity.CENTER);
        v.setPadding(0, dp(3), 0, 0);
        box.addView(v);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = dp(8);
        parent.addView(box, lp);
        if (parent.getChildCount() == 3) {
            // 最后一个不再留右边距
            lp.rightMargin = 0;
        }
        return v;
    }

    private TextView chip(LinearLayout parent, String text, final int which) {
        final TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(11.5f);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(13), dp(7), dp(13), dp(7));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(7);
        parent.addView(t, lp);
        t.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (which == 0) projSt = !projSt;
                else if (which == 1) projNodes = !projNodes;
                else projPing = !projPing;
                refreshChips();
                saveState();
            }
        });
        return t;
    }

    private void refreshChips() {
        styleChip(chipSt, projSt);
        styleChip(chipNodes, projNodes);
        styleChip(chipPing, projPing);
    }

    private void styleChip(TextView t, boolean on) {
        if (t == null) return;
        if (on) {
            GradientDrawable d = new GradientDrawable();
            d.setColor(0x1F25E1FF);
            d.setCornerRadius(dp(9));
            d.setStroke(dp(1), 0x8825E1FF);
            t.setBackground(d);
            t.setTextColor(Ui.CY);
            t.setTypeface(null, Typeface.BOLD);
        } else {
            t.setBackground(Ui.box(this, Ui.FIELD, 9, Ui.LINE, 1));
            t.setTextColor(Ui.DIM);
            t.setTypeface(null, Typeface.NORMAL);
        }
    }

    // ================= 设置页 =================

    private View buildSettings() {
        FrameLayout panel = new FrameLayout(this);
        panel.setBackgroundColor(0xFF060D18);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        // 顶栏
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(14), dp(18), dp(14), dp(8));

        TextView back = new TextView(this);
        back.setText("‹");
        back.setTextSize(24);
        back.setTextColor(Ui.CY);
        back.setPadding(0, 0, dp(14), dp(2));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                closeSettings();
            }
        });
        bar.addView(back);

        TextView t = new TextView(this);
        t.setText("设置");
        t.setTextSize(17);
        t.setTypeface(null, Typeface.BOLD);
        t.setTextColor(Ui.TXT);
        bar.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView done = new TextView(this);
        done.setText("完成");
        done.setTextSize(12.5f);
        done.setTypeface(null, Typeface.BOLD);
        done.setTextColor(0xFF04121E);
        done.setGravity(Gravity.CENTER);
        done.setBackground(Ui.grad(this, Ui.CY, 0xFF3FA8FF, 10));
        done.setPadding(dp(14), dp(7), dp(14), dp(7));
        done.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                closeSettings();
            }
        });
        bar.addView(done);
        col.addView(bar);

        ScrollView sv = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(4), dp(14), dp(22));
        sv.addView(root, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        col.addView(sv);
        panel.addView(col);

        // ======== 邮件 ========
        LinearLayout mail = group(root, "邮件报告",
                "可留空：不配邮箱也能测速，结果自动导出到手机 Download/NetProbe");

        LinearLayout mailHead = new LinearLayout(this);
        mailHead.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mh = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mh.topMargin = dp(12);
        mail.addView(mailHead, mh);

        TextView mailLabel = new TextView(this);
        mailLabel.setText("测完自动发邮件");
        mailLabel.setTextSize(12.5f);
        mailLabel.setTextColor(Ui.TXT);
        mailHead.addView(mailLabel, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        swMail = new TextView(this);
        swMail.setTextSize(10.5f);
        swMail.setTypeface(null, Typeface.BOLD);
        swMail.setGravity(Gravity.CENTER);
        swMail.setPadding(dp(14), dp(6), dp(14), dp(6));
        swMail.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                mailOn = !mailOn;
                refreshMailSwitch();
            }
        });
        mailHead.addView(swMail);

        // 预设
        LinearLayout preset = new LinearLayout(this);
        preset.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams pr = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        pr.topMargin = dp(10);
        mail.addView(preset, pr);

        TextView pTip = new TextView(this);
        pTip.setText("常用");
        pTip.setTextSize(10);
        pTip.setTextColor(Ui.DIM);
        pTip.setPadding(0, 0, dp(6), 0);
        preset.addView(pTip);

        presetChip(preset, "139", "smtp.139.com", 465, SmtpMailer.MODE_SSL);
        presetChip(preset, "QQ", "smtp.qq.com", 465, SmtpMailer.MODE_SSL);
        presetChip(preset, "163", "smtp.163.com", 465, SmtpMailer.MODE_SSL);
        presetChip(preset, "Gmail", "smtp.gmail.com", 587, SmtpMailer.MODE_STARTTLS);

        mailFields = new LinearLayout(this);
        mailFields.setOrientation(LinearLayout.VERTICAL);
        mail.addView(mailFields);

        LinearLayout hostRow = new LinearLayout(this);
        LinearLayout.LayoutParams hr = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hr.topMargin = dp(8);
        mailFields.addView(hostRow, hr);

        eHost = field("SMTP 服务器", mailHost, InputType.TYPE_CLASS_TEXT);
        ePort = field("端口", String.valueOf(mailPort), InputType.TYPE_CLASS_NUMBER);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        eHost.setLayoutParams(hl);
        hostRow.addView(eHost);
        LinearLayout.LayoutParams pl2 = new LinearLayout.LayoutParams(dp(78),
                LinearLayout.LayoutParams.WRAP_CONTENT);
        pl2.leftMargin = dp(8);
        ePort.setLayoutParams(pl2);
        hostRow.addView(ePort);

        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mr = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mr.topMargin = dp(10);
        mailFields.addView(modeRow, mr);

        TextView mTip = new TextView(this);
        mTip.setText("加密");
        mTip.setTextSize(10);
        mTip.setTextColor(Ui.DIM);
        mTip.setPadding(0, 0, dp(6), 0);
        modeRow.addView(mTip);

        modeSsl = modeChip(modeRow, "SSL", SmtpMailer.MODE_SSL);
        modeTls = modeChip(modeRow, "STARTTLS", SmtpMailer.MODE_STARTTLS);
        modeNone = modeChip(modeRow, "不加密", SmtpMailer.MODE_NONE);

        eUser = field("发件邮箱 / 账号", mailFrom, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        ePass = field("密码或客户端授权码", mailPass, InputType.TYPE_TEXT_VARIATION_PASSWORD);
        eTo = field("收件邮箱（可多个，逗号分隔）", mailTo, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        mailFields.addView(eUser);
        mailFields.addView(ePass);
        mailFields.addView(eTo);

        mailNote = new TextView(this);
        mailNote.setTextSize(10);
        mailNote.setTextColor(Ui.DIM);
        mailNote.setPadding(0, dp(9), 0, 0);
        mailNote.setText("139 / QQ / 163 需在网页版开启 SMTP 服务，密码填「客户端授权码」而不是登录密码；"
                + "Gmail 用应用专用密码。465 端口配 SSL，587 配 STARTTLS。");
        mailFields.addView(mailNote);

        refreshMailSwitch();

        // ======== 自建节点 ========
        LinearLayout nodes = group(root, "节点管理",
                "公开节点与自建节点都可以改、可以删；删错了用底部「恢复全部公开节点」还原");

        nodeListBox = new LinearLayout(this);
        nodeListBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams nlb = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nlb.topMargin = dp(10);
        nodes.addView(nodeListBox, nlb);

        TextView addNode = new TextView(this);
        addNode.setText("＋ 添加自建节点");
        addNode.setTextSize(12);
        addNode.setTypeface(null, Typeface.BOLD);
        addNode.setTextColor(Ui.CY);
        addNode.setGravity(Gravity.CENTER);
        addNode.setBackground(Ui.box(this, 0x0F25E1FF, 10, 0x6625E1FF, 1));
        addNode.setPadding(0, dp(12), 0, dp(12));
        addNode.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                addCustomNode();
            }
        });
        LinearLayout.LayoutParams an = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        an.topMargin = dp(10);
        nodes.addView(addNode, an);

        // ======== Ping ========
        LinearLayout ping = group(root, "Ping 目标",
                "每行一个 IP 或域名，测速时与所选节点主机一起 ping，报告里分「节点 / 自定义」两来源");

        ePing = field("8.8.8.8\n223.5.5.5", pingTargets, InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        ePing.setSingleLine(false);
        ePing.setMinLines(5);
        ePing.setGravity(Gravity.TOP | Gravity.START);
        ePing.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ep.topMargin = dp(10);
        ping.addView(ePing, ep);

        TextView reset = new TextView(this);
        reset.setText("恢复默认目标");
        reset.setTextSize(11);
        reset.setTextColor(Ui.SUB);
        reset.setGravity(Gravity.CENTER);
        reset.setBackground(Ui.box(this, Ui.FIELD, 9, Ui.LINE, 1));
        reset.setPadding(dp(12), dp(7), dp(12), dp(7));
        reset.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                ePing.setText(TextUtils.join("\n", Nodes.defaultPingTargets));
            }
        });
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rp.topMargin = dp(10);
        ping.addView(reset, rp);

        // ======== 关于 ========
        LinearLayout about = group(root, "关于", null);

        TextView an1 = new TextView(this);
        an1.setText("NetProbe " + VER + "　build " + BUILD);
        an1.setTextSize(13);
        an1.setTypeface(null, Typeface.BOLD);
        an1.setTextColor(Ui.TXT);
        an1.setPadding(0, dp(10), 0, 0);
        about.addView(an1);

        TextView an2 = new TextView(this);
        an2.setTextSize(10.5f);
        an2.setTextColor(Ui.SUB);
        an2.setLineSpacing(0, 1.3f);
        an2.setPadding(0, dp(6), 0, 0);
        an2.setText("① Speedtest 网页版　② 多节点测速　③ Ping 检测\n"
                + "报告为 Excel 三张工作表，可发送邮件或直接导出本机\n"
                + "测速会消耗流量，移动数据下请注意套餐");
        about.addView(an2);

        TextView an3 = new TextView(this);
        an3.setText("© 2026 Power by JasonLiang");
        an3.setTextSize(12);
        an3.setTypeface(null, Typeface.BOLD);
        an3.setTextColor(Ui.CY);
        an3.setPadding(0, dp(12), 0, 0);
        about.addView(an3);

        refreshNodeList();
        refreshModeChips();
        return panel;
    }

    private LinearLayout group(LinearLayout parent, String title, String sub) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.box(this, Ui.CARD, 16, Ui.LINE, 1));
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        parent.addView(card, lp);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);

        View bar = new View(this);
        bar.setBackground(Ui.grad(this, Ui.CY, Ui.BLUE, 2));
        head.addView(bar, new LinearLayout.LayoutParams(dp(3), dp(13)));

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(13);
        t.setTypeface(null, Typeface.BOLD);
        t.setTextColor(Ui.TXT);
        t.setPadding(dp(8), 0, 0, 0);
        head.addView(t);
        card.addView(head);

        if (sub != null) {
            TextView s = new TextView(this);
            s.setText(sub);
            s.setTextSize(10);
            s.setTextColor(Ui.DIM);
            s.setLineSpacing(0, 1.25f);
            s.setPadding(dp(11), dp(6), 0, 0);
            card.addView(s);
        }
        return card;
    }

    private EditText field(String hint, String def, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(def);
        e.setTextSize(13);
        e.setInputType(type);
        e.setSingleLine(true);
        e.setTextColor(Ui.TXT);
        e.setHintTextColor(Ui.DIM);
        e.setBackground(Ui.box(this, Ui.FIELD, 10, Ui.LINE, 1));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        e.setMinHeight(dp(44));
        e.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        e.setLayoutParams(lp);
        return e;
    }

    private void presetChip(LinearLayout row, final String label, final String host,
                            final int port, final int mode) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(10.5f);
        t.setTextColor(Ui.SUB);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.box(this, Ui.FIELD, 8, Ui.LINE, 1));
        t.setPadding(dp(10), dp(5), dp(10), dp(5));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(6);
        row.addView(t, lp);
        t.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                eHost.setText(host);
                ePort.setText(String.valueOf(port));
                mailMode = mode;
                refreshModeChips();
                toast(label + " 配置已填入");
            }
        });
    }

    private TextView modeChip(LinearLayout row, final String label, final int mode) {
        final TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(10.5f);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(11), dp(6), dp(11), dp(6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(6);
        row.addView(t, lp);
        t.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                mailMode = mode;
                refreshModeChips();
            }
        });
        return t;
    }

    private void refreshModeChips() {
        styleChip(modeSsl, mailMode == SmtpMailer.MODE_SSL);
        styleChip(modeTls, mailMode == SmtpMailer.MODE_STARTTLS);
        styleChip(modeNone, mailMode == SmtpMailer.MODE_NONE);
    }

    private void refreshMailSwitch() {
        if (swMail == null) return;
        swMail.setText(mailOn ? "已开启" : "已关闭");
        if (mailOn) {
            swMail.setTextColor(0xFF04121E);
            swMail.setBackground(Ui.grad(this, Ui.CY, 0xFF3FA8FF, 20));
        } else {
            swMail.setTextColor(Ui.DIM);
            swMail.setBackground(Ui.box(this, Ui.FIELD, 20, Ui.LINE, 1));
        }
        if (mailFields != null) {
            mailFields.setAlpha(mailOn ? 1f : 0.45f);
        }
    }

    private void refreshNodeList() {
        if (nodeListBox == null) return;
        nodeListBox.removeAllViews();

        section("自建节点 · " + customNodes.size() + " 个");
        if (customNodes.isEmpty()) {
            hint("还没有自建节点。要测指定城市 / 运营商的上行，在这里加自己的测速端点。");
        } else {
            for (Node n : customNodes) nodeRow(n, false);
        }

        int pub = 0;
        for (Node b : Nodes.builtin()) {
            if (!hiddenIds.contains(b.id)) pub++;
        }
        section("公开节点 · " + pub + " 个（可改可删）");
        for (Node b : Nodes.builtin()) {
            if (hiddenIds.contains(b.id)) continue;
            Node shown = findNode(b.id);
            nodeRow(shown != null ? shown : b, true);
        }

        TextView reset = pill("恢复全部公开节点");
        reset.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                resetNodes();
            }
        });
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rp.topMargin = dp(10);
        nodeListBox.addView(reset, rp);
    }

    private Node findNode(String id) {
        for (Node n : allNodes) {
            if (n.id.equals(id)) return n;
        }
        return null;
    }

    private void section(String title) {
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(10.5f);
        t.setLetterSpacing(0.05f);
        t.setTextColor(Ui.DIM);
        t.setPadding(0, dp(12), 0, dp(2));
        nodeListBox.addView(t);
    }

    private void hint(String text) {
        TextView e = new TextView(this);
        e.setText(text);
        e.setTextSize(11);
        e.setTextColor(Ui.DIM);
        e.setLineSpacing(0, 1.3f);
        nodeListBox.addView(e);
    }

    private TextView pill(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(11);
        t.setTextColor(Ui.SUB);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.box(this, Ui.FIELD, 9, Ui.LINE, 1));
        t.setPadding(dp(12), dp(7), dp(12), dp(7));
        return t;
    }

    private void nodeRow(final Node n, final boolean builtin) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setBackground(Ui.box(this, Ui.FIELD, 10, Ui.LINE, 1));
        item.setPadding(dp(11), dp(9), dp(11), dp(9));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ilp.topMargin = dp(6);
        nodeListBox.addView(item, ilp);

        LinearLayout r1 = new LinearLayout(this);
        r1.setGravity(Gravity.CENTER_VERTICAL);

        TextView name = new TextView(this);
        name.setText(n.name);
        name.setTextSize(12.5f);
        name.setTextColor(Ui.TXT);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        r1.addView(name, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView edit = new TextView(this);
        edit.setText("改");
        edit.setTextSize(11);
        edit.setTextColor(Ui.CY);
        edit.setPadding(dp(12), dp(3), dp(12), dp(3));
        edit.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                nodeForm(n, builtin);
            }
        });
        r1.addView(edit);

        TextView del = new TextView(this);
        del.setText("删");
        del.setTextSize(11);
        del.setTextColor(Ui.BAD);
        del.setPadding(dp(2), dp(3), dp(2), dp(3));
        del.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                confirmDeleteNode(n, builtin);
            }
        });
        r1.addView(del);
        item.addView(r1);

        TextView meta = new TextView(this);
        String m = (n.city == null || n.city.length() == 0 ? "-" : n.city)
                + " · " + (n.isp == null || n.isp.length() == 0 ? "-" : n.isp)
                + (n.hasUpload() ? " · 下行 + 上行" : " · 仅下行");
        meta.setText(m);
        meta.setTextSize(10.5f);
        meta.setTextColor(Ui.SUB);
        meta.setPadding(0, dp(4), 0, 0);
        item.addView(meta);
    }

    private void openSettings() {
        if (settingsPanel == null) return;
        eHost.setText(mailHost);
        ePort.setText(String.valueOf(mailPort));
        eUser.setText(mailFrom);
        ePass.setText(mailPass);
        eTo.setText(mailTo);
        ePing.setText(pingTargets);
        refreshModeChips();
        refreshMailSwitch();
        refreshNodeList();

        settingsPanel.setVisibility(View.VISIBLE);
        settingsPanel.setTranslationY(dp(40));
        settingsPanel.setAlpha(0f);
        settingsPanel.animate().translationY(0).alpha(1f).setDuration(180).start();
    }

    private void closeSettings() {
        applySettings();
        settingsPanel.animate().translationY(dp(40)).alpha(0f).setDuration(160)
                .withEndAction(new Runnable() {
                    public void run() {
                        settingsPanel.setVisibility(View.GONE);
                    }
                }).start();
        refreshNodeLabel();
        refreshEnvLine();
    }

    private void applySettings() {
        if (eHost == null) return;
        String h = eHost.getText().toString().trim();
        mailHost = h.length() == 0 ? "smtp.139.com" : h;
        try {
            mailPort = Integer.parseInt(ePort.getText().toString().trim());
        } catch (Throwable t) {
            mailPort = mailMode == SmtpMailer.MODE_SSL ? 465 : 587;
        }
        mailFrom = eUser.getText().toString().trim();
        mailPass = ePass.getText().toString().trim();
        mailTo = eTo.getText().toString().trim();
        pingTargets = ePing.getText().toString();
        saveState();
    }

    // ================= 节点 =================

    /** 按「内置 → 覆盖 → 排除已移除 → 自建」重建可用节点 */
    private void rebuildNodes() {
        allNodes.clear();
        for (Node b : Nodes.builtin()) {
            if (hiddenIds.contains(b.id)) continue;
            Node o = null;
            for (Node ov : overrides) {
                if (ov.id.equals(b.id)) {
                    o = ov;
                    break;
                }
            }
            allNodes.add(o != null ? o : b);
        }
        for (Node n : customNodes) allNodes.add(n);
    }

    private void refreshNodeLabel() {
        int n = 0;
        String first = null;
        for (Node node : allNodes) {
            if (selectedIds.contains(node.id)) {
                n++;
                if (first == null) first = node.label();
            }
        }
        if (tvNodeTitle != null) {
            tvNodeTitle.setText("测速节点 · " + n + " 个");
        }
        if (tvNodeSub != null) {
            if (n == 0) {
                tvNodeSub.setText("未选择节点，点此选择");
            } else {
                tvNodeSub.setText(first + (n > 1 ? " 等 " : " ")
                        + "· 自建 " + customNodes.size() + " 个 · 点此多选");
            }
        }
    }

    private void showNodePicker() {
        final List<Node> list = new ArrayList<Node>();
        list.addAll(customNodes);
        for (Node n : allNodes) {
            if (!customNodes.contains(n)) list.add(n);
        }

        final String[] items = new String[list.size()];
        final boolean[] checked = new boolean[list.size()];

        for (int i = 0; i < list.size(); i++) {
            Node n = list.get(i);
            String cap = n.hasUpload() ? "  ↑↓" : "  ↓";
            String dist = n.distanceKm > 0 ? "  " + n.distanceKm + "km" : "";
            items[i] = n.label() + cap + dist;
            checked[i] = selectedIds.contains(n.id);
        }

        new AlertDialog.Builder(this)
                .setTitle("选择测速节点（" + list.size() + " 个）")
                .setMultiChoiceItems(items, checked, new DialogInterface.OnMultiChoiceClickListener() {
                    public void onClick(DialogInterface d, int which, boolean isChecked) {
                        Node n = list.get(which);
                        if (isChecked) selectedIds.add(n.id);
                        else selectedIds.remove(n.id);
                    }
                })
                .setPositiveButton("确定", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        saveState();
                        refreshNodeLabel();
                    }
                })
                .setNeutralButton("只选港澳", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        selectedIds.clear();
                        for (Node n : allNodes) {
                            if ("澳门".equals(n.region) || "香港".equals(n.region)) {
                                selectedIds.add(n.id);
                            }
                        }
                        saveState();
                        refreshNodeLabel();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showNodeMenu() {
        final String[] ops = new String[]{"只选港澳节点", "全选节点", "管理 / 添加节点"};
        new AlertDialog.Builder(this)
                .setTitle("节点快捷操作")
                .setItems(ops, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        if (w == 0) {
                            selectedIds.clear();
                            for (Node n : allNodes) {
                                if ("澳门".equals(n.region) || "香港".equals(n.region)) {
                                    selectedIds.add(n.id);
                                }
                            }
                            saveState();
                            refreshNodeLabel();
                        } else if (w == 1) {
                            selectedIds.clear();
                            for (Node n : allNodes) selectedIds.add(n.id);
                            saveState();
                            refreshNodeLabel();
                        } else {
                            openSettings();
                        }
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void confirmDeleteNode(final Node n, final boolean builtin) {
        new AlertDialog.Builder(this)
                .setTitle(builtin ? "移除公开节点" : "删除自建节点")
                .setMessage(n.label() + "\n"
                        + (builtin ? "移除后不再出现在节点列表，可随时「恢复全部公开节点」。" : n.dlUrl))
                .setPositiveButton(builtin ? "移除" : "删除", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        if (builtin) hiddenIds.add(n.id);
                        else customNodes.remove(n);
                        selectedIds.remove(n.id);
                        rebuildNodes();
                        saveState();
                        refreshNodeList();
                        refreshNodeLabel();
                        toast(builtin ? "已移除 " + n.name : "已删除 " + n.name);
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void resetNodes() {
        new AlertDialog.Builder(this)
                .setTitle("恢复公开节点")
                .setMessage("清除对公开节点的修改与移除记录，自建节点保留。")
                .setPositiveButton("恢复", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        hiddenIds.clear();
                        overrides.clear();
                        rebuildNodes();
                        saveState();
                        refreshNodeList();
                        refreshNodeLabel();
                        toast("已恢复默认公开节点");
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 修改节点：公开节点写入覆盖表（可随时恢复），自建节点直接替换 */
    private void nodeForm(final Node base, final boolean builtin) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(16), dp(18), dp(10));

        TextView title = new TextView(this);
        title.setText(builtin ? "修改公开节点" : "修改自建节点");
        title.setTextSize(15);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(Ui.TXT);
        box.addView(title);

        TextView idTip = new TextView(this);
        idTip.setText("ID " + base.id + (builtin ? "　修改会覆盖内置定义" : ""));
        idTip.setTextSize(9.5f);
        idTip.setTextColor(Ui.DIM);
        idTip.setPadding(0, dp(4), 0, dp(2));
        box.addView(idTip);

        final EditText eName = field("名称", base.name, InputType.TYPE_CLASS_TEXT);
        final EditText eCity = field("城市", base.city, InputType.TYPE_CLASS_TEXT);
        final EditText eIsp = field("运营商", base.isp, InputType.TYPE_CLASS_TEXT);
        final EditText eDl = field("下载 URL", base.dlUrl, InputType.TYPE_TEXT_VARIATION_URI);
        final EditText eUl = field("上传 URL（可留空）", base.ulUrl, InputType.TYPE_TEXT_VARIATION_URI);
        box.addView(eName);
        box.addView(eCity);
        box.addView(eIsp);
        box.addView(eDl);
        box.addView(eUl);

        TextView tip = new TextView(this);
        tip.setTextSize(10);
        tip.setTextColor(Ui.DIM);
        tip.setLineSpacing(0, 1.25f);
        tip.setPadding(0, dp(8), 0, dp(4));
        tip.setText("改下载 / 上传 URL 等于换测速目标：Ookla 节点用 /speedtest/download 形式，"
                + "自建端点填自己的 100MB 静态文件与 POST 接收地址。");
        box.addView(tip);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setGravity(Gravity.END);
        btnRow.setPadding(0, dp(6), 0, 0);

        TextView cancel = new TextView(this);
        cancel.setText("取消");
        cancel.setTextSize(12.5f);
        cancel.setTextColor(Ui.SUB);
        cancel.setPadding(dp(14), dp(9), dp(14), dp(9));
        btnRow.addView(cancel);

        TextView ok = new TextView(this);
        ok.setText("保存");
        ok.setTextSize(12.5f);
        ok.setTypeface(null, Typeface.BOLD);
        ok.setTextColor(0xFF04121E);
        ok.setGravity(Gravity.CENTER);
        ok.setBackground(Ui.grad(this, Ui.CY, 0xFF3FA8FF, 9));
        ok.setPadding(dp(18), dp(9), dp(18), dp(9));
        btnRow.addView(ok);
        box.addView(btnRow);

        final AlertDialog d = darkDialog(box);
        cancel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                d.dismiss();
            }
        });
        ok.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String dl = eDl.getText().toString().trim();
                if (dl.length() == 0) {
                    toast("下载 URL 必填");
                    return;
                }
                if (!dl.startsWith("http")) dl = "http://" + dl;
                String ul = eUl.getText().toString().trim();
                if (ul.length() > 0 && !ul.startsWith("http")) ul = "http://" + ul;

                Node nn = new Node();
                nn.id = base.id;
                nn.name = eName.getText().toString().trim();
                if (nn.name.length() == 0) nn.name = base.name;
                nn.city = eCity.getText().toString().trim();
                if (nn.city.length() == 0) nn.city = base.city;
                nn.isp = eIsp.getText().toString().trim();
                nn.region = base.region;
                nn.kind = base.kind;
                nn.distanceKm = base.distanceKm;
                nn.builtin = base.builtin;
                nn.dlUrl = dl;
                nn.ulUrl = ul;

                if (builtin) {
                    boolean found = false;
                    for (int i = 0; i < overrides.size(); i++) {
                        if (overrides.get(i).id.equals(base.id)) {
                            overrides.set(i, nn);
                            found = true;
                            break;
                        }
                    }
                    if (!found) overrides.add(nn);
                } else {
                    for (int i = 0; i < customNodes.size(); i++) {
                        if (customNodes.get(i).id.equals(base.id)) {
                            customNodes.set(i, nn);
                            break;
                        }
                    }
                }

                rebuildNodes();
                saveState();
                refreshNodeList();
                refreshNodeLabel();
                d.dismiss();
                toast("已保存：" + nn.name);
            }
        });
        d.show();
    }

    /** 添加自建节点：名称 / 城市 / 运营商 / 下载 URL / 上传 URL */
    private void addCustomNode() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(16), dp(18), dp(10));

        TextView title = new TextView(this);
        title.setText("添加自建节点");
        title.setTextSize(15);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(Ui.TXT);
        box.addView(title);

        final EditText eName = field("名称，如 上海电信自建", "", InputType.TYPE_CLASS_TEXT);
        final EditText eCity = field("城市，如 上海", "", InputType.TYPE_CLASS_TEXT);
        final EditText eIsp = field("运营商，如 中国电信", "", InputType.TYPE_CLASS_TEXT);
        final EditText eDl = field("下载 URL，如 http://host/100mb.bin", "",
                InputType.TYPE_TEXT_VARIATION_URI);
        final EditText eUl = field("上传 URL（可留空）", "", InputType.TYPE_TEXT_VARIATION_URI);

        box.addView(eName);
        box.addView(eCity);
        box.addView(eIsp);
        box.addView(eDl);
        box.addView(eUl);

        TextView tip = new TextView(this);
        tip.setTextSize(10);
        tip.setTextColor(Ui.DIM);
        tip.setLineSpacing(0, 1.25f);
        tip.setPadding(0, dp(8), 0, dp(4));
        tip.setText("下载 URL 指向 ≥100MB 静态文件；上传 URL 需能接收 POST 并返回 204/200，"
                + "留空则该节点只测下行。nginx 配置见 README。添加后自动勾选。");
        box.addView(tip);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setGravity(Gravity.END);
        btnRow.setPadding(0, dp(6), 0, 0);

        TextView cancel = new TextView(this);
        cancel.setText("取消");
        cancel.setTextSize(12.5f);
        cancel.setTextColor(Ui.SUB);
        cancel.setPadding(dp(14), dp(9), dp(14), dp(9));
        btnRow.addView(cancel);

        final TextView ok = new TextView(this);
        ok.setText("添加");
        ok.setTextSize(12.5f);
        ok.setTypeface(null, Typeface.BOLD);
        ok.setTextColor(0xFF04121E);
        ok.setGravity(Gravity.CENTER);
        ok.setBackground(Ui.grad(this, Ui.CY, 0xFF3FA8FF, 9));
        ok.setPadding(dp(18), dp(9), dp(18), dp(9));
        btnRow.addView(ok);
        box.addView(btnRow);

        final AlertDialog d = darkDialog(box);
        cancel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                d.dismiss();
            }
        });
        ok.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String name = eName.getText().toString().trim();
                String dl = eDl.getText().toString().trim();
                String ul = eUl.getText().toString().trim();
                if (dl.length() == 0) {
                    toast("下载 URL 必填");
                    return;
                }
                if (!dl.startsWith("http")) dl = "http://" + dl;
                if (ul.length() > 0 && !ul.startsWith("http")) ul = "http://" + ul;
                if (name.length() == 0) name = "自建节点";

                Node n = new Node();
                n.id = "custom-" + System.currentTimeMillis();
                n.name = name;
                n.city = eCity.getText().toString().trim();
                if (n.city.length() == 0) n.city = "自建";
                n.isp = eIsp.getText().toString().trim();
                n.region = "自建";
                n.kind = "custom";
                n.dlUrl = dl;
                n.ulUrl = ul;

                customNodes.add(n);
                selectedIds.add(n.id);
                rebuildNodes();
                saveState();
                refreshNodeList();
                refreshNodeLabel();
                d.dismiss();
                toast("已添加并勾选：" + n.name);
                log("已添加自建节点 " + n.name + " → " + dl);
            }
        });
        d.show();
    }

    private AlertDialog darkDialog(View content) {
        AlertDialog d = new AlertDialog.Builder(this).setView(content).create();
        return d;
    }

    private void discoverNodes() {
        new Thread(new Runnable() {
            public void run() {
                final List<Node> found = OoklaApi.fetch(30);
                if (found.isEmpty()) {
                    return;
                }
                ui.post(new Runnable() {
                    public void run() {
                        int added = 0;
                        for (Node n : found) {
                            boolean dup = false;
                            for (Node e : allNodes) {
                                if (e.id.equals(n.id) || e.dlUrl.equals(n.dlUrl)) {
                                    dup = true;
                                    break;
                                }
                            }
                            if (!dup) {
                                allNodes.add(n);
                                added++;
                            }
                        }
                        if (added > 0) {
                            refreshNodeLabel();
                            log("发现附近 " + found.size() + " 个节点，新增 " + added + " 个");
                        }
                    }
                });
            }
        }).start();
    }

    // ================= 测速 =================

    private void startTest() {
        if (running) return;
        if (!projSt && !projNodes && !projPing) {
            toast("请至少勾选一个测试项目");
            return;
        }

        final List<Node> chosen = new ArrayList<Node>();
        for (Node n : allNodes) {
            if (selectedIds.contains(n.id)) chosen.add(n);
        }
        if (projNodes && chosen.isEmpty()) {
            toast("请先选择测速节点");
            showNodePicker();
            return;
        }

        final List<String> customTargets = parseTargets(pingTargets);
        final boolean willMail = mailOn && mailReady();

        running = true;
        cancel.set(false);
        btnStart.setEnabled(true);
        btnStart.setText("终止测试");
        btnStart.setBackground(Ui.box(this, 0xFF2A1220, 16, 0xFFFF6B6B, 1));
        btnStart.setTextColor(0xFFFF8A8A);
        tvLog.setText("");
        gauge.reset();
        setMetric(tvDl, -1);
        setMetric(tvUl, -1);
        setMetric(tvPing, -1);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        // 预计耗时：网页版 70s / 多节点 28s+每节点13s / Ping 16s / 收尾 5s
        int est = 5;
        if (projSt) est += 70;
        if (projNodes) est += 28 + 13 * Math.max(0, chosen.size() - 1);
        if (projPing) est += 16;
        estSec = est;
        runStartAt = System.currentTimeMillis();
        pctFloor = 0;
        startProgress();

        new Thread(new Runnable() {
            public void run() {
                final TestResult r = new TestResult();
                r.pSt = projSt;
                r.pNodes = projNodes;
                r.pPing = projPing;
                String mailMsg = "";
                String exportPath = "";

                try {
                    r.timestamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
                    r.device = NetInfo.deviceName();
                    r.carrier = NetInfo.carrier(MainActivity.this);
                    r.netType = NetInfo.netType(MainActivity.this);
                    r.ip = NetInfo.publicIp();

                    log("时间 " + r.timestamp);
                    log("网络 " + r.netType + " · " + r.carrier + " · 出口 " + r.ip);
                    StringBuilder pj = new StringBuilder();
                    if (projSt) pj.append("网页版  ");
                    if (projNodes) pj.append("多节点  ");
                    if (projPing) pj.append("Ping");
                    log("项目 " + pj.toString().trim());
                    log("");

                    // ---------- 一 ----------
                    if (projSt && !cancel.get()) {
                        log("── ① Speedtest 网页版 ──");
                        markFloor(0.03);
                        phase("打开 speedtest.net…");
                        r.st = new TestResult.StResult();
                        SpeedtestWeb.Result sr = null;
                        try {
                            sr = SpeedtestWeb.run(MainActivity.this, webHost,
                                    new SpeedtestWeb.Log() {
                                        public void onLog(String s) {
                                            log(s);
                                        }
                                    },
                                    new SpeedtestWeb.Progress() {
                                        public void onPhase(String s, double v) {
                                            phase(s);
                                            if (v > 0) showSpeed(v, "网页版测速中");
                                        }
                                    }, cancel);
                        } catch (Throwable t) {
                            r.st.err = "异常: " + t;
                            log("  异常: " + t);
                        }
                        if (sr == null) sr = new SpeedtestWeb.Result();
                        if (sr.aborted) log("  网页版测速已终止");

                        // 网页版没出数 → 自动用 Ookla 协议直测同源节点，保证一定拿到结果
                        if (!sr.aborted && !sr.ok() && !cancel.get()) {
                            log("  网页版未出数，改用 Ookla 协议直测同源节点…");
                            markFloor(0.20);
                            phase("切换协议直测…");
                            Node best = null;
                            try {
                                List<Node> cand = OoklaApi.fetch(5);
                                for (Node n : cand) {
                                    if (cancel.get()) break;
                                    double rr = SpeedEngine.tcpRttMs(
                                            SpeedEngine.hostOf(n.dlUrl), SpeedEngine.portOf(n.dlUrl));
                                    if (rr >= 0) {
                                        best = n;
                                        sr.ping = rr;
                                        break;
                                    }
                                }
                            } catch (Throwable t) {
                                log("  节点探测失败: " + t);
                            }
                            if (best != null) {
                                log("  直测节点 " + best.label());
                                final long[] lu = new long[]{0};
                                phase("下载 " + best.label());
                                double dd = SpeedEngine.downloadMbps(best.dlUrl, THREADS, 2.0, DL_SEC,
                                        new SpeedEngine.Sample() {
                                            public void onRate(double mbps) {
                                                long n2 = System.currentTimeMillis();
                                                if (n2 - lu[0] < 200) return;
                                                lu[0] = n2;
                                                showSpeed(mbps, "协议直测");
                                            }
                                        });
                                double uu = -1;
                                if (dd > 0 && !cancel.get()) {
                                    phase("上传 " + best.label());
                                    uu = SpeedEngine.uploadMbps(best.ulUrl, THREADS, 2.0, UL_SEC, null);
                                }
                                if (dd > 0) {
                                    sr.dl = dd;
                                    sr.ul = uu;
                                    sr.server = best.label();
                                    sr.isp = best.isp;
                                    sr.err = null;
                                    sr.note = "网页版未出数，已用 Ookla 协议直测同源节点";
                                    log("  直测成功（Excel 中会标注来源）");
                                } else {
                                    log("  直测也失败");
                                }
                            } else {
                                log("  官方节点均不可达");
                            }
                        }

                        r.st.dl = sr.dl;
                        r.st.ul = sr.ul;
                        r.st.ping = sr.ping;
                        r.st.server = sr.server;
                        r.st.isp = sr.isp;
                        r.st.url = sr.url;
                        r.st.err = sr.err;
                        r.st.note = sr.note;
                        if (sr.ok()) {
                            if (sr.server.length() > 0) log("  服务器 " + sr.server);
                            log("  下载 " + fmt(sr.dl) + " Mbps");
                            if (sr.ul >= 0) log("  上传 " + fmt(sr.ul) + " Mbps");
                            if (sr.ping > 0) log("  Ping " + fmt(sr.ping) + " ms");
                            setMetric(tvDl, sr.dl);
                            setMetric(tvUl, sr.ul);
                            setMetric(tvPing, sr.ping);
                            showSpeed(sr.dl, "网页版");
                        } else {
                            log("  失败: " + (sr.err == null ? "无结果" : sr.err));
                        }
                        markFloor(0.34);
                        log("");
                    }

                    // ---------- 二 ----------
                    if (projNodes && !cancel.get()) {
                        log("── ② 多节点测速 ──");
                        markFloor(0.36);
                        phase("测节点延迟…");
                        final List<double[]> rtts = Collections.synchronizedList(new ArrayList<double[]>());
                        final List<Node> nodes = new ArrayList<Node>(chosen);
                        ExecutorService pe = Executors.newFixedThreadPool(Math.min(6, nodes.size()));
                        List<Future<double[]>> fs = new ArrayList<Future<double[]>>();
                        for (final Node n : nodes) {
                            fs.add(pe.submit(new Callable<double[]>() {
                                public double[] call() {
                                    String h = SpeedEngine.hostOf(n.dlUrl);
                                    int port = SpeedEngine.portOf(n.dlUrl);
                                    double rtt = h == null ? -1 : SpeedEngine.tcpRttMs(h, port);
                                    return new double[]{rtt};
                                }
                            }));
                        }
                        pe.shutdown();
                        for (int i = 0; i < fs.size(); i++) {
                            double rtt = -1;
                            try {
                                rtt = fs.get(i).get(20, TimeUnit.SECONDS)[0];
                            } catch (Throwable ignored) {
                            }
                            rtts.add(new double[]{i, rtt});
                            log("  " + pad(nodes.get(i).label(), 24)
                                    + (rtt >= 0 ? Math.round(rtt) + " ms" : "超时"));
                        }

                        List<Integer> order = new ArrayList<Integer>();
                        for (int i = 0; i < nodes.size(); i++) order.add(i);
                        Collections.sort(order, new Comparator<Integer>() {
                            public int compare(Integer a, Integer b) {
                                double ra = rttOf(rtts, a), rb = rttOf(rtts, b);
                                if (ra < 0) ra = 99999;
                                if (rb < 0) rb = 99999;
                                return Double.compare(ra, rb);
                            }
                        });

                        log("");
                        Node main = nodes.get(order.get(0));
                        double mainRtt = rttOf(rtts, order.get(0));
                        r.mainNode = main.label();
                        log("主节点 " + main.label());

                        phase("下载 " + main.label());
                        final long[] lastUi = new long[]{0};
                        double dl = SpeedEngine.downloadMbps(main.dlUrl, THREADS, 2.0, DL_SEC,
                                new SpeedEngine.Sample() {
                                    public void onRate(double mbps) {
                                        long now = System.currentTimeMillis();
                                        if (now - lastUi[0] < 150) return;
                                        lastUi[0] = now;
                                        showSpeed(mbps, "下载中");
                                    }
                                });
                        r.dlMain = dl;
                        setMetric(tvDl, dl);
                        markFloor(0.55);
                        log("  下载 " + fmt(dl) + " Mbps");

                        double ul = -1;
                        if (main.hasUpload()) {
                            phase("上传 " + main.label());
                            ul = SpeedEngine.uploadMbps(main.ulUrl, THREADS, 2.0, UL_SEC,
                                    new SpeedEngine.Sample() {
                                        public void onRate(double mbps) {
                                            long now = System.currentTimeMillis();
                                            if (now - lastUi[0] < 150) return;
                                            lastUi[0] = now;
                                            showSpeed(mbps, "上传中");
                                        }
                                    });
                            setMetric(tvUl, ul);
                            log("  上传 " + fmt(ul) + " Mbps");
                        } else {
                            log("  上传 该节点无上传端点");
                        }

                        double jit = SpeedEngine.jitterMs(SpeedEngine.hostOf(main.dlUrl),
                                SpeedEngine.portOf(main.dlUrl), 6);
                        r.jitter = jit;
                        setMetric(tvPing, mainRtt);
                        log("  延迟 " + (mainRtt >= 0 ? Math.round(mainRtt) + " ms" : "-")
                                + "  抖动 " + (jit >= 0 ? Math.round(jit) + " ms" : "-"));

                        TestResult.SiteResult ms = new TestResult.SiteResult();
                        ms.city = main.city;
                        ms.isp = main.isp;
                        ms.name = main.name;
                        ms.rttMs = mainRtt;
                        ms.dl = dl;
                        ms.ul = ul;
                        ms.jitter = jit;
                        ms.main = true;
                        ms.canUpload = main.hasUpload();
                        if (dl < 0) ms.err = "下载失败";
                        r.sites.add(ms);

                        gauge.setSpeed(dl, dl >= 0 ? "下载完成" : "失败");
                        log("");

                        for (int k = 1; k < order.size(); k++) {
                            if (cancel.get()) break;
                            Node n = nodes.get(order.get(k));
                            double rtt = rttOf(rtts, order.get(k));
                            phase("测试 " + n.label() + "  (" + (k + 1) + "/" + order.size() + ")");
                            log("→ " + n.label());
                            double d = SpeedEngine.downloadMbps(n.dlUrl, THREADS, 2.0, 6.0, null);
                            TestResult.SiteResult s = new TestResult.SiteResult();
                            s.city = n.city;
                            s.isp = n.isp;
                            s.name = n.name;
                            s.rttMs = rtt;
                            s.dl = d;
                            s.jitter = -1;
                            s.canUpload = n.hasUpload();
                            if (s.canUpload && !cancel.get()) {
                                phase("上传 " + n.label());
                                s.ul = SpeedEngine.uploadMbps(n.ulUrl, THREADS, 1.0, 5.0, null);
                            }
                            if (d < 0) s.err = "下载失败";
                            r.sites.add(s);
                            log("  下载 " + fmt(d) + " Mbps"
                                    + (s.canUpload ? "　上传 " + fmt(s.ul) + " Mbps" : "　(无上传端点)"));
                        }
                        markFloor(0.82);
                        log("");
                    }

                    // ---------- 三 ----------
                    if (projPing && !cancel.get()) {
                        final List<String[]> pingList = new ArrayList<String[]>();
                        for (Node n : chosen) {
                            String h = SpeedEngine.hostOf(n.dlUrl);
                            if (h != null && h.length() > 0) pingList.add(new String[]{h, "节点"});
                        }
                        for (String t : customTargets) {
                            pingList.add(new String[]{t, "自定义"});
                        }
                        final List<String[]> uniq = new ArrayList<String[]>();
                        for (String[] it : pingList) {
                            boolean dup = false;
                            for (String[] e : uniq) {
                                if (e[0].equalsIgnoreCase(it[0])) {
                                    dup = true;
                                    break;
                                }
                            }
                            if (!dup) uniq.add(it);
                        }

                        if (!uniq.isEmpty()) {
                            log("── ③ Ping 检测（" + uniq.size() + " 个目标） ──");
                            markFloor(0.84);
                            phase("Ping " + uniq.size() + " 个目标…");
                            ExecutorService px = Executors.newFixedThreadPool(Math.min(6, uniq.size()));
                            List<Future<TestResult.PingResult>> pf =
                                    new ArrayList<Future<TestResult.PingResult>>();
                            for (final String[] it : uniq) {
                                pf.add(px.submit(new Callable<TestResult.PingResult>() {
                                    public TestResult.PingResult call() {
                                        TestResult.PingResult pr = PingRunner.ping(it[0], PING_COUNT);
                                        if (pr == null) {
                                            pr = new TestResult.PingResult();
                                            pr.target = it[0];
                                            pr.err = "无输出";
                                        }
                                        pr.source = it[1];
                                        return pr;
                                    }
                                }));
                            }
                            px.shutdown();
                            for (Future<TestResult.PingResult> f : pf) {
                                try {
                                    TestResult.PingResult pr = f.get(45, TimeUnit.SECONDS);
                                    if (pr != null) {
                                        r.pings.add(pr);
                                        log("  " + pad(pr.target, 18) + "[" + pr.source + "] "
                                                + (pr.ok() ? pr.avg + " ms" : "不通")
                                                + "  丢包 " + (pr.loss >= 0
                                                ? Math.round(pr.loss) + "%" : "-"));
                                    }
                                } catch (Throwable ignored) {
                                }
                            }
                            markFloor(0.92);
                            log("");
                        }
                    }

                    // ---------- 落盘 ----------
                    markFloor(0.95);
                    phase("生成 Excel…");
                    log("── 报告 ──");
                    try {
                        byte[] xlsx = Report.xlsx(r);
                        String name = Report.fileName(r);
                        exportPath = Export.save(MainActivity.this, name, xlsx);
                        log("  Excel " + name + "  " + (xlsx.length / 1024) + " KB");
                        if (exportPath.length() > 0) {
                            log("  已保存 " + exportPath);
                        } else {
                            log("  保存失败，请检查存储空间");
                        }
                    } catch (Throwable t) {
                        log("  生成失败: " + t);
                    }

                    // ---------- 邮件 ----------
                    if (willMail) {
                        phase("发送邮件…");
                        try {
                            byte[] xlsx = Report.xlsx(r);
                            SmtpMailer.send(mailHost, mailPort, mailMode,
                                    mailFrom, mailPass, mailFrom, mailTo,
                                    Report.subject(r), Report.html(r),
                                    Report.fileName(r), xlsx);
                            mailMsg = "邮件已发送 → " + mailTo;
                            log("  邮件已发送 → " + mailTo);
                        } catch (Throwable t) {
                            mailMsg = "邮件发送失败：" + t;
                            log("  邮件失败: " + t);
                        }
                    } else {
                        mailMsg = mailOn ? "邮件未发送（配置不完整）" : "邮件未发送（未开启）";
                        log("  未发邮件：结果仅保存在本机");
                    }

                    phase("完成");
                } catch (Throwable t) {
                    log("异常: " + t);
                } finally {
                    final String fMail = mailMsg;
                    final String fPath = exportPath;
                    ui.post(new Runnable() {
                        public void run() {
                            running = false;
                            progActive = false;
                            finishProgress();
                            btnStart.setEnabled(true);
                            btnStart.setText(cancel.get() ? "已终止 · 重新测速" : "重新测速");
                            btnStart.setBackground(Ui.grad(MainActivity.this, Ui.CY, 0xFF3FA8FF, 16));
                            btnStart.setTextColor(0xFF04121E);
                            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                            lastExport = fPath;
                            showResult(r, fMail, fPath);
                        }
                    });
                }
            }
        }, "netprobe-run").start();
    }

    private void showResult(final TestResult r, String mailMsg, final String path) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(16), dp(18), dp(12));

        TextView title = new TextView(this);
        title.setText("测速完成");
        title.setTextSize(15);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(Ui.TXT);
        box.addView(title);

        TextView time = new TextView(this);
        time.setText(r.timestamp + "　" + r.netType);
        time.setTextSize(10);
        time.setTextColor(Ui.DIM);
        time.setPadding(0, dp(4), 0, dp(8));
        box.addView(time);

        TextView body = new TextView(this);
        body.setTextSize(11);
        body.setTextColor(Ui.SUB);
        body.setTypeface(Typeface.MONOSPACE);
        body.setLineSpacing(0, 1.3f);
        body.setText(summaryText(r));
        box.addView(body);

        TextView mail = new TextView(this);
        mail.setTextSize(10);
        mail.setTextColor(mailMsg.startsWith("邮件已发送") ? Ui.OK : Ui.DIM);
        mail.setPadding(0, dp(10), 0, 0);
        mail.setText(mailMsg.length() == 0 ? "邮件未发送" : mailMsg);
        box.addView(mail);

        if (path.length() > 0) {
            TextView p = new TextView(this);
            p.setText("已导出\n" + path);
            p.setTextSize(9.5f);
            p.setTextColor(Ui.DIM);
            p.setTextIsSelectable(true);
            p.setPadding(0, dp(4), 0, 0);
            box.addView(p);
        }

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.END);
        row.setPadding(0, dp(12), 0, 0);

        TextView close = new TextView(this);
        close.setText("关闭");
        close.setTextSize(12.5f);
        close.setTextColor(Ui.SUB);
        close.setPadding(dp(14), dp(9), dp(14), dp(9));
        row.addView(close);

        TextView share = new TextView(this);
        share.setText("导出 / 分享");
        share.setTextSize(12.5f);
        share.setTypeface(null, Typeface.BOLD);
        share.setTextColor(0xFF04121E);
        share.setGravity(Gravity.CENTER);
        share.setBackground(Ui.grad(this, Ui.CY, 0xFF3FA8FF, 9));
        share.setPadding(dp(16), dp(9), dp(16), dp(9));
        row.addView(share);
        box.addView(row);

        final AlertDialog d = darkDialog(box);
        close.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                d.dismiss();
            }
        });
        share.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Export.share(MainActivity.this, path);
            }
        });
        d.show();
    }

    private String summaryText(TestResult r) {
        StringBuilder sb = new StringBuilder();
        if (r.pSt) {
            if (r.st == null || r.st.err != null) {
                sb.append("① 网页版   失败\n");
            } else {
                sb.append("① 网页版   ↓").append(fmt(r.st.dl)).append("  ↑")
                        .append(r.st.ul > 0 ? fmt(r.st.ul) : "-")
                        .append("  ").append(r.st.ping > 0 ? fmt(r.st.ping) + "ms" : "-")
                        .append("\n");
            }
        }
        if (r.pNodes) {
            int ok = 0;
            for (TestResult.SiteResult s : r.sites) if (s.ok()) ok++;
            sb.append("② 多节点   ").append(ok).append("/").append(r.sites.size()).append(" 成功\n");
            int n = 0;
            for (TestResult.SiteResult s : r.sites) {
                if (n++ >= 3) break;
                sb.append("   ").append(shortName(s.city, s.name)).append("  ")
                        .append(s.ok() ? fmt(s.dl) + "Mbps" : "失败").append("\n");
            }
        }
        if (r.pPing) {
            int ok = 0;
            for (TestResult.PingResult p : r.pings) if (p.ok()) ok++;
            sb.append("③ Ping     ").append(ok).append("/").append(r.pings.size()).append(" 可达\n");
        }
        return sb.toString();
    }

    private static String shortName(String city, String name) {
        String c = city == null ? "" : city;
        String n = name == null ? "" : name;
        String s = (c + " " + n).trim();
        return s.length() > 16 ? s.substring(0, 16) + "…" : s;
    }

    private static double rttOf(List<double[]> list, int idx) {
        for (double[] d : list) {
            if ((int) d[0] == idx) return d[1];
        }
        return -1;
    }

    // ================= helpers =================

    private boolean mailReady() {
        return mailFrom.length() > 0 && mailPass.length() > 0 && mailTo.length() > 0;
    }

    private List<String> parseTargets(String raw) {
        List<String> out = new ArrayList<String>();
        if (raw == null) return out;
        Set<String> seen = new HashSet<String>();
        for (String p : raw.split("[\\s,;，；]+")) {
            String t = p.trim();
            if (t.length() > 0 && seen.add(t)) out.add(t);
        }
        return out;
    }

    private void refreshNetInfo() {
        new Thread(new Runnable() {
            public void run() {
                final String carrier = NetInfo.carrier(MainActivity.this);
                final String type = NetInfo.netType(MainActivity.this);
                final String ip = NetInfo.publicIp();
                ui.post(new Runnable() {
                    public void run() {
                        tvEnv.setText(type + " · " + carrier + " · 出口 " + ip);
                        setEnvDot(type);
                    }
                });
            }
        }).start();
    }

    private void refreshEnvLine() {
        String type = NetInfo.netType(this);
        setEnvDot(type);
    }

    private void setEnvDot(String type) {
        int color = Ui.SUB;
        if (type.startsWith("Wi-Fi")) color = Ui.OK;
        else if (type.startsWith("移动数据")) color = Ui.WARN;
        else if (type.startsWith("有线")) color = Ui.CY;
        else if (type.startsWith("无网络")) color = Ui.BAD;
        if (envDot != null) envDot.setBackground(Ui.dot(this, color));
    }

    // ---------- 进度条 ----------

    private void startProgress() {
        progActive = true;
        pctFloor = 0;
        if (progTick != null) ui.removeCallbacks(progTick);
        progTick = new Runnable() {
            public void run() {
                if (!progActive) return;
                long el = (System.currentTimeMillis() - runStartAt) / 1000;
                double byTime = estSec <= 0 ? 0 : el * 100.0 / estSec;
                double pct = Math.max(byTime, pctFloor * 100.0);
                if (pct > 99) pct = 99;
                tvEta.setText("已用 " + clock((int) el) + " · 预计 " + clock(estSec)
                        + (el < estSec ? " · 剩余 " + clock(estSec - (int) el) : " · 收尾中"));
                tvPct.setText(Math.round(pct) + "%");
                setBar(pct / 100.0);
                ui.postDelayed(this, 500);
            }
        };
        ui.post(new Runnable() {
            public void run() {
                progBox.setVisibility(View.VISIBLE);
                tvEta.setText("已用 0s · 预计 " + clock(estSec));
                tvPct.setText("0%");
                tvStage.setText("准备中…");
                setBar(0.01);
            }
        });
        ui.postDelayed(progTick, 400);
    }

    private void setBar(double ratio) {
        if (ratio < 0.01) ratio = 0.01;
        if (ratio > 1) ratio = 1;
        LinearLayout.LayoutParams a = (LinearLayout.LayoutParams) barFill.getLayoutParams();
        LinearLayout.LayoutParams b = (LinearLayout.LayoutParams) barRest.getLayoutParams();
        a.weight = (float) (ratio * 1000);
        b.weight = (float) ((1 - ratio) * 1000);
        barFill.setLayoutParams(a);
        barRest.setLayoutParams(b);
    }

    private void finishProgress() {
        if (progTick != null) ui.removeCallbacks(progTick);
        progActive = false;
        setBar(1);
        tvPct.setText("100%");
        tvEta.setText("用时 " + clock((int) ((System.currentTimeMillis() - runStartAt) / 1000)));
        ui.postDelayed(new Runnable() {
            public void run() {
                if (!running) progBox.setVisibility(View.GONE);
            }
        }, 3000);
    }

    /** 抬高进度下限，避免时间估算把阶段卡在低位 */
    private void markFloor(double p) {
        if (p > pctFloor) pctFloor = p;
    }

    private static String clock(int s) {
        if (s < 0) s = 0;
        if (s < 60) return s + "s";
        return (s / 60) + ":" + String.format(Locale.US, "%02d", s % 60);
    }

    private void phase(final String s) {
        ui.post(new Runnable() {
            public void run() {
                gauge.setPhase(s);
                if (tvStage != null) tvStage.setText(s);
            }
        });
    }

    private void showSpeed(final double mbps, final String p) {
        ui.post(new Runnable() {
            public void run() {
                gauge.setSpeed(mbps, p);
            }
        });
    }

    private void setMetric(final TextView tv, final double v) {
        ui.post(new Runnable() {
            public void run() {
                if (v >= 0) {
                    tv.setText(fmt(v));
                    tv.setTextColor(Ui.TXT);
                } else {
                    tv.setText("--");
                    tv.setTextColor(Ui.DIM);
                }
            }
        });
    }

    private void log(final String s) {
        ui.post(new Runnable() {
            public void run() {
                tvLog.append(s + "\n");
                svLog.post(new Runnable() {
                    public void run() {
                        svLog.fullScroll(View.FOCUS_DOWN);
                    }
                });
            }
        });
    }

    private void toast(final String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return Ui.dp(this, v);
    }

    private static String fmt(double v) {
        if (v < 0) return "--";
        return String.format(Locale.US, "%.2f", v);
    }

    private static String pad(String s, int len) {
        StringBuilder sb = new StringBuilder(s == null ? "" : s);
        while (sb.length() < len) sb.append(' ');
        return sb.toString();
    }
}
