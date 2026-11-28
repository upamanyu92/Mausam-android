package com.fiveskies.weather;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.View;

final class TemperatureRange extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final double low, high, minimum, span, now;
    private static final int[] GRADIENT = {0xFF5CE0F0, 0xFFF5D547, 0xFFF59A3C};

    TemperatureRange(Context context, double low, double high, double minimum, double maximum, double now) {
        super(context);
        this.low = low;
        this.high = high;
        this.minimum = minimum;
        this.span = Math.max(1, maximum - minimum);
        this.now = now;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        if (width > 0) paint.setShader(new LinearGradient(0, 0, width, 0,
            GRADIENT, null, Shader.TileMode.CLAMP));
    }

    @Override protected void onDraw(Canvas canvas) {
        float density = getResources().getDisplayMetrics().density;
        float start = 4 * density, end = getWidth() - start, y = getHeight() / 2f;
        if (end <= start) return;
        Paint track = paint;
        Shader gradient = track.getShader();
        track.setShader(null);
        track.setColor(0x38FFFFFF);
        canvas.drawRoundRect(start, y - 3 * density, end, y + 3 * density, 3 * density, 3 * density, track);
        if (Double.isFinite(low) && Double.isFinite(high)) {
            float left = position(low, start, end);
            float right = Math.min(end, Math.max(left + 5 * density, position(high, start, end)));
            track.setColor(0xFFFFFFFF);
            track.setShader(gradient);
            canvas.drawRoundRect(left, y - 4 * density, right, y + 4 * density, 4 * density, 4 * density, track);
            track.setShader(null);
            if (Double.isFinite(now)) {
                float cx = position(now, start, end);
                track.setColor(0xFF14305F);
                canvas.drawCircle(cx, y, 5 * density, track);
                track.setColor(0xFFFFFFFF);
                canvas.drawCircle(cx, y, 3.5f * density, track);
            }
        }
        track.setShader(gradient);
    }

    private float position(double temperature, float start, float end) {
        return start + (end - start) * (float) Math.max(0, Math.min(1, (temperature - minimum) / span));
    }
}
