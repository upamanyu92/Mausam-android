package com.fiveskies.weather;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import java.util.Random;

/**
 * Full-screen sky: a deep gradient with a sun glow and soft bokeh by day, a moon and stars by
 * night, and cloud veils when it is overcast. Static, so it costs one cheap draw per frame.
 */
final class SkyBackdrop extends Drawable {
    private final SkyTheme theme;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random random = new Random(7);
    private final float[] starX = new float[46], starY = new float[46], starSize = new float[46];
    private Shader gradient;

    SkyBackdrop(SkyTheme theme) {
        this.theme = theme;
        for (int i = 0; i < starX.length; i++) {
            starX[i] = random.nextFloat();
            starY[i] = random.nextFloat() * .62f;
            starSize[i] = .4f + random.nextFloat() * 1.1f;
        }
    }

    @Override protected void onBoundsChange(Rect bounds) {
        gradient = bounds.isEmpty() ? null : new LinearGradient(0, 0, 0, bounds.height(),
            new int[]{theme.top, theme.mid, theme.bottom}, new float[]{0, .5f, 1}, Shader.TileMode.CLAMP);
    }

    private void glow(Canvas c, float x, float y, float radius, int center) {
        paint.setShader(new RadialGradient(x, y, radius, new int[]{center, center & 0x00FFFFFF},
            null, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, radius, paint);
        paint.setShader(null);
    }

    private void disc(Canvas c, float x, float y, float radius, int color) {
        paint.setColor(color);
        c.drawCircle(x, y, radius, paint);
    }

    @Override public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (gradient == null || b.isEmpty()) return;
        float w = b.width(), h = b.height();
        canvas.save();
        canvas.translate(b.left, b.top);
        paint.setShader(gradient);
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(null);

        SkyTheme.Mood mood = theme.mood;
        boolean open = mood == SkyTheme.Mood.CLEAR || mood == SkyTheme.Mood.PARTLY;
        if (theme.night) {
            if (open) {
                paint.setColor(0xFFFFFFFF);
                for (int i = 0; i < starX.length; i++) {
                    paint.setAlpha(Math.round(70 + 150 * starSize[i] / 1.5f));
                    canvas.drawCircle(starX[i] * w, starY[i] * h, starSize[i] * w * .0032f, paint);
                }
                glow(canvas, w * .8f, h * .1f, w * .34f, 0x40BCD2FF);
                disc(canvas, w * .8f, h * .1f, w * .045f, 0xF2F4F8FF);
            } else {
                glow(canvas, w * .5f, h * .05f, w * .7f, 0x1E8DA6D8);
            }
        } else if (open) {
            // Sun glow in the top corner with lens bokeh drifting away from it.
            glow(canvas, w * -.04f, h * .03f, w * .62f, mood == SkyTheme.Mood.CLEAR ? 0x8CFFFFFF : 0x66FFFFFF);
            glow(canvas, w * -.04f, h * .03f, w * .2f, 0xC8FFFFFF);
            disc(canvas, w * .26f, h * .095f, w * .05f, 0x14FFFFFF);
            disc(canvas, w * .34f, h * .27f, w * .075f, 0x12FFFFFF);
            disc(canvas, w * .46f, h * .36f, w * .06f, 0x0F9FD0FF);
            disc(canvas, w * .62f, h * .43f, w * .05f, 0x10FFFFFF);
        }
        if (mood != SkyTheme.Mood.CLEAR) {
            boolean dark = mood == SkyTheme.Mood.STORM || mood == SkyTheme.Mood.RAIN;
            int veil = dark ? 0x2A9DB4DC : mood == SkyTheme.Mood.FOG ? 0x30F2F6FA : 0x2AF2F6FF;
            if (theme.night) veil = (veil & 0x00FFFFFF) | 0x16000000;
            for (int i = 0; i < 5; i++) {
                float x = w * (.12f + .2f * i), y = h * (.06f + .05f * ((i * 3) % 4));
                glow(canvas, x, y, w * (.34f + .06f * (i % 3)), veil);
            }
        }
        if (mood == SkyTheme.Mood.STORM) glow(canvas, w * .7f, h * .12f, w * .5f, 0x2E8A6BFF);
        canvas.restore();
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }

    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }

    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
