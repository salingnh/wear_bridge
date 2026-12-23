package vn.nam.wearbridge;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Icon;
import java.text.BreakIterator;
import java.util.Locale;

final class Avatar {
    private static final int SIZE = 96;
    private static final int[] COLORS = {0xff1f6f5c, 0xff2f5d8a, 0xff7a4a86, 0xff8a4b3c, 0xff6b6224, 0xff3f6b35};

    static Icon icon(byte[] image, String name) {
        return Icon.createWithBitmap(bitmap(image, name));
    }

    static Bitmap bitmap(byte[] image, String name) {
        Bitmap source = WatchReceiver.decodePreview(image);
        Bitmap bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        if (source == null) {
            paint.setColor(COLORS[Math.floorMod(name.hashCode(), COLORS.length)]);
        } else {
            BitmapShader shader = new BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            android.graphics.Matrix fit = new android.graphics.Matrix();
            float scale = (float) SIZE / Math.min(source.getWidth(), source.getHeight());
            fit.setScale(scale, scale);
            fit.postTranslate((SIZE - source.getWidth() * scale) / 2, (SIZE - source.getHeight() * scale) / 2);
            shader.setLocalMatrix(fit);
            paint.setShader(shader);
        }
        canvas.drawCircle(SIZE / 2f, SIZE / 2f, SIZE / 2f, paint);
        if (source == null) {
            paint.setColor(0xffffffff);
            paint.setTextSize(SIZE * .5f);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(initial(name), SIZE / 2f, SIZE / 2f - (paint.ascent() + paint.descent()) / 2, paint);
        }
        return bitmap;
    }

    /** Vietnamese given names come last, so "Nguyễn Minh Anh" becomes A. */
    static String initial(String name) {
        String[] words = name.trim().split("\\s+");
        for (int i = words.length - 1; i >= 0; i--) {
            if (words[i].isEmpty() || !Character.isLetterOrDigit(words[i].codePointAt(0))) continue;
            BreakIterator letters = BreakIterator.getCharacterInstance(Locale.ROOT);
            letters.setText(words[i]);
            return words[i].substring(0, letters.next()).toUpperCase(Locale.ROOT);
        }
        return "?";
    }
}
