package com.hutch.netprobe;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;

/** 统一的暗色主题：配色、圆角、渐变、描边 */
public final class Ui {

    public static final int BG_TOP = 0xFF050A12;
    public static final int BG_BOT = 0xFF0B1626;
    public static final int CARD = 0xFF0F1B2D;
    public static final int CARD2 = 0xFF13233A;
    public static final int FIELD = 0xFF0A1524;
    public static final int LINE = 0xFF1D3149;

    public static final int CY = 0xFF25E1FF;
    public static final int BLUE = 0xFF2F7BFF;
    public static final int TXT = 0xFFE9F2FF;
    public static final int SUB = 0xFF8397B4;
    public static final int DIM = 0xFF4E637F;

    public static final int OK = 0xFF2BE38B;
    public static final int BAD = 0xFFFF5C6C;
    public static final int WARN = 0xFFFFB44D;

    private Ui() {
    }

    public static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics());
    }

    public static GradientDrawable box(Context c, int fill, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }

    public static GradientDrawable box(Context c, int fill, float radiusDp, int stroke, float strokeDp) {
        GradientDrawable d = box(c, fill, radiusDp);
        d.setStroke(dp(c, strokeDp), stroke);
        return d;
    }

    public static GradientDrawable grad(Context c, int from, int to, float radiusDp) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{from, to});
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }

    public static GradientDrawable page(Context c) {
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{BG_TOP, BG_BOT});
    }

    public static GradientDrawable dot(Context c, int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        return d;
    }
}
