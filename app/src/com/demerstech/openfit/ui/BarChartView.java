package com.demerstech.openfit.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

public class BarChartView extends View {
    private String[] labels = new String[0];
    private float[] values = new float[0];
    private String valueSuffix = "";
    private boolean showGrid = false;
    private boolean showTrend = false;
    private int highlightIndex = -1;

    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trendPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lblPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path trendPath = new Path();

    public BarChartView(Context ctx) {
        super(ctx);
        float d = ctx.getResources().getDisplayMetrics().density;
        gridPaint.setColor(UiStyle.C_LINE);
        gridPaint.setStrokeWidth(1f);

        barPaint.setStyle(Paint.Style.FILL);

        trendPaint.setColor(0x8CF3F5F7);
        trendPaint.setStyle(Paint.Style.STROKE);
        trendPaint.setStrokeWidth(1.6f * d);
        trendPaint.setStrokeCap(Paint.Cap.ROUND);

        valPaint.setColor(UiStyle.C_SUB);
        valPaint.setTextSize(10f * d);
        valPaint.setTextAlign(Paint.Align.CENTER);
        valPaint.setTypeface(UiStyle.bold());

        lblPaint.setColor(UiStyle.C_MUTED);
        lblPaint.setTextSize(10.5f * d);
        lblPaint.setTextAlign(Paint.Align.CENTER);
        lblPaint.setTypeface(UiStyle.bold());
    }

    public void setData(String[] labels, float[] values, String suffix, int highlightIdx, boolean showGrid, boolean showTrend) {
        this.labels = labels != null ? labels : new String[0];
        this.values = values != null ? values : new float[0];
        this.valueSuffix = suffix != null ? suffix : "";
        this.highlightIndex = highlightIdx;
        this.showGrid = showGrid;
        this.showTrend = showTrend;
        invalidate();
    }

    private static float niceCeil(float v) {
        if (v <= 0f) return 2f;
        float[] steps = { 1f, 2f, 4f, 5f, 10f, 20f, 30f, 40f, 50f, 60f, 90f, 120f, 180f, 240f, 300f, 600f, 1200f };
        for (int i = 0; i < steps.length; i++) {
            if (steps[i] >= v) return steps[i];
        }
        return (float) (Math.ceil(v / 600f) * 600f);
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth();
        int h = getHeight();
        int n = Math.min(labels.length, values.length);
        if (w <= 10 || h <= 20 || n == 0) return;

        float d = getResources().getDisplayMetrics().density;
        float topY = 18f * d;
        float baseY = h - 20f * d;
        float plotH = baseY - topY;
        if (plotH <= 8f) return;

        if (showGrid) {
            for (int k = 0; k < 4; k++) {
                float y = topY + plotH * k / 3f;
                c.drawLine(6f, y, w - 6f, y, gridPaint);
            }
        }

        float maxV = 10f;
        for (int i = 0; i < n; i++) {
            if (values[i] > maxV) maxV = values[i];
        }
        maxV *= 1.15f;

        // Left y-axis: active minutes ticks (0, mid, max) with unit
        float axisW = 32f * d;
        float yMax = niceCeil(maxV / 1.15f);
        if (yMax < maxV / 1.15f) yMax = maxV / 1.15f;
        maxV = yMax;
        Paint axP = valPaint;
        int oldColor = axP.getColor();
        Paint.Align oldAlign = axP.getTextAlign();
        axP.setColor(0xFF9AA4B2);
        axP.setTextAlign(Paint.Align.RIGHT);
        for (int k = 0; k <= 2; k++) {
            float v = yMax * k / 2f;
            float y = baseY - plotH * k / 2f;
            c.drawLine(axisW, y, w - 6f, y, gridPaint);
            String t = (Math.abs(v - Math.round(v)) < 0.05f) ? Integer.toString(Math.round(v)) : String.format(java.util.Locale.US, "%.1f", v);
            Paint.FontMetrics fm = axP.getFontMetrics();
            if (k == 2) t = t + "m";
            c.drawText(t, axisW - 4f * d, y - (fm.ascent + fm.descent) / 2f, axP);
        }
        axP.setColor(oldColor);
        axP.setTextAlign(oldAlign);

        float slotW = (w - axisW - 12f) / n;
        float barW = Math.min(36f * d, slotW * 0.56f);
        float radius = 7f * d;

        float[] tx = new float[n];
        float[] ty = new float[n];

        for (int i = 0; i < n; i++) {
            float cx = axisW + 4f + slotW * (i + 0.5f);
            float v = values[i];
            float bh = (v <= 0f) ? (4f * d) : Math.max(6f * d, plotH * (v / maxV));
            float by = baseY - bh;
            tx[i] = cx;
            ty[i] = by;

            boolean hi = (i == highlightIndex);
            if (v <= 0f) barPaint.setColor(0xFF242C36);
            else if (hi) barPaint.setColor(UiStyle.C_LIME);
            else barPaint.setColor(0xFF3E4A38);

            rect.set(cx - barW / 2f, by, cx + barW / 2f, baseY);
            c.drawRoundRect(rect, radius, radius, barPaint);

            if (v > 0f) {
                String vt = (v < 1f) ? Math.round(v * 60f) + "s" : (Math.round(v) + (valueSuffix.length() > 0 ? valueSuffix : "m"));
                c.drawText(vt, cx, by - 5f * d, valPaint);
            }
            lblPaint.setColor(hi ? UiStyle.C_LIME : UiStyle.C_MUTED);
            c.drawText(labels[i], cx, h - 4f * d, lblPaint);
        }

        if (showTrend && n >= 2) {
            trendPath.reset();
            trendPath.moveTo(tx[0], ty[0]);
            for (int i = 0; i < n - 1; i++) {
                float x0 = (i > 0) ? tx[i - 1] : tx[i];
                float y0 = (i > 0) ? ty[i - 1] : ty[i];
                float x1 = tx[i], y1 = ty[i];
                float x2 = tx[i + 1], y2 = ty[i + 1];
                float x3 = (i + 2 < n) ? tx[i + 2] : x2;
                float y3 = (i + 2 < n) ? ty[i + 2] : y2;
                trendPath.cubicTo(
                        x1 + (x2 - x0) / 6f, y1 + (y2 - y0) / 6f,
                        x2 - (x3 - x1) / 6f, y2 - (y3 - y1) / 6f,
                        x2, y2);
            }
            c.drawPath(trendPath, trendPaint);
        }
    }
}
