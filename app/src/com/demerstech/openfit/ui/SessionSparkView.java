package com.demerstech.openfit.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import com.demerstech.openfit.HistoryStore;
import java.util.List;

/** Tiny watts sparkline for a saved session card. */
public class SessionSparkView extends View {
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private double[] watts = new double[0];

    public SessionSparkView(Context context) {
        super(context);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(2f);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setStrokeCap(Paint.Cap.ROUND);
        fill.setStyle(Paint.Style.FILL);
    }

    public void setSession(HistoryStore.Session s, int color) {
        line.setColor(color);
        fill.setColor((color & 0x00FFFFFF) | 0x33000000);
        if (s == null || s.samples == null || s.samples.isEmpty()) {
            watts = new double[0];
        } else {
            List<HistoryStore.Sample> samples = s.samples;
            int n = samples.size();
            int step = Math.max(1, n / 40);
            int count = (n + step - 1) / step;
            watts = new double[count];
            int k = 0;
            for (int i = 0; i < n && k < count; i += step) {
                watts[k++] = samples.get(i).watts;
            }
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 2 || h <= 2 || watts.length < 2) return;
        double min = watts[0], max = watts[0];
        for (int i = 1; i < watts.length; i++) {
            if (watts[i] < min) min = watts[i];
            if (watts[i] > max) max = watts[i];
        }
        double span = max - min;
        if (span < 1) span = 1;
        Path p = new Path();
        Path area = new Path();
        for (int i = 0; i < watts.length; i++) {
            float x = 1f + (w - 2f) * i / (watts.length - 1);
            float y = (float) (h - 2f - (h - 4f) * ((watts[i] - min) / span));
            if (i == 0) {
                p.moveTo(x, y);
                area.moveTo(x, h - 1f);
                area.lineTo(x, y);
            } else {
                p.lineTo(x, y);
                area.lineTo(x, y);
            }
        }
        area.lineTo(w - 1f, h - 1f);
        area.close();
        canvas.drawPath(area, fill);
        canvas.drawPath(p, line);
    }
}
