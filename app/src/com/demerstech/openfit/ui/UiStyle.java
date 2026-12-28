package com.demerstech.openfit.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;

public final class UiStyle {
    public static final int C_BG        = 0xFF0A0C0F;
    public static final int C_CARD_TOP  = 0xFF181D25;
    public static final int C_CARD_BOT  = 0xFF13171D;
    public static final int C_CARD2     = 0xFF1A1F27;
    public static final int C_NAV_BG    = 0xFF12161C;
    public static final int C_LINE      = 0xFF232A34;
    public static final int C_STEP_BG   = 0xFF222933;
    public static final int C_STEP_LINE = 0xFF2C3542;
    public static final int C_TEXT      = 0xFFF3F5F7;
    public static final int C_SUB       = 0xFFC5CDD8;
    public static final int C_MUTED     = 0xFF8A94A3;
    public static final int C_DIM       = 0xFF5C6675;
    public static final int C_LIME      = 0xFFD6FF4B;
    public static final int C_LIME_HI   = 0xFFE4FF78;
    public static final int C_LIME_LO   = 0xFFC6F236;
    public static final int C_INK       = 0xFF0B0D10;
    public static final int C_STOP_BG   = 0xFF2A1618;
    public static final int C_STOP_LINE = 0xFF5A2A2E;
    public static final int C_STOP_TXT  = 0xFFFF8A8A;

    public static final int C_Z1        = 0xFF6EA8FF;
    public static final int C_Z2        = 0xFF4FD1A5;
    public static final int C_Z3        = 0xFFD6FF4B;
    public static final int C_Z4        = 0xFFFFB547;
    public static final int C_Z5        = 0xFFFF6B6B;

    public static final int C_WATTS     = 0xFFD6FF4B;
    public static final int C_HR        = 0xFFFF7A8A;
    public static final int C_RPM       = 0xFF7CC4FF;

    private static Typeface tfRegular;
    private static Typeface tfSemiBold;
    private static Typeface tfBold;

    public static void init(Context ctx) {
        if (tfRegular != null) return;
        try {
            tfRegular = Typeface.createFromAsset(ctx.getAssets(), "fonts/font_regular.ttf");
            tfSemiBold = Typeface.createFromAsset(ctx.getAssets(), "fonts/font_semibold.ttf");
            tfBold = Typeface.createFromAsset(ctx.getAssets(), "fonts/font_bold.ttf");
        } catch (Exception e) {
            tfRegular = Typeface.SANS_SERIF;
            tfSemiBold = Typeface.DEFAULT_BOLD;
            tfBold = Typeface.DEFAULT_BOLD;
        }
    }

    public static Typeface regular() { return tfRegular != null ? tfRegular : Typeface.SANS_SERIF; }
    public static Typeface semibold() { return tfSemiBold != null ? tfSemiBold : Typeface.DEFAULT_BOLD; }
    public static Typeface bold() { return tfBold != null ? tfBold : Typeface.DEFAULT_BOLD; }

    public static int dp(Context ctx, int v) {
        float d = ctx.getResources().getDisplayMetrics().density;
        return Math.round(v * d);
    }

    public static int zoneColor(int zone) {
        if (zone <= 1) return C_Z1;
        if (zone == 2) return C_Z2;
        if (zone == 3) return C_Z3;
        if (zone == 4) return C_Z4;
        return C_Z5;
    }

    public static int parseColorSafe(String hex, int fallback) {
        try {
            if (hex != null && hex.length() > 0) return Color.parseColor(hex);
        } catch (Exception ignored) {
        }
        return fallback;
    }

    public static GradientDrawable cardDrawable(Context ctx, int radiusDp) {
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] { C_CARD_TOP, C_CARD_BOT });
        d.setCornerRadius(dp(ctx, radiusDp));
        d.setStroke(dp(ctx, 1), C_LINE);
        return d;
    }

    public static GradientDrawable solidDrawable(Context ctx, int fillColor, int strokeColor, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillColor);
        d.setCornerRadius(dp(ctx, radiusDp));
        if (strokeColor != 0) d.setStroke(dp(ctx, 1), strokeColor);
        return d;
    }

    public static GradientDrawable limeGradient(Context ctx, int radiusDp) {
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[] { 0xFFE6FF86, 0xFFC6F236, 0xFFA9D62A });
        d.setCornerRadius(dp(ctx, radiusDp));
        return d;
    }

    public static GradientDrawable circleDrawable(int fillColor, int strokeColor, int strokePx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fillColor);
        if (strokeColor != 0 && strokePx > 0) d.setStroke(strokePx, strokeColor);
        return d;
    }

    public static StateListDrawable pressableSolid(Context ctx, int normalFill, int pressedFill, int strokeColor, int radiusDp) {
        StateListDrawable st = new StateListDrawable();
        st.addState(new int[] { android.R.attr.state_pressed }, solidDrawable(ctx, pressedFill, strokeColor, radiusDp));
        st.addState(new int[] {}, solidDrawable(ctx, normalFill, strokeColor, radiusDp));
        return st;
    }

    public static StateListDrawable pressableLime(Context ctx, int radiusDp) {
        StateListDrawable st = new StateListDrawable();
        st.addState(new int[] { android.R.attr.state_pressed }, solidDrawable(ctx, 0xFFAED92A, 0, radiusDp));
        st.addState(new int[] {}, limeGradient(ctx, radiusDp));
        return st;
    }

    @SuppressWarnings("deprecation")
    public static void setBg(View v, android.graphics.drawable.Drawable d) {
        v.setBackgroundDrawable(d);
    }
}
