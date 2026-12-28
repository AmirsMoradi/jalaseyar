package com.amirhossein.jalaseyar.ui.meeting;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import com.amirhossein.jalaseyar.R;

public final class WaveView extends View {
    private final float[] values = new float[54];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public WaveView(Context context, AttributeSet attrs) {
        super(context, attrs);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(context.getColor(R.color.aqua));
    }

    public void push(int peak) {
        System.arraycopy(values, 1, values, 0, values.length - 1);
        values[values.length - 1] = (float) Math.sqrt(peak / 32768f);
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float pitch = getWidth() / (float) values.length;
        paint.setStrokeWidth(pitch * .56f);
        float mid = getHeight() / 2f;
        for (int i = 0; i < values.length; i++) {
            float x = pitch * (i + .5f);
            float h = Math.max(1, mid * .91f * values[i]);
            paint.setAlpha(70 + 185 * i / values.length);
            canvas.drawLine(x, mid - h, x, mid + h, paint);
        }
    }
}
