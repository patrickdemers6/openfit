package com.demerstech.openfit.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

public class GoalRingView extends View {
    private float progress = 0f;
    private int ringColor = UiStyle.C_LIME;
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();

    public GoalRingView(Context ctx, int color) {
        super(ctx);
        this.ringColor = color;
        float d = ctx.getResources().getDisplayMetrics().density;
        trackPaint.setColor(0xFF262E39);
        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeWidth(4.5f * d);

        arcPaint.setColor(ringColor);
        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStrokeCap(Paint.Cap.ROUND);
        arcPaint.setStrokeWidth(4.5f * d);

        textPaint.setColor(UiStyle.C_TEXT);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(10.5f * d);
        textPaint.setTypeface(UiStyle.bold());
    }

    public void setProgress(float fraction) {
        if (fraction < 0f) fraction = 0f;
        if (fraction > 1f) fraction = 1f;
        this.progress = fraction;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth();
        int h = getHeight();
        int size = Math.min(w, h);
        if (size <= 8) return;
        float stroke = trackPaint.getStrokeWidth();
        float pad = stroke / 2f + 2f;
        float left = (w - size) / 2f + pad;
        float top = (h - size) / 2f + pad;
        oval.set(left, top, left + size - 2 * pad, top + size - 2 * pad);
        c.drawOval(oval, trackPaint);
        if (progress > 0.005f) {
            c.drawArc(oval, -90f, 360f * progress, false, arcPaint);
        }
        int pct = Math.round(progress * 100f);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float ty = h / 2f - (fm.ascent + fm.descent) / 2f;
        c.drawText(pct + "%", w / 2f, ty, textPaint);
    }
}
