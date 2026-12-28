package com.demerstech.openfit.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

public class ZoneScaleView extends View {
    private int activeZone = 0;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    public ZoneScaleView(Context ctx) {
        super(ctx);
        paint.setStyle(Paint.Style.FILL);
    }

    public void setActiveZone(int zone) {
        if (this.activeZone != zone) {
            this.activeZone = zone;
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth();
        int h = getHeight();
        if (w <= 10 || h <= 2) return;
        float gap = 4f * getResources().getDisplayMetrics().density;
        float segW = (w - gap * 4f) / 5f;
        float r = h / 2f;
        for (int i = 0; i < 5; i++) {
            int base = UiStyle.zoneColor(i + 1);
            boolean on = (activeZone == i + 1);
            paint.setColor(on ? base : ((base & 0x00FFFFFF) | 0x55000000));
            float left = i * (segW + gap);
            rect.set(left, 0, left + segW, h);
            c.drawRoundRect(rect, r, r, paint);
        }
    }
}
