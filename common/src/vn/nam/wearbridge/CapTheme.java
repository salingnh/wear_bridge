package vn.nam.wearbridge;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * The backgrounds of the caller's name. Three depend on nothing or on the call, so they are drawn where the name is shown.
 * The others are drawn by the phone, and the watch gets the one that the owner chose as an image.
 */
enum CapTheme {
    /** Two colours of the owner's choice. The letters follow from them. */
    CUSTOM("custom", 0xffeef2f4),
    /** The default, and what stands in for an image that is not there. */
    EMERALD("emerald", 0xffd5f5e6),
    OCEAN("ocean", 0xffd8f1ff),
    SUNSET("sunset", 0xffffe9d6),
    VIOLET("violet", 0xffeee4ff),
    RIM("rim", 0xffbfe9da),
    /** Follows the app that rings. The colours are our own. */
    APP("app", 0xfff4f4f4),
    /** The caller's picture that comes with a call anyway. */
    PICTURE("picture", 0xfff4f4f4),
    CITY("city", 0xffffecc2),
    CLOUDS("clouds", 0xff35143f, 0xff5c2353),
    TET("tet", 0xffffe69a);

    /** White text keeps a contrast of more than 5 to 1 up to this luminance. */
    private static final float DARK_ENOUGH = .15f;
    final String id;
    /** Colours of the name and of the small line with the app, unless the owner chose one. */
    final int name, detail;

    CapTheme(String id, int detail) {
        this(id, 0xffffffff, detail);
    }

    CapTheme(String id, int name, int detail) {
        this.id = id;
        this.name = name;
        this.detail = detail;
    }

    /** Whether draw() makes it. The others need an image. */
    boolean drawn() {
        return this == EMERALD || this == APP || this == PICTURE;
    }

    /** An opaque background. Without a picture, or with an app that has no colours here, it is the default one. */
    Bitmap draw(int width, int height, String app, Bitmap picture) {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        float w = width, h = height;
        switch (this) {
            case EMERALD -> {
                canvas.drawColor(0xff04473a);
                facets(canvas, paint, w, h);
                edge(canvas, paint, w, h, 0xff34d399);
            }
            case APP -> {
                int[] colors = colors(app);
                if (colors == null) return EMERALD.draw(width, height, app, null);
                fill(canvas, paint, w, h, 0, 0, w, h, colors[0], colors[1], colors[2]);
                bubble(canvas, paint, w * .14f, h * .85f, h * .55f);
                bubble(canvas, paint, w * .86f, h * .30f, h * .62f);
                bubble(canvas, paint, w * .60f, h * 1.05f, h * .34f);
                edge(canvas, paint, w, h, colors[3]);
            }
            case PICTURE -> {
                if (picture == null) return EMERALD.draw(width, height, app, null);
                Bitmap soft = soften(picture, width, height);
                paint.setShader(null);
                canvas.drawBitmap(soft, null, new RectF(0, 0, w, h), paint);
                edge(canvas, paint, w, h, 0xffffffff);
            }
            default -> throw new IllegalStateException(id);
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

    static void fill(Canvas canvas, Paint paint, float w, float h, float x0, float y0, float x1, float y1, int... colors) {
        paint.setShader(new LinearGradient(x0, y0, x1, y1, colors, null, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, paint);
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

    static int mix(int from, int to, float part) {
        return Color.rgb(Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * part),
                Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * part),
                Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * part));
    }

    private static void bubble(Canvas canvas, Paint paint, float x, float y, float radius) {
        paint.setShader(new LinearGradient(x, y - radius, x, y + radius, 0x1effffff, 0x03ffffff, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, radius, paint);
    }

    /** The lower edge, bright in the middle. */
    static void edge(Canvas canvas, Paint paint, float w, float h, int color) {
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
