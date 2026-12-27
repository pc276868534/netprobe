package com.hutch.netprobe;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

import java.util.Locale;

/** 测速仪表盘：270° 渐变圆弧 + 外圈刻度 + 中心速度 */
public class GaugeView extends View {

    private final Paint pTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pArc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pValue = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pUnit = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pPhase = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pTick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();

    private float progress = 0f;
    private String value = "0.00";
    private String unit = "Mbps";
    private String phase = "待机";
    private int accent = Ui.CY;

    public GaugeView(Context c) {
        super(c);
        pTrack.setStyle(Paint.Style.STROKE);
        pTrack.setStrokeCap(Paint.Cap.ROUND);
        pTrack.setColor(0xFF16263B);

        pArc.setStyle(Paint.Style.STROKE);
        pArc.setStrokeCap(Paint.Cap.ROUND);

        pGlow.setStyle(Paint.Style.STROKE);
        pGlow.setStrokeCap(Paint.Cap.ROUND);
        pGlow.setAlpha(46);

        pValue.setColor(Ui.TXT);
        pValue.setTextAlign(Paint.Align.CENTER);
        pValue.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));

        pUnit.setColor(Ui.SUB);
        pUnit.setTextAlign(Paint.Align.CENTER);

        pPhase.setColor(accent);
        pPhase.setTextAlign(Paint.Align.CENTER);

        pTick.setStyle(Paint.Style.STROKE);
        pTick.setStrokeCap(Paint.Cap.ROUND);
        pTick.setStrokeWidth(Ui.dp(c, 1.6f));
        pTick.setColor(0xFF223650);
    }

    public void setAccent(int color) {
        accent = color;
        pPhase.setColor(color);
        invalidate();
    }

    public void setSpeed(double mbps, String phase) {
        double v = Math.max(0, mbps);
        progress = (float) (Math.log10(1 + v) / Math.log10(1001));
        if (progress > 1f) progress = 1f;
        if (v >= 1000) {
            value = String.format(Locale.US, "%.2f", v / 1000);
            unit = "Gbps";
        } else {
            value = String.format(Locale.US, "%.2f", v);
            unit = "Mbps";
        }
        this.phase = phase;
        invalidate();
    }

    public void setPhase(String phase) {
        this.phase = phase;
        invalidate();
    }

    public void reset() {
        progress = 0f;
        value = "0.00";
        unit = "Mbps";
        phase = "待机";
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        if (width <= 0) width = 720;
        setMeasuredDimension(width, (int) (width * 0.76f));
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth();
        int h = getHeight();
        float cx = w / 2f;
        float cy = h * 0.50f;
        float r = Math.min(w * 0.335f, h * 0.405f);
        float stroke = r * 0.115f;

        pTrack.setStrokeWidth(stroke);
        pArc.setStrokeWidth(stroke);
        pGlow.setStrokeWidth(stroke * 2.0f);
        oval.set(cx - r, cy - r, cx + r, cy + r);

        LinearGradient sh = new LinearGradient(cx - r, cy - r, cx + r, cy + r,
                new int[]{Ui.CY, 0xFF3FA8FF, Ui.BLUE}, null, Shader.TileMode.CLAMP);
        pArc.setShader(sh);
        pGlow.setShader(sh);

        // 外圈刻度
        int ticks = 36;
        for (int i = 0; i <= ticks; i++) {
            double a = Math.toRadians(135 + 270.0 * i / ticks);
            float r1 = r + stroke * 0.78f;
            float r2 = r + stroke * (i % 6 == 0 ? 1.50f : 1.18f);
            boolean on = progress > 0.002f && (i / (float) ticks) <= progress + 0.001f;
            pTick.setColor(on ? accent : 0xFF223650);
            c.drawLine(cx + (float) (Math.cos(a) * r1), cy + (float) (Math.sin(a) * r1),
                    cx + (float) (Math.cos(a) * r2), cy + (float) (Math.sin(a) * r2), pTick);
        }

        c.drawArc(oval, 135f, 270f, false, pTrack);
        if (progress > 0.002f) {
            c.drawArc(oval, 135f, 270f * progress, false, pGlow);
            c.drawArc(oval, 135f, 270f * progress, false, pArc);
        }

        pValue.setTextSize(r * 0.58f);
        float maxTextW = (r - stroke * 0.4f) * 1.70f;
        float textW = pValue.measureText(value);
        if (textW > maxTextW && textW > 0) {
            pValue.setTextSize(r * 0.58f * maxTextW / textW);
        }
        pUnit.setTextSize(r * 0.150f);
        pPhase.setTextSize(r * 0.145f);

        c.drawText(value, cx, cy + r * 0.12f, pValue);
        c.drawText(unit, cx, cy + r * 0.38f, pUnit);
        c.drawText(phase, cx, cy + r * 0.63f, pPhase);
    }
}
