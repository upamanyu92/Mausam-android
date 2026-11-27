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
    /** Surface roles. Colours for each role live in {@link ThemePalette}. */
    enum Tone { FROST, HERO, ACTIVE, DIALOG }

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF area = new RectF();
    private final float radius;
    private final float stroke;
    private final Tone tone;

    private final ThemePalette palette;
    GlassSurface(boolean light,Tone tone, float radius, float stroke) {
        this.palette=ThemePalette.of(light);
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
            palette.fill(tone), new float[]{0, .56f, 1}, Shader.TileMode.CLAMP));
        edge.setShader(new LinearGradient(area.left, area.top, area.right, area.bottom,
            palette.edge,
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
