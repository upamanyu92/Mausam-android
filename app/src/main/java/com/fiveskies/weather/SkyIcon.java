package com.fiveskies.weather;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

final class SkyIcon extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int code;
    private final boolean daylight, hero;

    SkyIcon(Context context, int code, boolean daylight, boolean hero) {
        super(context);
        this.code = code;
        this.daylight = daylight;
        this.hero = hero;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float size = Math.min(getWidth(), getHeight());
        canvas.save();
        canvas.translate((getWidth() - size) / 2, (getHeight() - size) / 2);
        canvas.scale(size / 100, size / 100);

        if (hero) {
            paint.setShader(new RadialGradient(54, 49, 48, 0x40E6C4FF, 0x00E6C4FF, Shader.TileMode.CLAMP));
            canvas.drawCircle(54, 49, 48, paint);
            paint.setShader(null);
            circle(canvas, 19, 30, 1.5f, 0xA0FFFFFF);
            circle(canvas, 82, 20, 2, 0x90FFFFFF);
            circle(canvas, 85, 73, 1.3f, 0x90FFFFFF);
            circle(canvas, 27, 75, 1.3f, 0x90FFFFFF);
        }
        if (code >= 0 && code <= 2) {
            float x = code == 2 ? 44 : 50;
            float y = code == 2 ? 40 : 50;
            if (daylight) {
                circle(canvas, x, y, 20, 0xFFFFC478);
                for (int i = 0; i < 8; i++) {
                    double angle = i * Math.PI / 4;
                    float dx = (float) Math.cos(angle);
                    float dy = (float) Math.sin(angle);
                    line(canvas, x + dx * 26, y + dy * 26, x + dx * 32, y + dy * 32, 3, 0xFFFFD99F);
                }
            } else {
                Path moon = new Path();
                moon.addCircle(x, y, 24, Path.Direction.CW);
                Path cut = new Path();
                cut.addCircle(x + 12, y - 10, 21, Path.Direction.CW);
                moon.op(cut, Path.Op.DIFFERENCE);
                paint.setColor(0xFFFFE4AF);
                canvas.drawPath(moon, paint);
            }
        }
        if (code >= 2) {
            float shift = code == 2 ? 10 : 0;
            circle(canvas, 43 + shift, 46, 17, 0xFFE9E0FF);
            circle(canvas, 59 + shift, 52, 13, 0xFFD5C5FA);
            circle(canvas, 28 + shift, 55, 11, 0xFFE9E0FF);
            paint.setColor(0xFFE9E0FF);
            canvas.drawRoundRect(new RectF(19 + shift, 49, 73 + shift, 66), 9, 9, paint);
            if (code == 45 || code == 48) {
                line(canvas, 22, 73, 71, 73, 3, 0xFFD6C7FC);
                line(canvas, 32, 82, 63, 82, 3, 0xFFD6C7FC);
            } else if (Weather.snow(code)) {
                for (int i = 0; i < 3; i++) circle(canvas, 33 + i * 14, 76 + i % 2 * 7, 3, 0xFFF8F2FF);
            } else if (code >= 95) {
                Path bolt = new Path();
                bolt.moveTo(47, 63);
                bolt.lineTo(37, 78);
                bolt.lineTo(47, 78);
                bolt.lineTo(42, 92);
                bolt.lineTo(58, 73);
                bolt.lineTo(49, 73);
                bolt.lineTo(54, 63);
                bolt.close();
                paint.setColor(0xFFFFC478);
                canvas.drawPath(bolt, paint);
            } else if (code >= 51) {
                for (int i = 0; i < 3; i++) {
                    line(canvas, 35 + i * 14, 73, 31 + i * 14, 82, 3, 0xFF8EDEFF);
                }
            }
        }
        if (code < 0) {
            circle(canvas, 50, 50, 23, 0x246F62A7);
            line(canvas, 41, 50, 59, 50, 4, 0xFFBCAFE3);
        }
        canvas.restore();
    }

    private void circle(Canvas canvas, float x, float y, float radius, int color) {
        paint.setColor(color);
        canvas.drawCircle(x, y, radius, paint);
    }

    private void line(Canvas canvas, float x, float y, float endX, float endY, float width, int color) {
        paint.setColor(color);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(width);
        canvas.drawLine(x, y, endX, endY, paint);
    }
}
