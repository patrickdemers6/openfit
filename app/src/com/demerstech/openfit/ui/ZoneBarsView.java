package com.demerstech.openfit.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import java.util.Locale;

public class ZoneBarsView extends View {
    private final int[] zoneSec = new int[5];
    private int maxHr = 190;
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint zPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint timePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint footPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    public ZoneBarsView(Context ctx) {
        super(ctx);
        float d = ctx.getResources().getDisplayMetrics().density;
        trackPaint.setColor(0xFF222933);
        trackPaint.setStyle(Paint.Style.FILL);
        fillPaint.setStyle(Paint.Style.FILL);

        zPaint.setTextSize(12f * d);
        zPaint.setTypeface(UiStyle.bold());

        timePaint.setColor(0xFFD5DCE4);
        timePaint.setTextSize(11.5f * d);
        timePaint.setTextAlign(Paint.Align.RIGHT);
        timePaint.setTypeface(UiStyle.bold());

        footPaint.setColor(UiStyle.C_MUTED);
        footPaint.setTextSize(10.5f * d);
        footPaint.setTypeface(UiStyle.semibold());
    }

    public void setZoneSeconds(int[] secs, int maxHr) {
        for (int i = 0; i < 5; i++) {
            zoneSec[i] = (secs != null && i < secs.length) ? secs[i] : 0;
        }
        this.maxHr = maxHr;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth();
        int h = getHeight();
        if (w <= 20 || h <= 20) return;

        float d = getResources().getDisplayMetrics().density;
        int total = 0;
        int bestZone = -1;
        int bestSec = 0;
        for (int i = 0; i < 5; i++) {
            total += zoneSec[i];
            if (zoneSec[i] > bestSec) {
                bestSec = zoneSec[i];
                bestZone = i + 1;
            }
        }

        float footH = 18f * d;
        float headH = 14f * d;
        float rowH = (h - footH - headH) / 5f;
        float barH = Math.min(12f * d, rowH * 0.55f);
        float labelW = 76f * d;
        float timeW = 42f * d;
        float trackL = labelW;
        float trackR = w - timeW;
        float trackW = Math.max(10f, trackR - trackL);

        footPaint.setTextAlign(Paint.Align.RIGHT);
        c.drawText("time (m:ss)", w, headH - 4f * d, footPaint);
        footPaint.setTextAlign(Paint.Align.LEFT);
        c.drawText("zone · bpm range", 0, headH - 4f * d, footPaint);

        for (int i = 0; i < 5; i++) {
            float cy = headH + rowH * (i + 0.5f);
            int color = UiStyle.zoneColor(i + 1);
            zPaint.setColor(color);
            Paint.FontMetrics fm = zPaint.getFontMetrics();
            float ty = cy - (fm.ascent + fm.descent) / 2f;
            c.drawText("Z" + (i + 1), 0, ty, zPaint);
            int lo = com.demerstech.openfit.protocol.ZoneController.zoneLowBpm(i + 1, maxHr);
            int hi = com.demerstech.openfit.protocol.ZoneController.zoneHighBpm(i + 1, maxHr);
            String rng;
            if (i == 0) rng = "<" + hi;
            else if (i == 4) rng = lo + "+";
            else rng = lo + "\u2013" + (hi - 1);
            footPaint.setColor(0xFF9AA4B2);
            c.drawText(rng, 24f * d, ty, footPaint);

            rect.set(trackL, cy - barH / 2f, trackR, cy + barH / 2f);
            c.drawRoundRect(rect, barH / 2f, barH / 2f, trackPaint);

            if (total > 0 && zoneSec[i] > 0) {
                float frac = zoneSec[i] / (float) total;
                float fw = Math.max(barH, trackW * frac);
                if (fw > trackW) fw = trackW;
                fillPaint.setColor(color);
                rect.set(trackL, cy - barH / 2f, trackL + fw, cy + barH / 2f);
                c.drawRoundRect(rect, barH / 2f, barH / 2f, fillPaint);
            }

            String tStr = String.format(Locale.US, "%d:%02d", zoneSec[i] / 60, zoneSec[i] % 60);
            c.drawText(tStr, w, ty, timePaint);
        }

        String foot = (bestZone > 0)
                ? ("Most time in Z" + bestZone + "  ·  max HR " + maxHr)
                : ("No HR signal recorded  ·  max HR " + maxHr);
        c.drawText(foot, 0, h - 3f * d, footPaint);
    }
}
