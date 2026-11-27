package com.fiveskies.weather;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

final class GlassSurface extends Drawable {
    enum Tone {
        FROST(0x92567570, 0x90253e41, 0x96405c60),
        HERO(0xd43d5d59, 0xca263e43, 0xce34555b),
        ACTIVE(0xffc3e2d1, 0xffaed4cc, 0xffacd2d3),
        DIALOG(0xf52b4445, 0xfc203538, 0xfa294347);

        final int top, middle, bottom;

        Tone(int top, int middle, int bottom) {
            this.top = top;
            this.middle = middle;
            this.bottom = bottom;
        }
    }

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF area = new RectF();
    private final float radius;
    private final float stroke;
    private final Tone tone;

    private final boolean light;
    GlassSurface(boolean light,Tone tone, float radius, float stroke) {
        this.light=light;
        this.tone = tone;
        this.radius = radius;
        this.stroke = stroke;
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(stroke);
    }

    @Override protected void onBoundsChange(Rect bounds) {
        area.set(bounds);
        area.inset(stroke / 2, stroke / 2);
        if (bounds.isEmpty()) return;
        fill.setShader(new LinearGradient(area.left, area.top, area.right, area.bottom,
            light && tone!=Tone.ACTIVE ? (tone==Tone.HERO ? new int[]{0x47c6d9e6,0x57cadde7,0x70adcadb}:new int[]{0xcfccdde5,0xc0c3d7e2,0xd0b5cfdf}):new int[]{tone.top, tone.middle, tone.bottom}, new float[]{0, .56f, 1}, Shader.TileMode.CLAMP));
        edge.setShader(new LinearGradient(area.left, area.top, area.right, area.bottom,
            new int[]{0xA3EEF4FF, 0x26D5E3FF, 0x6093DFFF},
            new float[]{0, .53f, 1}, Shader.TileMode.CLAMP));
    }

    @Override public void draw(Canvas canvas) {
        canvas.drawRoundRect(area, radius, radius, fill);
        canvas.drawRoundRect(area, radius, radius, edge);
    }

    @Override public void getOutline(Outline outline) {
        if (!getBounds().isEmpty()) {
            outline.setRoundRect(getBounds(), radius);
            outline.setAlpha(tone == Tone.DIALOG ? .95f : .55f);
        }
    }

    @Override public void setAlpha(int alpha) {
        fill.setAlpha(alpha);
        edge.setAlpha(alpha);
        invalidateSelf();
    }

    @Override public void setColorFilter(ColorFilter filter) {
        fill.setColorFilter(filter);
        edge.setColorFilter(filter);
        invalidateSelf();
    }

    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
