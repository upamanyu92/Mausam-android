package com.fiveskies.weather;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

final class WeatherScene extends View {
    private static final int WIDTH = 200, HEIGHT = 120;
    private static final float CENTER_X = 119, CENTER_Y = 54;
    private static final float TWO_PI = (float) (2 * Math.PI);
    private static final long FRAME_DELAY_MS = 33;
    private static final long SCENE_STARTED = SystemClock.uptimeMillis();

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path cloud = new Path();
    private final Path moon = new Path();
    private final Path lightning = new Path();
    private final Path ribbon = new Path();
    private final Rect visible = new Rect();
    private final WeatherSceneKind kind;
    private final boolean day;
    private final float[] x = new float[36], y = new float[36], size = new float[36];
    private final float phase;
    private final Shader glow, orb, cloudLight, cloudDark, veil, prism;

    WeatherScene(Context context, WeatherSceneKind kind, boolean day, int seed) {
        super(context);
        this.kind = kind;
        this.day = day;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        paint.setStrokeCap(Paint.Cap.ROUND);
        Random random = new Random(seed);
        phase = random.nextFloat() * 4;
        for (int i = 0; i < x.length; i++) {
            x[i] = random.nextFloat();
            y[i] = random.nextFloat();
            size[i] = random.nextFloat();
        }
        boolean warm = day && (kind == WeatherSceneKind.CLEAR || kind == WeatherSceneKind.FAIR
            || kind == WeatherSceneKind.PARTLY_CLOUDY);
        int color = warm ? 0xFFC59A60 : day ? 0xFF74C6EB : 0xFF978EF4;
        glow = radial(CENTER_X, 54, 68, color, 0x335D7CBA);
        orb = new RadialGradient(-9, -10, 37,
            day ? new int[]{0xFFFFFFF0, 0xFFFFD998, 0xFFE8A65C}
                : new int[]{0xFFFFFFFF, 0xFFE2E6FF, 0xFFA7A8E3},
            new float[]{0, .61f, 1}, Shader.TileMode.CLAMP);
        cloudLight = new LinearGradient(36, -24, 54, 15,
            new int[]{0xFFF1F1FC, 0xFFC2CEF1, 0xFF829DC9}, null, Shader.TileMode.CLAMP);
        cloudDark = new LinearGradient(25, -24, 62, 15,
            new int[]{0xFFD5DAF3, 0xFF9DAEDA, 0xFF6779AA}, null, Shader.TileMode.CLAMP);
        veil = new LinearGradient(0, 0, 140, 0,
            new int[]{0x00E6EEFF, 0xA8D2E6FA, 0x00E6EEFF}, null, Shader.TileMode.CLAMP);
        prism = new LinearGradient(65, 87, 192, 92,
            new int[]{0x00A9B8E3, 0x76B5BFFF, 0x816FE4F8, 0x00ABE6FF}, null, Shader.TileMode.CLAMP);
        buildPaths();
    }

    private void buildPaths() {
        cloud.moveTo(19, 12);
        cloud.cubicTo(0, 12, 0, -10, 19, -11);
        cloud.cubicTo(22, -36, 57, -39, 65, -16);
        cloud.cubicTo(81, -21, 89, -9, 88, -1);
        cloud.cubicTo(105, -1, 104, 12, 88, 12);
        cloud.close();

        moon.addCircle(0, 0, 25, Path.Direction.CW);
        Path cut = new Path();
        cut.addCircle(12, -10, 23, Path.Direction.CW);
        moon.op(cut, Path.Op.DIFFERENCE);

        lightning.moveTo(130, 68);
        lightning.lineTo(117, 88);
        lightning.lineTo(129, 88);
        lightning.lineTo(122, 106);
        lightning.lineTo(146, 80);
        lightning.lineTo(133, 80);
        lightning.lineTo(139, 68);
        lightning.close();

        ribbon.moveTo(45, 99);
        ribbon.cubicTo(99, 116, 168, 103, 187, 75);
        ribbon.cubicTo(167, 94, 112, 111, 45, 99);
        ribbon.close();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (getWidth() == 0 || getHeight() == 0) return;
        boolean animated = kind != WeatherSceneKind.UNKNOWN && ValueAnimator.areAnimatorsEnabled();
        float elapsed = animated ? (SystemClock.uptimeMillis() - SCENE_STARTED) / 1000f : 0f;
        float t = elapsed + phase;
        float scale = Math.min(getWidth() / (float) WIDTH, getHeight() / (float) HEIGHT);
        canvas.save();
        canvas.translate(getWidth() - WIDTH * scale, (getHeight() - HEIGHT * scale) / 2);
        canvas.scale(scale, scale);

        shader(glow, kind == WeatherSceneKind.UNKNOWN ? 64 : 154);
        canvas.drawCircle(CENTER_X, 54, 68, paint);
        shader(prism, 145);
        canvas.drawPath(ribbon, paint);
        drawOrbit(canvas, t);

        switch (kind) {
            case CLEAR:
                drawCelestial(canvas, t, CENTER_X + 3, 54);
                break;
            case FAIR:
            case PARTLY_CLOUDY:
                drawCelestial(canvas, t, 127, 44);
                drawClouds(canvas, t, false, kind == WeatherSceneKind.FAIR ? .70f : 1f);
                break;
            case CLOUDY:
                drawClouds(canvas, t, true, 1f);
                break;
            case FOG:
                drawCloud(canvas, 91, 55, .73f, cloudLight, 128);
                drawMist(canvas, t);
                break;
            case DRIZZLE:
            case RAIN:
            case HEAVY_RAIN:
            case SHOWERS:
            case SLEET:
            case ICE:
            case THUNDER:
                drawRain(canvas, t);
                drawClouds(canvas, t, true, 1f);
                if (kind == WeatherSceneKind.THUNDER) drawLightning(canvas, t);
                break;
            case SNOW:
            case BLIZZARD:
            case SNOW_THUNDER:
                drawSnow(canvas, t);
                drawClouds(canvas, t, true, 1f);
                if (kind == WeatherSceneKind.SNOW_THUNDER) drawLightning(canvas, t);
                break;
            case UNKNOWN:
                break;
        }
        canvas.restore();
        if (animated && getWindowVisibility() == VISIBLE && getLocalVisibleRect(visible)) {
            postInvalidateDelayed(FRAME_DELAY_MS);
        }
    }

    private void drawOrbit(Canvas c, float t) {
        float speed = !day && kind == WeatherSceneKind.CLEAR ? .8f : .42f;
        for (int i = 0; i < 10; i++) {
            float alpha = 50 + (sine(t * speed + i * .8f) + 1) * 35;
            float px = 65 + x[i] * 122;
            float py = 9 + y[i] * 102;
            fill(0xFFDCE7FF, (int) alpha);
            c.drawCircle(px, py, .6f + size[i] * 1.35f, paint);
        }
    }

    private void drawCelestial(Canvas c, float t, float cx, float cy) {
        c.save();
        c.translate(cx, cy + 1.6f * sine(t * .7f));
        if (day) {
            for (int i = 0; i < 12; i++) {
                float angle = i * TWO_PI / 12 + t * .085f;
                float sx = (float) Math.cos(angle), sy = sine(angle);
                float length = 36 + 4 * sine(t * 1.35f + i * .75f);
                line(c, sx * 30, sy * 30, sx * length, sy * length,
                    1.8f, 0xFFFFD899, i % 3 == 0 ? 210 : 142);
            }
            shader(orb, 255);
            c.drawCircle(0, 0, 24, paint);
            line(c, -12, -13, -5, -16, 1.3f, Color.WHITE, 120);
        } else {
            c.rotate(-12);
            shader(orb, 255);
            c.drawPath(moon, paint);
            fill(0xFFC1C9F4, 80);
            c.drawCircle(-13, 7, 3.1f, paint);
            c.drawCircle(-9, 16, 1.8f, paint);
        }
        c.restore();
    }

    private void drawClouds(Canvas c, float t, boolean full, float coverage) {
        float dx = 5 * sine(t * .58f);
        float dy = 1.8f * sine(t * .71f);
        if (full) {
            drawCloud(c, 97 - dx * .7f, 42 + dy, .79f, cloudDark, 152);
            drawCloud(c, 64 + dx, 65, .97f, cloudLight, 241);
        } else {
            drawCloud(c, 79 - dx * .65f, 73, .47f, cloudDark, 122);
            drawCloud(c, 88 + dx, 78 + dy, coverage, cloudLight, 239);
        }
    }

    private void drawCloud(Canvas c, float px, float py, float scale, Shader tint, int alpha) {
        c.save();
        c.translate(px, py);
        c.scale(scale, scale);
        fill(0xFF263867, 81);
        c.translate(0, 4);
        c.drawPath(cloud, paint);
        c.translate(0, -4);
        shader(tint, alpha);
        c.drawPath(cloud, paint);
        line(c, 26, -11, 31, -19, 1f, Color.WHITE, alpha / 2);
        c.restore();
    }

    private void drawMist(Canvas c, float t) {
        for (int i = 0; i < 5; i++) {
            float px = 40 + 8 * i + 14 * sine(t * (.5f + i * .09f) + i);
            float py = 66 + i * 8;
            c.save();
            c.translate(px, py);
            shader(veil, 130 + i * 14);
            c.drawRoundRect(0, 0, 140, 5 + i % 3, 5, 5, paint);
            c.restore();
        }
    }

    private void drawRain(Canvas c, float t) {
        boolean heavy = kind == WeatherSceneKind.THUNDER || kind == WeatherSceneKind.HEAVY_RAIN;
        boolean light = kind == WeatherSceneKind.DRIZZLE;
        int count = heavy ? 36 : light ? 20 : 26;
        for (int i = 0; i < count; i++) {
            float progress = cycle(y[i] + t * ((heavy ? 1.03f : light ? .45f : .73f) + size[i] * .27f));
            float py = 66 + 42 * progress;
            float px = 73 + x[i] * 83 - progress * (heavy ? 16 : 9);
            int alpha = (int) ((.40f + size[i] * .6f) * fade(progress) * 235);
            if (kind == WeatherSceneKind.ICE || kind == WeatherSceneKind.SLEET && i % 3 == 0) {
                fill(0xFFE0ECFF, alpha);
                c.drawCircle(px, py, 1.1f + size[i] * 1.5f, paint);
            } else {
                float length = (light ? 3 : 6) + size[i] * (heavy ? 12 : 6);
                line(c, px, py, px - length * .29f, py + length, light ? 1 : 1.5f,
                    i % 3 == 0 ? 0xFFE2F4FF : 0xFF85DDFD, alpha);
            }
        }
        if (!light) {
            for (int i = 0; i < 3; i++) {
                float p = cycle(t * .82f + i / 3f);
                fill(0xFF96DBFF, (int) (100 * (1 - p)));
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(.8f);
                float r = 2 + 13 * p;
                float px = 88 + i * 27;
                c.drawOval(px - r, 108 - r * .19f, px + r, 108 + r * .19f, paint);
            }
        }
    }

    private void drawSnow(Canvas c, float t) {
        boolean blizzard = kind == WeatherSceneKind.BLIZZARD;
        for (int i = 0; i < (blizzard ? 36 : 25); i++) {
            float p = cycle(y[i] + t * (.28f + size[i] * .29f));
            float py = 60 + 53 * p;
            float px = 71 + x[i] * 95 + sine(t * 1.3f + i) * 8 - p * (blizzard ? 34 : 9);
            int alpha = (int) (fade(p) * (120 + size[i] * 130));
            float radius = .6f + size[i] * 1.6f;
            fill(0xFFF1F5FF, alpha);
            c.drawCircle(px, py, radius, paint);
            if (i % 5 == 0) {
                for (int axis = 0; axis < 3; axis++) {
                    float angle = axis * TWO_PI / 6 + .35f * t;
                    float dx = 3.4f * (float) Math.cos(angle), dy = 3.4f * sine(angle);
                    line(c, px - dx, py - dy, px + dx, py + dy, .85f, 0xFFF1F5FF, alpha);
                }
            }
        }
    }

    private void drawLightning(Canvas c, float t) {
        float pulse = .5f + .5f * sine(t * .92f);
        fill(0xFFF2D7FF, 105 + (int) (pulse * 144));
        c.drawPath(lightning, paint);
    }

    private static Shader radial(float x, float y, float radius, int center, int middle) {
        return new RadialGradient(x, y, radius,
            new int[]{center, middle, center & 0x00FFFFFF}, new float[]{0, .68f, 1}, Shader.TileMode.CLAMP);
    }

    private void fill(int color, int alpha) {
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        paint.setColor(color);
        paint.setAlpha(alpha);
    }

    private void shader(Shader gradient, int alpha) {
        fill(Color.WHITE, alpha);
        paint.setShader(gradient);
    }

    private void line(Canvas c, float x1, float y1, float x2, float y2, float width, int color, int alpha) {
        fill(color, alpha);
        paint.setStrokeWidth(width);
        c.drawLine(x1, y1, x2, y2, paint);
    }

    private static float cycle(float value) { return value - (float) Math.floor(value); }
    private static float sine(float value) { return (float) Math.sin(value); }
    private static float fade(float p) { return Math.min(1, Math.min(p, 1 - p) * 7); }
}
