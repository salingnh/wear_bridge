package vn.nam.wearbridge;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import java.util.Arrays;

/**
 * The finished background of the caller's name and the letter colours that are readable on it. Whatever shines through,
 * from white to black, the letters keep a contrast of 4.5 to 1. If needed, a dark or light veil lies over the background.
 */
record CapGround(Bitmap bitmap, int name, int detail, float veil) {
    static final double ENOUGH = 4.5;
    /** Aimed at a little higher, because only every few pixels are looked at. */
    private static final double AIM = 4.7;
    /** A stronger veil hides the background, so a letter colour that needs one is not used. */
    static final float THICKEST = .40f;
    private static final int DARK = 0xff14181c, SMOKE = 0xff30383e;
    /** Linear light of every stored colour value. */
    private static final float[] LIGHT = new float[256];

    static {
        for (int i = 0; i < 256; i++) LIGHT[i] = Color.luminance(Color.rgb(i, i, i));
    }

    /** All that a background depends on. */
    private record Key(CapStyle style, Bitmap image, int width, int edge, boolean round, String app, Bitmap picture) {}
    private static Key key;
    private static CapGround kept;

    /** Draws a background once and gives the same one until another is asked for. Main thread only. */
    static CapGround once(CapStyle style, Bitmap image, int width, int edge, boolean round, String app, Bitmap picture) {
        Key next = new Key(style, image, width, edge, round, style.theme() == CapTheme.APP ? app : "",
                style.theme() == CapTheme.PICTURE ? picture : null);
        if (!next.equals(key)) {
            kept = of(style, image, width, edge, round, app, picture);
            key = next;
        }
        return kept;
    }

    /** Forgets the background, which may hold the picture of a caller. */
    static void drop() {
        key = null;
        kept = null;
    }

    static CapGround of(CapStyle style, Bitmap image, int width, int edge, boolean round, String app, Bitmap picture) {
        CapTheme theme = style.theme().drawn() || image != null ? style.theme() : CapTheme.EMERALD;
        Bitmap ground = theme.drawn() ? theme.draw(width, edge, app, picture) : fit(image, theme, width, edge);
        int[] above = sample(ground, round, .05f * width, .16f * width), below = sample(ground, round, .11f * width, edge * .96f);
        float opacity = style.opacity() / 100f;
        int name = style.letters().ink().color, detail = name;
        float veil = name == 0 ? 1 : veil(above, below, opacity, name, detail);
        if (name == 0 || veil > THICKEST) {
            // A background that falls back to the default brings the letters of the default.
            name = theme.name;
            detail = theme.detail;
            veil = veil(above, below, opacity, name, detail);
            if (theme == CapTheme.CUSTOM) {
                float dark = veil(above, below, opacity, DARK, SMOKE);
                if (dark < veil) {
                    name = DARK;
                    detail = SMOKE;
                    veil = dark;
                }
            }
        }
        if (opacity == 1 && veil == 0) return new CapGround(ground, name, detail, 0);
        Bitmap bitmap = Bitmap.createBitmap(width, edge, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint();
        paint.setAlpha(Math.round(255 * opacity));
        canvas.drawBitmap(ground, 0, 0, paint);
        if (veil > 0) {
            int color = (int) Math.ceil(255 * veil) << 24 | (isLight(name) ? 0 : 0xffffff);
            paint.setAlpha(255);
            // The lower edge below the letters keeps its colour.
            paint.setShader(new LinearGradient(0, 0, 0, edge, new int[]{color, color, color & 0xffffff}, new float[]{0, .95f, 1}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, edge, paint);
        }
        return new CapGround(bitmap, name, detail, veil);
    }

    /** The image is as high as the highest cap. A lower one presses the scene together, but a rim must follow the screen. */
    private static Bitmap fit(Bitmap image, CapTheme theme, int width, int edge) {
        Bitmap ground = Bitmap.createBitmap(width, edge, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(ground);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        boolean rim = theme == CapTheme.RIM;
        float tall = rim ? (float) width / image.getWidth() * image.getHeight() : edge;
        canvas.drawBitmap(image, null, new RectF(0, 0, width, tall), paint);
        if (rim) CapTheme.edge(canvas, paint, width, edge, 0xfffde68a);
        return ground;
    }

    /** The colour around the letters when something shines through. */
    int halo() {
        return isLight(name) ? 0xe6000000 : 0xe6ffffff;
    }

    static boolean isLight(int color) {
        return Color.luminance(color) > .18f;
    }

    /** Pixels that can lie behind letters. The outer rim of the screen cannot. */
    private static int[] sample(Bitmap ground, boolean round, float from, float to) {
        int w = ground.getWidth(), h = ground.getHeight(), step = Math.max(1, w / 150), count = 0;
        int[] all = new int[w * h], picked = new int[(w / step + 1) * (h / step + 1)];
        ground.getPixels(all, 0, w, 0, 0, w, h);
        double reach = w * (round ? .465 : .48);
        for (int y = Math.round(from); y < Math.min(h, to); y += step) for (int x = 0; x < w; x += step) {
            double across = x - w / 2., down = round ? y - w / 2. : 0;
            if (across * across + down * down <= reach * reach) picked[count++] = all[y * w + x];
        }
        return Arrays.copyOf(picked, count);
    }

    /** The weakest veil, from 0 to 1, that makes both lines readable on every pixel with white or black behind it. */
    private static float veil(int[] above, int[] below, float opacity, int name, int detail) {
        return Math.max(veil(above, opacity, detail), veil(below, opacity, name));
    }

    private static float veil(int[] sample, float opacity, int color) {
        boolean light = isLight(color);
        float ink = Color.luminance(color);
        // How bright, or how dark, the background may be at most.
        double limit = light ? (ink + .05) / AIM - .05 : (ink + .05) * AIM - .05;
        if (fits(sample, opacity, 0, light, limit)) return 0;
        float low = 0, high = 1;
        for (int i = 0; i < 7; i++) {
            float middle = (low + high) / 2;
            if (fits(sample, opacity, middle, light, limit)) high = middle;
            else low = middle;
        }
        return high;
    }

    private static boolean fits(int[] sample, float opacity, float veil, boolean light, double limit) {
        // Light letters are weakest over white, dark ones over black.
        float behind = light ? 255 * (1 - opacity) : 0, keep = 1 - veil, add = light ? 0 : 255 * veil;
        for (int pixel : sample) {
            float red = LIGHT[Math.round(((pixel >> 16 & 255) * opacity + behind) * keep + add)];
            float green = LIGHT[Math.round(((pixel >> 8 & 255) * opacity + behind) * keep + add)];
            float blue = LIGHT[Math.round(((pixel & 255) * opacity + behind) * keep + add)];
            float luminance = .2126f * red + .7152f * green + .0722f * blue;
            if (light ? luminance > limit : luminance < limit) return false;
        }
        return true;
    }
}
