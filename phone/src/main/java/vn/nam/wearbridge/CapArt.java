package vn.nam.wearbridge;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import java.util.Locale;
import java.util.Random;

/** Draws the backgrounds that the phone makes for the watch. All of them are our own. */
final class CapArt {
    /** The two colours of the owner's own background, without alpha, and the way from the first to the second. */
    record Blend(int from, int to, Direction direction) {
        static final Blend DEFAULT = new Blend(0x0b3d91, 0x7a1fa0, Direction.SLOPE);

        String encode() {
            return String.format(Locale.ROOT, "%06x %06x %s", from, to, direction);
        }

        static Blend decode(String text) {
            if (text == null || !text.matches("[0-9a-f]{6} [0-9a-f]{6} (DOWN|ACROSS|SLOPE|CENTER)")) return DEFAULT;
            String[] parts = text.split(" ");
            return new Blend(Integer.parseInt(parts[0], 16), Integer.parseInt(parts[1], 16), Direction.valueOf(parts[2]));
        }
    }

    enum Direction { DOWN, ACROSS, SLOPE, CENTER }

    /** The background for the watch, in the size of CapParts. The watch fits it to its screen and to the chosen height. */
    static Bitmap image(CapTheme theme, Blend blend) {
        return draw(theme, CapParts.WIDTH, CapParts.HEIGHT, blend);
    }

    static Bitmap draw(CapTheme theme, int width, int height, Blend blend) {
        if (theme.drawn()) return theme.draw(width, height, CapDemo.APP, CapDemo.picture());
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        float w = width, h = height;
        switch (theme) {
            case OCEAN -> {
                CapTheme.fill(canvas, paint, w, h, 0, 0, 0, h, 0xff0a1a4f, 0xff0b4a8f, 0xff0a6aa0);
                rays(canvas, paint, w, h, 0x2638bdf8);
                wave(canvas, paint, w, h, .56f, .10f, .0f, 0xff0c63a3, 0xff0a4a84);
                wave(canvas, paint, w, h, .72f, .10f, .4f, 0xff0a7490, 0xff0b4f7d);
                wave(canvas, paint, w, h, .87f, .08f, .75f, 0xff0e6f86, 0xff083f63);
                CapTheme.edge(canvas, paint, w, h, 0xff38bdf8);
            }
            case SUNSET -> {
                CapTheme.fill(canvas, paint, w, h, 0, 0, 0, h, 0xff3b0a63, 0xffa3164f, 0xffbd4210);
                glow(canvas, paint, w * .5f, h * .95f, w * .42f, 0xffc24a08);
                paint.setShader(new LinearGradient(0, h * .5f, 0, h, 0xffc44c0a, 0xffb33a10, Shader.TileMode.CLAMP));
                canvas.drawCircle(w * .5f, h * .92f, h * .40f, paint);
                wave(canvas, paint, w, h, .80f, .16f, .30f, 0xff7a1238, 0xff4a0d3a);
                wave(canvas, paint, w, h, .90f, .10f, .80f, 0xff3f0a35, 0xff2a0628);
                CapTheme.edge(canvas, paint, w, h, 0xfffb923c);
            }
            case VIOLET -> {
                CapTheme.fill(canvas, paint, w, h, 0, 0, w, h, 0xff14103f, 0xff4c1d95, 0xff7a1fa0);
                glow(canvas, paint, w * .2f, h * .9f, w * .5f, 0xff4338ca);
                ribbon(canvas, paint, w, h, .30f, 0x4dc026d3);
                ribbon(canvas, paint, w, h, .58f, 0x4d6366f1);
                stars(canvas, paint, w, h);
                CapTheme.edge(canvas, paint, w, h, 0xffc084fc);
            }
            case RIM -> {
                canvas.drawColor(0xff000000);
                glow(canvas, paint, w * .5f, 0, w * .5f, 0xff0c2f28);
                rim(canvas, paint, w);
            }
            case CITY -> {
                CapTheme.fill(canvas, paint, w, h, 0, 0, 0, h, 0xff080d2b, 0xff2a2760, 0xff6a2f66);
                paint.setShader(null);
                paint.setColor(0xff5c6590);
                canvas.drawCircle(w * .70f, h * .20f, h * .10f, paint);
                skyline(canvas, paint, w, h, .52f, 0xff1c2050, 0, 3);
                skyline(canvas, paint, w, h, .66f, 0xff0a0e26, 0xff80601c, 8);
                CapTheme.edge(canvas, paint, w, h, 0xfffbbf24);
            }
            case CLOUDS -> {
                CapTheme.fill(canvas, paint, w, h, 0, 0, w * .3f, h, 0xffffc2dc, 0xffe9ccf5, 0xffc4dcff);
                cloud(canvas, paint, w * .20f, h * .92f, h * .26f, 0xfffff1f8);
                cloud(canvas, paint, w * .82f, h * .84f, h * .30f, 0xfffff6fb);
                cloud(canvas, paint, w * .52f, h * 1.04f, h * .24f, 0xffffffff);
                cloud(canvas, paint, w * .70f, h * .24f, h * .13f, 0xffffe4f1);
                CapTheme.edge(canvas, paint, w, h, 0xffd6568f);
            }
            case TET -> {
                CapTheme.fill(canvas, paint, w, h, 0, 0, 0, h, 0xff6b0710, 0xff9c1019, 0xff8a0d16);
                for (float[] at : new float[][]{{.09f, .80f, .19f, 10}, {.23f, .96f, .13f, 40}, {.92f, .74f, .20f, 25}, {.79f, .97f, .14f, 0},
                        {.50f, 1.0f, .09f, 18}}) {
                    blossom(canvas, paint, w * at[0], h * at[1], h * at[2], at[3], 0xff8f6008, 0xff7c1d10);
                }
                CapTheme.edge(canvas, paint, w, h, 0xfffcd34d);
            }
            case CUSTOM -> {
                int from = 0xff000000 | blend.from(), to = 0xff000000 | blend.to();
                switch (blend.direction()) {
                    case DOWN -> CapTheme.fill(canvas, paint, w, h, 0, 0, 0, h, from, to);
                    case ACROSS -> CapTheme.fill(canvas, paint, w, h, w * .1f, 0, w * .9f, 0, from, to);
                    case SLOPE -> CapTheme.fill(canvas, paint, w, h, w * .15f, 0, w * .85f, h, from, to);
                    case CENTER -> {
                        paint.setShader(new RadialGradient(w / 2, h * .55f, w * .5f, from, to, Shader.TileMode.CLAMP));
                        canvas.drawRect(0, 0, w, h, paint);
                    }
                }
                CapTheme.edge(canvas, paint, w, h, CapTheme.mix(to, 0xffffffff, .6f));
            }
            default -> throw new IllegalArgumentException(theme.id);
        }
        return bitmap;
    }

    private static void glow(Canvas canvas, Paint paint, float x, float y, float radius, int color) {
        paint.setShader(new RadialGradient(x, y, radius, color, color & 0xffffff, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, radius, paint);
    }

    /** One swell from side to side. Level and size are parts of the height, shift is a part of its length. */
    private static void wave(Canvas canvas, Paint paint, float w, float h, float level, float size, float shift, int crest, int deep) {
        Path path = new Path();
        path.moveTo(0, h);
        for (int i = 0; i <= 48; i++) {
            float x = i / 48f;
            path.lineTo(x * w, h * (level - size * (float) Math.sin((x * 1.3 + shift) * 2 * Math.PI)));
        }
        path.lineTo(w, h);
        path.close();
        paint.setShader(new LinearGradient(0, h * (level - size), 0, h, crest, deep, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint);
    }

    private static void rays(Canvas canvas, Paint paint, float w, float h, int color) {
        paint.setShader(new LinearGradient(0, 0, 0, h * .9f, color, color & 0xffffff, Shader.TileMode.CLAMP));
        for (float start : new float[]{.30f, .47f, .66f}) {
            Path ray = new Path();
            ray.moveTo(w * start, 0);
            ray.lineTo(w * (start + .06f), 0);
            ray.lineTo(w * (start - .08f), h);
            ray.lineTo(w * (start - .26f), h);
            ray.close();
            canvas.drawPath(ray, paint);
        }
    }

    private static void ribbon(Canvas canvas, Paint paint, float w, float h, float level, int color) {
        Path path = new Path();
        path.moveTo(0, h * (level + .25f));
        path.cubicTo(w * .3f, h * (level - .35f), w * .6f, h * (level + .55f), w, h * (level - .2f));
        path.lineTo(w, h * (level + .1f));
        path.cubicTo(w * .6f, h * (level + .95f), w * .3f, h * (level + .05f), 0, h * (level + .55f));
        path.close();
        paint.setShader(new LinearGradient(0, 0, w, 0, color & 0xffffff, color, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint);
    }

    private static void stars(Canvas canvas, Paint paint, float w, float h) {
        paint.setShader(null);
        paint.setColor(0xff7d39d8);
        float[] at = {.30f, .12f, .22f, .34f, .11f, .58f, .40f, .30f, .55f, .07f, .68f, .16f, .78f, .36f, .90f, .55f,
                .17f, .80f, .36f, .72f, .62f, .84f, .82f, .76f, .50f, .52f, .70f, .60f};
        for (int i = 0; i < at.length; i += 2) canvas.drawCircle(at[i] * w, at[i + 1] * h, w * (i % 4 == 0 ? .008f : .005f), paint);
    }

    /** Houses side by side. Light is the colour of the windows, or 0 for none. */
    private static void skyline(Canvas canvas, Paint paint, float w, float h, float level, int color, int light, int seed) {
        Random random = new Random(seed);
        for (float x = 0; x < w; ) {
            float wide = w * (.05f + random.nextFloat() * .06f), top = h * (level + (random.nextFloat() - .5f) * .34f);
            paint.setShader(null);
            paint.setColor(color);
            canvas.drawRect(x, top, x + wide + 1, h, paint);
            float pane = w * .009f;
            if (light != 0) {
                paint.setColor(light);
                for (float y = top + pane * 1.5f; y < h - pane; y += pane * 2.6f) for (float z = x + pane; z < x + wide - pane; z += pane * 2.1f) {
                    if (random.nextFloat() < .42f) canvas.drawRect(z, y, z + pane, y + pane * 1.3f, paint);
                }
            }
            x += wide;
        }
    }

    private static void cloud(Canvas canvas, Paint paint, float x, float y, float size, int color) {
        paint.setShader(null);
        paint.setColor(color);
        canvas.drawCircle(x, y - size * .35f, size * .62f, paint);
        canvas.drawCircle(x - size * .75f, y, size * .46f, paint);
        canvas.drawCircle(x + size * .78f, y - size * .05f, size * .50f, paint);
        canvas.drawRoundRect(x - size * 1.2f, y - size * .05f, x + size * 1.28f, y + size * .46f, size * .3f, size * .3f, paint);
    }

    /** A blossom with five petals, as on a spring branch. */
    private static void blossom(Canvas canvas, Paint paint, float x, float y, float radius, float degrees, int color, int heart) {
        paint.setShader(null);
        for (int i = 0; i < 5; i++) {
            double angle = Math.toRadians(degrees + i * 72);
            paint.setColor(color);
            canvas.drawCircle(x + (float) Math.sin(angle) * radius * .55f, y - (float) Math.cos(angle) * radius * .55f, radius * .42f, paint);
        }
        paint.setColor(heart);
        canvas.drawCircle(x, y, radius * .24f, paint);
    }

    /** A thin bright line along the rim of a round screen. It stays outside the text. */
    private static void rim(Canvas canvas, Paint paint, float w) {
        float thin = Math.max(4, w * .009f);
        paint.setShader(new LinearGradient(0, 0, w, 0, new int[]{0xff34d399, 0xfffde68a, 0xff38bdf8}, null, Shader.TileMode.CLAMP));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(thin);
        canvas.drawOval(new RectF(thin / 2, thin / 2, w - thin / 2, w - thin / 2), paint);
        paint.setStyle(Paint.Style.FILL);
    }
}
