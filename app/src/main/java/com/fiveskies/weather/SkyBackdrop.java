package com.fiveskies.weather;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

final class SkyBackdrop extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path ribbon = new Path();
    private Shader base, violet, blue, teal, reflection;

    @Override protected void onBoundsChange(Rect bounds) {
        float w = bounds.width();
        float h = bounds.height();
        if (w <= 0 || h <= 0) return;
        base = new LinearGradient(0, 0, w, h, new int[]{0xFF14152F, 0xFF10172E, 0xFF0A1927},
            null, Shader.TileMode.CLAMP);
        violet = glow(w * .86f, h * .18f, Math.max(w * .84f, h * .37f), 0xA56B55A8);
        blue = glow(w * .05f, h * .43f, Math.max(w * .77f, h * .35f), 0x7950509A);
        teal = glow(w * .86f, h * .77f, Math.max(w * .74f, h * .33f), 0x8535718C);
        reflection = new LinearGradient(w * .15f, h * .24f, w * .78f, h * .83f,
            new int[]{0x11ADA0FD, 0x207A89DC, 0x357ACCE0, 0x0084C6E5}, null, Shader.TileMode.CLAMP);
        ribbon.reset();
        ribbon.moveTo(-w * .12f, h * .53f);
        ribbon.cubicTo(w * .31f, h * .57f, w * .63f, h * .38f, w * 1.12f, h * .37f);
        ribbon.lineTo(w * 1.12f, h * .53f);
        ribbon.cubicTo(w * .63f, h * .50f, w * .25f, h * .77f, -w * .12f, h * .69f);
        ribbon.close();
    }

    private static Shader glow(float x, float y, float radius, int color) {
        return new RadialGradient(x, y, radius, new int[]{color, color & 0x00FFFFFF}, null, Shader.TileMode.CLAMP);
    }

    @Override public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        if (base == null || bounds.isEmpty()) return;
        canvas.save();
        canvas.translate(bounds.left, bounds.top);
        layer(canvas, base, bounds.width(), bounds.height());
        layer(canvas, violet, bounds.width(), bounds.height());
        layer(canvas, blue, bounds.width(), bounds.height());
        layer(canvas, teal, bounds.width(), bounds.height());
        paint.setShader(reflection);
        canvas.drawPath(ribbon, paint);
        canvas.restore();
    }

    private void layer(Canvas canvas, Shader shader, float w, float h) {
        paint.setShader(shader);
        canvas.drawRect(0, 0, w, h, paint);
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }

    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }

    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
