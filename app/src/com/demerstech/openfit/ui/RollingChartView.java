package com.demerstech.openfit.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import com.demerstech.openfit.HistoryStore;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Session chart for Watts / Heart rate / RPM.
 * 0.4.1: every mode draws a legend (swatch + name + unit + latest value), axis labels and faint gridlines.
 *  - MODE_FULL (Live dashboard + Summary): legend row on top, left y-axis = Watts (W),
 *    right y-axis = Heart rate (bpm) when HR exists (else RPM), RPM scaled independently with its
 *    own min/max printed in the legend, x-axis elapsed mm:ss ("now" on the live chart).
 *  - MODE_SPARK (Minimal live): legend row + per-series min/max at the left/right edges + time labels.
 *  - MODE_MINI (Home last workout): watts-only sparkline with W min/max and start/end time.
 */
public class RollingChartView extends View {
    public static final int MODE_FULL = 0;
    public static final int MODE_SPARK = 1;
    public static final int MODE_MINI = 2;

    private int mode = MODE_FULL;
    private boolean liveDot = false;
    private final List<HistoryStore.Sample> data = new ArrayList<HistoryStore.Sample>();

    private final float d;
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint vGridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axisPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wattsPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hrPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rpmPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint legendPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint legendValPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint swatchPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF swatch = new RectF();

    private final Path pathW = new Path();
    private final Path pathArea = new Path();
    private final Path pathH = new Path();
    private final Path pathR = new Path();

    public RollingChartView(Context ctx, int mode) {
        super(ctx);
        this.mode = mode;
        d = ctx.getResources().getDisplayMetrics().density;

        gridPaint.setColor(0xFF232A34);
        gridPaint.setStrokeWidth(1f);
        vGridPaint.setColor(0xFF1D232C);
        vGridPaint.setStrokeWidth(1f);
        axisPaint.setColor(0xFF303945);
        axisPaint.setStrokeWidth(1f);

        wattsPaint.setColor(UiStyle.C_WATTS);
        wattsPaint.setStyle(Paint.Style.STROKE);
        wattsPaint.setStrokeCap(Paint.Cap.ROUND);
        wattsPaint.setStrokeJoin(Paint.Join.ROUND);
        wattsPaint.setStrokeWidth((mode == MODE_MINI ? 2.2f : 2.6f) * d);

        hrPaint.setColor(UiStyle.C_HR);
        hrPaint.setStyle(Paint.Style.STROKE);
        hrPaint.setStrokeCap(Paint.Cap.ROUND);
        hrPaint.setStrokeJoin(Paint.Join.ROUND);
        hrPaint.setStrokeWidth(2.2f * d);

        rpmPaint.setColor(UiStyle.C_RPM);
        rpmPaint.setStyle(Paint.Style.STROKE);
        rpmPaint.setStrokeCap(Paint.Cap.ROUND);
        rpmPaint.setStrokeJoin(Paint.Join.ROUND);
        rpmPaint.setStrokeWidth(2.0f * d);

        fillPaint.setStyle(Paint.Style.FILL);

        dotPaint.setColor(UiStyle.C_LIME);
        dotPaint.setStyle(Paint.Style.FILL);
        dotStroke.setColor(UiStyle.C_BG);
        dotStroke.setStyle(Paint.Style.STROKE);
        dotStroke.setStrokeWidth(2.2f * d);

        textPaint.setColor(0xFF9AA4B2);
        textPaint.setTextSize((mode == MODE_FULL ? 11f : 9.5f) * d);
        textPaint.setTypeface(UiStyle.semibold());

        legendPaint.setColor(0xFFC5CDD8);
        legendPaint.setTextSize((mode == MODE_FULL ? 11.5f : 10f) * d);
        legendPaint.setTypeface(UiStyle.semibold());

        legendValPaint.setColor(UiStyle.C_TEXT);
        legendValPaint.setTextSize((mode == MODE_FULL ? 12f : 10.5f) * d);
        legendValPaint.setTypeface(UiStyle.bold());

        swatchPaint.setStyle(Paint.Style.FILL);
    }

    public void setLiveDot(boolean show) {
        this.liveDot = show;
        invalidate();
    }

    public void setSamples(List<HistoryStore.Sample> samples) {
        data.clear();
        if (samples != null && !samples.isEmpty()) {
            int n = samples.size();
            int maxPts = (mode == MODE_MINI) ? 40 : 96;
            if (n <= maxPts) {
                data.addAll(samples);
            } else {
                for (int i = 0; i < maxPts; i++) {
                    int idx = (int) ((long) i * (n - 1) / (maxPts - 1));
                    data.add(samples.get(idx));
                }
            }
        }
        invalidate();
    }

    private static String mmss(int sec) {
        if (sec < 0) sec = 0;
        return String.format(Locale.US, "%d:%02d", sec / 60, sec % 60);
    }

    private static String fmtTick(double v) {
        if (Math.abs(v - Math.rint(v)) < 0.01) return Long.toString(Math.round(v));
        return String.format(Locale.US, "%.1f", v);
    }

    /** Nice tick step (1/2/5 x 10^k). */
    private static double niceStep(double range, int targetTicks) {
        if (range <= 0) range = 1;
        double raw = range / Math.max(1, targetTicks);
        double mag = Math.pow(10, Math.floor(Math.log10(raw)));
        double norm = raw / mag;
        double s;
        if (norm <= 1.0) s = 1;
        else if (norm <= 2.0) s = 2;
        else if (norm <= 5.0) s = 5;
        else s = 10;
        return s * mag;
    }

    private static final class Axis {
        double lo, hi, step;
    }

    /** Axis from 0 (or below data min if negative) to a nice max above data max. */
    private static Axis axisFromZero(double minV, double maxV, double minTop, int ticks) {
        Axis a = new Axis();
        double top = Math.max(maxV, minTop);
        top = top + Math.max(1.0, (top - Math.min(0, minV)) * 0.08);
        a.lo = Math.min(0, Math.floor(minV));
        a.step = niceStep(top - a.lo, ticks);
        a.hi = a.lo + Math.ceil((top - a.lo) / a.step - 1e-9) * a.step;
        if (a.hi <= a.lo) a.hi = a.lo + a.step;
        return a;
    }

    /** Auto-fit axis around data (used for HR / RPM where values sit well above zero). */
    private static Axis axisFit(double minV, double maxV, double minSpan, int ticks) {
        Axis a = new Axis();
        if (maxV - minV < minSpan) {
            double mid = (minV + maxV) / 2.0;
            minV = mid - minSpan / 2.0;
            maxV = mid + minSpan / 2.0;
        }
        double pad = (maxV - minV) * 0.10;
        minV -= pad;
        maxV += pad;
        a.step = niceStep(maxV - minV, ticks);
        a.lo = Math.floor(minV / a.step) * a.step;
        a.hi = Math.ceil(maxV / a.step) * a.step;
        // RPM and heart rate are never negative; padding must not invent a negative axis.
        if (a.lo < 0) a.lo = 0;
        if (a.hi <= a.lo) a.hi = a.lo + a.step;
        return a;
    }

    private float yOf(double v, Axis a, float top, float plotH) {
        double frac = (v - a.lo) / Math.max(1e-6, a.hi - a.lo);
        if (frac < 0) frac = 0;
        if (frac > 1) frac = 1;
        return top + plotH * (float) (1.0 - frac);
    }

    private float baseline(Paint p, float cy) {
        Paint.FontMetrics fm = p.getFontMetrics();
        return cy - (fm.ascent + fm.descent) / 2f;
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth();
        int h = getHeight();
        if (w <= 4 || h <= 4) return;

        int n = data.size();
        boolean full = (mode == MODE_FULL);

        // ---- series stats ----
        double minW = 1e9, maxW = -1e9, minH = 1e9, maxH = -1e9, minR = 1e9, maxR = -1e9;
        boolean hasHr = false;
        for (int i = 0; i < n; i++) {
            HistoryStore.Sample s = data.get(i);
            if (s.watts < minW) minW = s.watts;
            if (s.watts > maxW) maxW = s.watts;
            if (s.rpm < minR) minR = s.rpm;
            if (s.rpm > maxR) maxR = s.rpm;
            if (s.hr > 0) {
                hasHr = true;
                if (s.hr < minH) minH = s.hr;
                if (s.hr > maxH) maxH = s.hr;
            }
        }
        if (n == 0) { minW = 0; maxW = 100; minR = 40; maxR = 80; }
        boolean showHr = hasHr && mode != MODE_MINI;
        boolean showRpm = (mode != MODE_MINI) && !(mode == MODE_SPARK && !hasHr && false);
        if (mode == MODE_MINI) showRpm = false;

        HistoryStore.Sample last = n > 0 ? data.get(n - 1) : null;
        int lastHr = 0;
        for (int i = n - 1; i >= 0; i--) { if (data.get(i).hr > 0) { lastHr = data.get(i).hr; break; } }

        // ---- layout bands ----
        float legendH = full ? 20f * d : (mode == MODE_SPARK ? 15f * d : 0f);
        float xLabelH = full ? 17f * d : 13f * d;
        float padT = legendH + 3f * d;
        float padB = xLabelH;
        float padL, padR;
        if (mode == MODE_MINI) {
            padL = 26f * d;
            padR = 4f * d;
        } else if (full) {
            padL = 34f * d;
            padR = 36f * d;
        } else {
            padL = 24f * d;
            padR = (mode == MODE_SPARK && showHr) ? 26f * d : 6f * d;
        }
        float plotL = padL, plotR = w - padR;
        float plotT = padT, plotB = h - padB;
        float plotW = plotR - plotL, plotH = plotB - plotT;
        if (plotW <= 8 || plotH <= 8) return;

        // ---- axes ----
        Axis aw = axisFromZero(n > 0 ? minW : 0, n > 0 ? maxW : 100, 50, full ? 4 : 1);
        Axis ah = showHr ? axisFit(minH, maxH, 30, full ? 4 : 1) : null;
        Axis ar = showRpm ? axisFit(n > 0 ? minR : 40, n > 0 ? maxR : 80, 20, full ? 4 : 1) : null;
        Axis right = showHr ? ah : (full ? ar : null);

        // ---- legend row ----
        if (mode != MODE_MINI) drawLegend(c, w, legendH, last, lastHr, showHr, showRpm, ar, n > 0);

        // ---- gridlines + y labels ----
        float tickTxt = full ? 11f * d : 9.5f * d;
        textPaint.setTextSize(tickTxt);
        if (n >= 2 || full) {
            // left axis (Watts)
            int steps = (int) Math.round((aw.hi - aw.lo) / aw.step);
            if (!full && steps > 1) steps = 1; // mini/spark: only min & max labels
            for (int k = 0; k <= steps; k++) {
                double v = full ? aw.lo + aw.step * k : (k == 0 ? aw.lo : aw.hi);
                float y = yOf(v, aw, plotT, plotH);
                c.drawLine(plotL, y, plotR, y, (k == 0) ? axisPaint : gridPaint);
                textPaint.setColor(0xFFB9C77E);
                textPaint.setTextAlign(Paint.Align.RIGHT);
                float ty = baseline(textPaint, y);
                if (k == steps) ty = Math.max(ty, plotT + tickTxt * 0.8f);
                c.drawText(fmtTick(v), plotL - 5f * d, ty, textPaint);
            }
            // left axis unit
            textPaint.setColor(UiStyle.C_WATTS);
            textPaint.setTextAlign(Paint.Align.RIGHT);
            textPaint.setTextSize(full ? 10f * d : 9f * d);
            c.drawText("W", plotL - 5f * d, legendH - 3f * d, textPaint);
            textPaint.setTextSize(tickTxt);

            if (full && right != null) {
                int rs = (int) Math.round((right.hi - right.lo) / right.step);
                for (int k = 0; k <= rs; k++) {
                    double v = right.lo + right.step * k;
                    float y = yOf(v, right, plotT, plotH);
                    textPaint.setColor(showHr ? 0xFFE39AA4 : 0xFF9CC4EA);
                    textPaint.setTextAlign(Paint.Align.LEFT);
                    float ty = baseline(textPaint, y);
                    if (k == rs) ty = Math.max(ty, plotT + tickTxt * 0.8f);
                    c.drawText(fmtTick(v), plotR + 5f * d, ty, textPaint);
                }
                textPaint.setTextSize(10f * d);
                textPaint.setColor(showHr ? UiStyle.C_HR : UiStyle.C_RPM);
                textPaint.setTextAlign(Paint.Align.LEFT);
                c.drawText(showHr ? "bpm" : "rpm", plotR + 5f * d, legendH - 3f * d, textPaint);
                textPaint.setTextSize(tickTxt);
            } else if (!full) {
                // spark/mini: per-series max/min at edges
                textPaint.setTextSize(9.5f * d);
                if (mode == MODE_SPARK && showHr && ah != null) {
                    textPaint.setColor(0xFFE39AA4);
                    textPaint.setTextAlign(Paint.Align.LEFT);
                    c.drawText(fmtTick(ah.hi), plotR + 4f * d, baseline(textPaint, plotT), textPaint);
                    c.drawText(fmtTick(ah.lo), plotR + 4f * d, baseline(textPaint, plotB), textPaint);
                    textPaint.setColor(UiStyle.C_HR);
                    textPaint.setTextAlign(Paint.Align.LEFT);
                    c.drawText("bpm", plotR + 4f * d, legendH - 2f * d, textPaint);
                }
            }
        }

        if (n < 2) {
            if (full) {
                textPaint.setColor(0xFF8A94A3);
                textPaint.setTextAlign(Paint.Align.CENTER);
                textPaint.setTextSize(12f * d);
                c.drawText("Start pedaling to record the live graph", (plotL + plotR) / 2f, baseline(textPaint, (plotT + plotB) / 2f), textPaint);
            }
            // x labels still drawn below for context
        }

        // ---- x positions by elapsed time ----
        int t0 = n > 0 ? data.get(0).t : 0;
        int tEnd = n > 0 ? data.get(n - 1).t : 0;
        int span = Math.max(1, tEnd - t0);
        float[] xs = new float[Math.max(n, 1)];
        boolean timeBased = n >= 2 && (tEnd - t0) >= (n - 1) / 2; // sane timestamps
        for (int i = 0; i < n; i++) {
            if (timeBased) xs[i] = plotL + plotW * (data.get(i).t - t0) / (float) span;
            else xs[i] = plotL + plotW * i / (float) Math.max(1, n - 1);
        }

        // ---- x gridlines + labels ----
        int ticks = full ? 5 : (mode == MODE_MINI ? 2 : 3);
        if (n >= 2 && span < ticks - 1) ticks = Math.max(2, span + 1);
        textPaint.setTextSize(full ? 11f * d : 9.5f * d);
        textPaint.setColor(0xFF9AA4B2);
        int prevSec = Integer.MIN_VALUE;
        for (int i = 0; i < ticks; i++) {
            float x = plotL + plotW * i / (float) (ticks - 1);
            if (i > 0 && i < ticks - 1) c.drawLine(x, plotT, x, plotB, vGridPaint);
            int sec = (n >= 2) ? t0 + (span * i) / (ticks - 1) : 0;
            if (n < 2) continue;
            String lb = mmss(sec);
            if (liveDot && i == ticks - 1) lb = "now · " + lb;
            if (sec == prevSec) continue;
            prevSec = sec;
            if (i == 0) textPaint.setTextAlign(Paint.Align.LEFT);
            else if (i == ticks - 1) textPaint.setTextAlign(Paint.Align.RIGHT);
            else textPaint.setTextAlign(Paint.Align.CENTER);
            c.drawText(lb, x, h - 3f * d, textPaint);
        }
        if (n >= 2 && !liveDot && full) {
            // summary: axis caption at far left is already 0:00; nothing extra
        }

        if (n < 2) return;

        // ---- series paths ----
        float[] wy = new float[n], hy = new float[n], ry = new float[n];
        for (int i = 0; i < n; i++) {
            HistoryStore.Sample s = data.get(i);
            wy[i] = yOf(s.watts, aw, plotT, plotH);
            if (ar != null) ry[i] = yOf(s.rpm, ar, plotT, plotH);
            if (ah != null) {
                double hv = s.hr > 0 ? s.hr : ah.lo;
                hy[i] = yOf(hv, ah, plotT, plotH);
            }
        }

        c.save();
        c.clipRect(plotL - 1, plotT - 4 * d, plotR + 1, plotB + 4 * d);

        buildSmoothPath(pathW, xs, wy, n);
        if (mode != MODE_SPARK) {
            pathArea.set(pathW);
            pathArea.lineTo(xs[n - 1], plotB);
            pathArea.lineTo(xs[0], plotB);
            pathArea.close();
            fillPaint.setShader(new LinearGradient(0, plotT, 0, plotB,
                    0x3DD6FF4B, 0x00D6FF4B, Shader.TileMode.CLAMP));
            c.drawPath(pathArea, fillPaint);
        }

        if (showRpm && ar != null) {
            buildSmoothPath(pathR, xs, ry, n);
            c.drawPath(pathR, rpmPaint);
        }
        if (showHr && ah != null) {
            buildSmoothPath(pathH, xs, hy, n);
            c.drawPath(pathH, hrPaint);
        }
        c.drawPath(pathW, wattsPaint);

        if (liveDot) {
            float lx = xs[n - 1], ly = wy[n - 1];
            c.drawCircle(lx, ly, 4.5f * d, dotPaint);
            c.drawCircle(lx, ly, 4.5f * d, dotStroke);
        }
        c.restore();
    }

    private void drawLegend(Canvas c, int w, float legendH, HistoryStore.Sample last, int lastHr,
                            boolean showHr, boolean showRpm, Axis ar, boolean hasData) {
        float cy = legendH / 2f + 1f * d;
        float x = (mode == MODE_FULL) ? 34f * d : 24f * d;
        float sw = (mode == MODE_FULL ? 14f : 10f) * d;
        float sh = 3f * d;
        float gap = (mode == MODE_FULL ? 14f : 9f) * d;

        // Watts
        x = legendItem(c, x, cy, sw, sh, UiStyle.C_WATTS, "Watts (W)",
                hasData && last != null ? Long.toString(Math.round(last.watts)) : "--") + gap;
        if (showHr) {
            x = legendItem(c, x, cy, sw, sh, UiStyle.C_HR, "Heart rate (bpm)",
                    lastHr > 0 ? Integer.toString(lastHr) : "--") + gap;
        }
        if (showRpm) {
            String name = "RPM";
            if (ar != null && hasData) {
                name = "RPM (scale " + fmtTick(ar.lo) + "\u2013" + fmtTick(ar.hi) + ")";
            }
            legendItem(c, x, cy, sw, sh, UiStyle.C_RPM, name,
                    hasData && last != null ? Integer.toString(last.rpm) : "--");
        }
    }

    private float legendItem(Canvas c, float x, float cy, float sw, float sh, int color, String name, String value) {
        swatchPaint.setColor(color);
        swatch.set(x, cy - sh / 2f, x + sw, cy + sh / 2f);
        c.drawRoundRect(swatch, sh / 2f, sh / 2f, swatchPaint);
        x += sw + 5f * d;
        legendPaint.setTextAlign(Paint.Align.LEFT);
        c.drawText(name, x, baseline(legendPaint, cy), legendPaint);
        x += legendPaint.measureText(name) + 5f * d;
        legendValPaint.setTextAlign(Paint.Align.LEFT);
        legendValPaint.setColor(color);
        c.drawText(value, x, baseline(legendValPaint, cy), legendValPaint);
        x += legendValPaint.measureText(value);
        return x;
    }

    private void buildSmoothPath(Path p, float[] x, float[] y, int n) {
        p.reset();
        p.moveTo(x[0], y[0]);
        for (int i = 0; i < n - 1; i++) {
            float x0 = (i > 0) ? x[i - 1] : x[i];
            float y0 = (i > 0) ? y[i - 1] : y[i];
            float x1 = x[i], y1 = y[i];
            float x2 = x[i + 1], y2 = y[i + 1];
            float x3 = (i + 2 < n) ? x[i + 2] : x2;
            float y3 = (i + 2 < n) ? y[i + 2] : y2;
            float c1x = x1 + (x2 - x0) / 6f;
            float c1y = y1 + (y2 - y0) / 6f;
            float c2x = x2 - (x3 - x1) / 6f;
            float c2y = y2 - (y3 - y1) / 6f;
            p.cubicTo(c1x, c1y, c2x, c2y, x2, y2);
        }
    }
}
