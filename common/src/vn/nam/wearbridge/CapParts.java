package vn.nam.wearbridge;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.fonts.Font;
import android.graphics.fonts.FontFamily;
import android.graphics.fonts.FontStyle;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Base64;

/** The image and the letters of a look, ready to draw. A part that is null is replaced by the default. */
record CapParts(Bitmap image, Typeface name, Typeface line) {
    static final CapParts NONE = new CapParts(null, null, null);
    /** Made for a round screen of 480 pixels, down to the highest edge that can be chosen. */
    static final int WIDTH = 480, HEIGHT = 221;
    /** Bytes. Our own files are far smaller. */
    static final int MOST_IMAGE = 100_000, MOST_FONT = 200_000;

    /** The content decides the name, so the same content never travels twice and a damaged file is noticed. */
    static String hash(byte[] content) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(content);
            return Base64.getUrlEncoder().withoutPadding().encodeToString(Arrays.copyOf(hash, 16));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static Bitmap image(byte[] file) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        options.inScaled = false;
        BitmapFactory.decodeByteArray(file, 0, file.length, options);
        if (file.length > MOST_IMAGE || options.outWidth != WIDTH || options.outHeight != HEIGHT) throw new IOException("image");
        options.inJustDecodeBounds = false;
        Bitmap image = BitmapFactory.decodeByteArray(file, 0, file.length, options);
        if (image == null) throw new IOException("image");
        return image;
    }

    static Typeface typeface(byte[] file, CapLetters.Weight weight) throws IOException {
        if (file.length > MOST_FONT) throw new IOException("font");
        // Android reads the font from this memory for as long as it is in use.
        ByteBuffer content = ByteBuffer.allocateDirect(file.length);
        content.put(file).flip();
        try {
            Font font = new Font.Builder(content).setFontVariationSettings("'wght' " + weight.value).setWeight(weight.value).build();
            // The system font draws what is missing here, such as Korean names.
            return new Typeface.CustomFallbackBuilder(new FontFamily.Builder(font).build())
                    .setStyle(new FontStyle(weight.value, FontStyle.FONT_SLANT_UPRIGHT)).setSystemFallback("sans-serif").build();
        } catch (RuntimeException noFont) {
            throw new IOException(noFont);
        }
    }

    /** Handwriting is hard to read in the small line with the app, so that one keeps the system font. */
    static Typeface line(byte[] file, CapLetters.Font font) throws IOException {
        return font == CapLetters.Font.SCRIPT ? null : typeface(file, CapLetters.Weight.REGULAR);
    }

    static Typeface system(CapLetters.Weight weight) {
        // The bold style and not a weight of 700, which some system fonts draw differently.
        return weight == CapLetters.Weight.BOLD ? Typeface.DEFAULT_BOLD : Typeface.create(Typeface.DEFAULT, weight.value, false);
    }
}
