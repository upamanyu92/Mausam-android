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
import java.util.function.Supplier;

/**
 * Frosted glass over the sky. Fills and rims come from the current {@link SkyTheme}, read at draw
 * time so the surfaces follow the sky as it changes.
 */
final class GlassSurface extends Drawable {
    /**
     * FROST = card, HERO = invisible container that only clips, PLUNK = dark pill button,
     * ACTIVE = white selected pill, INSET = quiet tile inside a card, DIALOG = dialog panel.
     */
    enum Tone { FROST, HERO, ACTIVE, DIALOG, PLUNK, INSET }

    private final Supplier<SkyTheme> source;
    private final Tone tone;
    private final float radius, hairline;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF area = new RectF();
    private SkyTheme built;
    private int builtWidth, builtHeight;

    GlassSurface(Supplier<SkyTheme> source, Tone tone, float radius, float density) {
        this.source = source;
        this.tone = tone;
        this.radius = radius;
        this.hairline = density;
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(density);
    }

    private boolean pill() { return tone == Tone.PLUNK || tone == Tone.ACTIVE; }

    private float corner() {
        float half = Math.min(getBounds().width(), getBounds().height()) / 2f;
        return pill() ? half : Math.min(radius, half);
    }

    private void build(SkyTheme theme) {
        Rect b = getBounds();
        built = theme;
        builtWidth = b.width();
        builtHeight = b.height();
        area.set(b);
        area.inset(hairline / 2, hairline / 2);
        fill.setShader(null);
        rim.setShader(null);
        switch (tone) {
            case FROST:
                fill.setShader(new LinearGradient(0, area.top, 0, area.bottom, theme.cardTop, theme.cardBottom, Shader.TileMode.CLAMP));
                rim.setShader(new LinearGradient(area.left, area.top, area.right, area.bottom,
                    new int[]{0x66FFFFFF, 0x1FFFFFFF, 0x38FFFFFF}, new float[]{0, .55f, 1}, Shader.TileMode.CLAMP));
                break;
            case INSET:
                fill.setColor(0x14FFFFFF);
                break;
            case PLUNK:
                fill.setColor(theme.pill);
                rim.setColor(0x26FFFFFF);
                break;
            case ACTIVE:
                fill.setColor(theme.active);
                break;
            case DIALOG:
                fill.setColor(theme.dialog);
                rim.setColor(0x38FFFFFF);
                break;
            default:
                break;
        }
    }

    @Override protected void onBoundsChange(Rect bounds) { built = null; }

    @Override public void draw(Canvas canvas) {
        if (getBounds().isEmpty() || tone == Tone.HERO) return;
        SkyTheme theme = source.get();
        if (theme != built || builtWidth != getBounds().width() || builtHeight != getBounds().height()) build(theme);
        float corner = corner();
        canvas.drawRoundRect(area, corner, corner, fill);
        if (tone == Tone.FROST || tone == Tone.PLUNK || tone == Tone.DIALOG) canvas.drawRoundRect(area, corner, corner, rim);
    }

    @Override public void getOutline(Outline outline) {
        if (!getBounds().isEmpty()) {
            outline.setRoundRect(getBounds(), corner());
            outline.setAlpha(0f); // frosted look: no platform drop shadow
        }
    }

    @Override public void setAlpha(int alpha) { fill.setAlpha(alpha); rim.setAlpha(alpha); invalidateSelf(); }

    @Override public void setColorFilter(ColorFilter filter) {
        fill.setColorFilter(filter);
        rim.setColorFilter(filter);
        invalidateSelf();
    }

    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
