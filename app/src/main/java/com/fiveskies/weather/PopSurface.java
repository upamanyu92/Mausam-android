package com.fiveskies.weather;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * Flat "pop" surface: solid fill, hairline border, small corners and, for buttons and the
 * hero card, a hard extruded edge. Extruded surfaces sink flat when pressed.
 * Colours for every role come from {@link ThemePalette}.
 */
final class PopSurface extends Drawable {
    /** Surface roles. FROST = flat card, PLUNK = secondary button, ACTIVE = primary button. */
    enum Tone { FROST, HERO, ACTIVE, DIALOG, PLUNK }

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF edgeArea = new RectF();
    private final RectF faceArea = new RectF();
    private final float corner, depth, stroke;
    private final int faceColor, borderColor, edgeColor;
    private final Tone tone;
    private boolean pressed;

    PopSurface(boolean light, Tone tone, float radius, float density) {
        ThemePalette p = ThemePalette.of(light);
        this.tone = tone;
        this.stroke = (tone == Tone.FROST ? 1f : 1.5f) * density;
        this.corner = Math.max(3 * density, Math.min(8 * density, radius * .35f));
        switch (tone) {
            case HERO:
                faceColor = p.hero; borderColor = p.heroBorder; edgeColor = p.heroEdge; depth = 4 * density; break;
            case ACTIVE:
                faceColor = p.active; borderColor = p.activeBorder; edgeColor = p.activeEdge; depth = 3 * density; break;
            case PLUNK:
                faceColor = p.plunk; borderColor = p.plunkBorder; edgeColor = p.plunkEdge; depth = 3 * density; break;
            case DIALOG:
                faceColor = p.dialog; borderColor = p.dialogBorder; edgeColor = 0; depth = 0; break;
            default:
                faceColor = p.card; borderColor = p.cardBorder; edgeColor = 0; depth = 0;
        }
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(stroke);
    }

    /** Extra space the extruded edge takes on the right and bottom, for content padding. */
    float depth() { return depth; }

    @Override protected void onBoundsChange(Rect bounds) { layout(); }

    private void layout() {
        Rect b = getBounds();
        float half = stroke / 2;
        float shift = pressed ? depth : 0;
        faceArea.set(b.left + shift, b.top + shift, b.right - depth + shift, b.bottom - depth + shift);
        faceArea.inset(half, half);
        edgeArea.set(b.left + depth, b.top + depth, b.right, b.bottom);
        edgeArea.inset(half, half);
    }

    @Override public void draw(Canvas canvas) {
        if (getBounds().isEmpty()) return;
        if (depth > 0) {
            fill.setColor(edgeColor);
            canvas.drawRoundRect(edgeArea, corner, corner, fill);
            line.setColor(borderColor);
            canvas.drawRoundRect(edgeArea, corner, corner, line);
        }
        fill.setColor(faceColor);
        canvas.drawRoundRect(faceArea, corner, corner, fill);
        line.setColor(borderColor);
        canvas.drawRoundRect(faceArea, corner, corner, line);
    }

    @Override public boolean isStateful() { return depth > 0; }

    @Override protected boolean onStateChange(int[] state) {
        boolean now = false;
        for (int s : state) if (s == android.R.attr.state_pressed) now = true;
        if (now == pressed) return false;
        pressed = now;
        layout();
        invalidateSelf();
        return true;
    }

    @Override public void getOutline(Outline outline) {
        if (!getBounds().isEmpty()) {
            Rect b = getBounds();
            outline.setRoundRect(b.left, b.top, b.right, b.bottom, corner);
            outline.setAlpha(0f); // flat look: no soft platform shadow
        }
    }

    @Override public void setAlpha(int alpha) {
        fill.setAlpha(alpha);
        line.setAlpha(alpha);
        invalidateSelf();
    }

    @Override public void setColorFilter(ColorFilter filter) {
        fill.setColorFilter(filter);
        line.setColorFilter(filter);
        invalidateSelf();
    }

    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
