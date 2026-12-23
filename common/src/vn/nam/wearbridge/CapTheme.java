package vn.nam.wearbridge;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

/** The backgrounds of the caller's name. Every one is opaque, and dark enough for its light text. */
enum CapTheme {
    EMERALD("emerald", "Ngọc lục", 0xffd5f5e6),
    OCEAN("ocean", "Biển sâu", 0xffd8f1ff),
    SUNSET("sunset", "Hoàng hôn", 0xffffe9d6),
    VIOLET("violet", "Đêm tím", 0xffeee4ff),
    RIM("rim", "Viền sáng", 0xffbfe9da),
    /** Follows the app that rings. The colours are our own. */
    APP("app", "Theo ứng dụng", 0xfff4f4f4),
    /** The caller's picture that comes with a call anyway. */
    PICTURE("picture", "Ảnh người gọi", 0xfff4f4f4);

    static final int NAME = 0xffffffff;
    /** White text keeps a contrast of more than 5 to 1 up to this luminance. */
    private static final float DARK_ENOUGH = .15f;
    final String id, label;
    /** Colour of the small line with the app. The name is always white. */
    final int detail;

    CapTheme(String id, String label, int detail) {
        this.id = id;
        this.label = label;
        this.detail = detail;
    }

    static CapTheme from(String id) {
        for (CapTheme theme : values()) if (theme.id.equals(id)) return theme;
        return CapStyle.DEFAULT.theme();
    }

    /** The top of a screen with this width and height, down to the given edge. */
    Bitmap draw(int width, int screenHeight, int edge, boolean round, String app, Bitmap picture) {
        Bitmap bitmap = Bitmap.createBitmap(width, edge, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        float w = width, h = edge;
        switch (this) {
            case EMERALD -> {
                canvas.drawColor(0xff04473a);
                facets(canvas, paint, w, h);
                edge(canvas, paint, w, h, 0xff34d399);
            }
            case OCEAN -> {
                fill(canvas, paint, w, h, 0, 0, 0, h, 0xff0a1a4f, 0xff0b4a8f, 0xff0a6aa0);
                rays(canvas, paint, w, h, 0x2638bdf8);
                wave(canvas, paint, w, h, .56f, .10f, .0f, 0xff0c63a3, 0xff0a4a84);
                wave(canvas, paint, w, h, .72f, .10f, .4f, 0xff0a7490, 0xff0b4f7d);
                wave(canvas, paint, w, h, .87f, .08f, .75f, 0xff0e6f86, 0xff083f63);
                edge(canvas, paint, w, h, 0xff38bdf8);
            }
            case SUNSET -> {
                fill(canvas, paint, w, h, 0, 0, 0, h, 0xff3b0a63, 0xffa3164f, 0xffbd4210);
                glow(canvas, paint, w * .5f, h * .95f, w * .42f, 0xffc24a08);
                paint.setShader(new LinearGradient(0, h * .5f, 0, h, 0xffc44c0a, 0xffb33a10, Shader.TileMode.CLAMP));
                canvas.drawCircle(w * .5f, h * .92f, h * .40f, paint);
                wave(canvas, paint, w, h, .80f, .16f, .30f, 0xff7a1238, 0xff4a0d3a);
                wave(canvas, paint, w, h, .90f, .10f, .80f, 0xff3f0a35, 0xff2a0628);
                edge(canvas, paint, w, h, 0xfffb923c);
            }
            case VIOLET -> {
                fill(canvas, paint, w, h, 0, 0, w, h, 0xff14103f, 0xff4c1d95, 0xff7a1fa0);
                glow(canvas, paint, w * .2f, h * .9f, w * .5f, 0xff4338ca);
                ribbon(canvas, paint, w, h, .30f, 0x4dc026d3);
                ribbon(canvas, paint, w, h, .58f, 0x4d6366f1);
                stars(canvas, paint, w, h);
                edge(canvas, paint, w, h, 0xffc084fc);
            }
            case RIM -> {
                canvas.drawColor(0xff000000);
                glow(canvas, paint, w * .5f, 0, w * .5f, 0xff0c2f28);
                rim(canvas, paint, w, h, screenHeight, round);
            }
            case APP -> {
                int[] colors = colors(app);
                if (colors == null) return CapStyle.DEFAULT.theme().draw(width, screenHeight, edge, round, app, null);
                fill(canvas, paint, w, h, 0, 0, w, h, colors[0], colors[1], colors[2]);
                bubble(canvas, paint, w * .14f, h * .85f, h * .55f);
                bubble(canvas, paint, w * .86f, h * .30f, h * .62f);
                bubble(canvas, paint, w * .60f, h * 1.05f, h * .34f);
                edge(canvas, paint, w, h, colors[3]);
            }
            case PICTURE -> {
                if (picture == null) return CapStyle.DEFAULT.theme().draw(width, screenHeight, edge, round, app, null);
                Bitmap soft = soften(picture, width, edge);
                paint.setShader(null);
                canvas.drawBitmap(soft, null, new RectF(0, 0, w, h), paint);
                edge(canvas, paint, w, h, 0xffffffff);
            }
        }
        return bitmap;
    }

    /** From, middle and to of the background, then the lower edge. Null for a source without its own colours. */
    private static int[] colors(String app) {
        return switch (app) {
            case "Messenger" -> new int[]{0xff0a4fd0, 0xff6d28d9, 0xffb01c7c, 0xfff472b6};
            case "Zalo" -> new int[]{0xff06308f, 0xff0b57d0, 0xff0a6aa8, 0xff7dd3fc};
            case "Facebook" -> new int[]{0xff0b2a6b, 0xff1d4ed8, 0xff2748b8, 0xff93c5fd};
            case "Viber" -> new int[]{0xff3b1a86, 0xff6d3fc4, 0xff5b21b6, 0xffc4b5fd};
            case "KakaoTalk" -> new int[]{0xff4a2508, 0xff835100, 0xff6b3f06, 0xfffacc15};
            case "WhatsApp", "WhatsApp Business" -> new int[]{0xff064e3b, 0xff0a6b42, 0xff0a5f50, 0xff4ade80};
            case "Telegram" -> new int[]{0xff0b4a78, 0xff09638f, 0xff155e8f, 0xff67e8f9};
            case "Điện thoại" -> new int[]{0xff14432a, 0xff36690f, 0xff1c5f33, 0xffa3e635};
            case "SMS / Tin nhắn" -> new int[]{0xff4a1d4f, 0xff9d2a63, 0xff6b1f5c, 0xfffda4af};
            default -> null;
        };
    }

    private static void fill(Canvas canvas, Paint paint, float w, float h, float x0, float y0, float x1, float y1, int... colors) {
        paint.setShader(new LinearGradient(x0, y0, x1, y1, colors, null, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, paint);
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

    /** The sides of a cut stone, lit from the upper right. */
    private static void facets(Canvas canvas, Paint paint, float w, float h) {
        // Corner points in parts of the width and height, row by row, uneven so that no two sides are alike.
        float[][] x = {{-.05f, .16f, .37f, .58f, .80f, 1.05f}, {-.05f, .10f, .30f, .52f, .71f, .92f, 1.05f},
                {-.05f, .20f, .42f, .60f, .84f, 1.05f}, {-.05f, .12f, .33f, .50f, .74f, .90f, 1.05f}};
        float[][] y = {{0, 0, 0, 0, 0, 0}, {.36f, .28f, .40f, .27f, .38f, .30f, .40f}, {.62f, .72f, .60f, .73f, .63f, .70f}, {1, 1, 1, 1, 1, 1, 1}};
        float[] light = {.30f, .62f, .12f, .48f, .82f, .25f, .70f, .40f, .95f, .55f, .18f};
        paint.setShader(null);
        // The sides overlap by a hair. Otherwise the ground shows between them.
        paint.setStyle(Paint.Style.FILL_AND_STROKE);
        paint.setStrokeWidth(1);
        for (int row = 0, side = 0; row < 3; row++) {
            int up = 0, down = 0;
            while (up < x[row].length - 1 || down < x[row + 1].length - 1) {
                boolean along = down == x[row + 1].length - 1 || up < x[row].length - 1 && x[row][up + 1] <= x[row + 1][down + 1];
                float x0 = x[row][up], y0 = y[row][up], x1 = x[row + 1][down], y1 = y[row + 1][down];
                if (along) up++;
                else down++;
                float x2 = along ? x[row][up] : x[row + 1][down], y2 = along ? y[row][up] : y[row + 1][down];
                float place = ((x0 + x1 + x2) / 3 + 1 - (y0 + y1 + y2) / 3) / 2;
                paint.setColor(mix(0xff02271f, 0xff0a7656, Math.max(0, Math.min(1, .7f * place + .6f * light[side++ % light.length] - .15f))));
                Path path = new Path();
                path.moveTo(x0 * w, y0 * h);
                path.lineTo(x1 * w, y1 * h);
                path.lineTo(x2 * w, y2 * h);
                path.close();
                canvas.drawPath(path, paint);
            }
        }
        paint.setStyle(Paint.Style.FILL);
    }

    private static int mix(int from, int to, float part) {
        return Color.rgb(Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * part),
                Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * part),
                Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * part));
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

    private static void bubble(Canvas canvas, Paint paint, float x, float y, float radius) {
        paint.setShader(new LinearGradient(x, y - radius, x, y + radius, 0x1effffff, 0x03ffffff, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, radius, paint);
    }

    /** A thin bright line along the rim and the lower edge. It stays outside the text. */
    private static void rim(Canvas canvas, Paint paint, float w, float h, int screenHeight, boolean round) {
        float thin = Math.max(4, w * .009f);
        paint.setShader(new LinearGradient(0, 0, w, 0, new int[]{0xff34d399, 0xfffde68a, 0xff38bdf8}, null, Shader.TileMode.CLAMP));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(thin);
        RectF inside = new RectF(thin / 2, thin / 2, w - thin / 2, screenHeight - thin / 2);
        if (round) canvas.drawOval(inside, paint);
        else canvas.drawRect(inside, paint);
        canvas.drawLine(0, h - thin / 2, w, h - thin / 2, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    /** The lower edge, bright in the middle. */
    private static void edge(Canvas canvas, Paint paint, float w, float h, int color) {
        paint.setShader(new LinearGradient(0, 0, w, 0, new int[]{color & 0xffffff, color, color & 0xffffff}, null, Shader.TileMode.CLAMP));
        canvas.drawRect(0, h - Math.max(2, w * .009f), w, h, paint);
    }

    /** Enlarged so far that only its colours and large shapes remain, and darkened until white text is easy to read. */
    private static Bitmap soften(Bitmap picture, int width, int height) {
        int across = 14, down = Math.max(2, Math.round(across * (float) height / width));
        float scale = Math.max((float) across / picture.getWidth(), (float) down / picture.getHeight());
        Bitmap small = Bitmap.createBitmap(across, down, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(small);
        canvas.drawColor(0xff000000);
        // A face is usually a little above the middle.
        float left = (across - picture.getWidth() * scale) / 2, top = (down - picture.getHeight() * scale) * .35f;
        Matrix fit = new Matrix();
        fit.setScale(scale, scale);
        fit.postTranslate(left, top);
        // Halving step by step averages all pixels. One big step would only pick a few.
        Bitmap source = picture;
        while (source.getWidth() > across * 2 && source.getHeight() > down * 2) {
            source = Bitmap.createScaledBitmap(source, source.getWidth() / 2, source.getHeight() / 2, true);
        }
        canvas.drawBitmap(source, null, new RectF(left, top, left + picture.getWidth() * scale, top + picture.getHeight() * scale),
                new Paint(Paint.FILTER_BITMAP_FLAG));
        int[] pixels = new int[across * down];
        small.getPixels(pixels, 0, across, 0, 0, across, down);
        float brightest = 0;
        for (int pixel : pixels) brightest = Math.max(brightest, Color.luminance(pixel));
        // Luminance grows faster than the stored values, so the same factor on the values is always enough.
        float dim = brightest <= DARK_ENOUGH ? 1 : (float) Math.pow(DARK_ENOUGH / brightest, 1 / 2.2);
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = Color.rgb(Math.round(Color.red(pixels[i]) * dim), Math.round(Color.green(pixels[i]) * dim),
                    Math.round(Color.blue(pixels[i]) * dim));
        }
        small.setPixels(pixels, 0, across, 0, 0, across, down);
        Bitmap soft = Bitmap.createScaledBitmap(small, width / 4, height / 4, true);
        // Stretching alone leaves the borders of the few pixels visible.
        int[] smooth = new int[soft.getWidth() * soft.getHeight()];
        soft.getPixels(smooth, 0, soft.getWidth(), 0, 0, soft.getWidth(), soft.getHeight());
        int reach = Math.max(1, soft.getWidth() / across * 2 / 3);
        for (int pass = 0; pass < 2; pass++) {
            smooth = average(smooth, soft.getWidth(), soft.getHeight(), 1, 0, reach);
            smooth = average(smooth, soft.getWidth(), soft.getHeight(), 0, 1, reach);
        }
        soft.setPixels(smooth, 0, soft.getWidth(), 0, 0, soft.getWidth(), soft.getHeight());
        return soft;
    }

    /** Every pixel becomes the average of its neighbours in one direction, so none gets brighter than the brightest. */
    private static int[] average(int[] pixels, int width, int height, int dx, int dy, int reach) {
        int[] result = new int[pixels.length];
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int red = 0, green = 0, blue = 0, count = 2 * reach + 1;
            for (int i = -reach; i <= reach; i++) {
                int pixel = pixels[Math.max(0, Math.min(height - 1, y + i * dy)) * width + Math.max(0, Math.min(width - 1, x + i * dx))];
                red += Color.red(pixel);
                green += Color.green(pixel);
                blue += Color.blue(pixel);
            }
            result[y * width + x] = Color.rgb(red / count, green / count, blue / count);
        }
        return result;
    }
}
