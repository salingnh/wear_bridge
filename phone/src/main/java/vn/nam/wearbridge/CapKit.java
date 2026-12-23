package vn.nam.wearbridge;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * A look with its files, as it goes to the watch. The preview draws with the same files, so it shows what the watch will.
 * Main thread only.
 */
record CapKit(CapStyle style, byte[] image, byte[] type, CapParts parts) {
    private static final String BLEND = "cap_blend";
    private static final int QUALITY = 95;
    /** Every app with colours of its own, and one without. */
    private static final List<String> APPS = List.of("Messenger", "Zalo", "Facebook", "Viber", "KakaoTalk", "WhatsApp", "Telegram",
            "Điện thoại", "SMS / Tin nhắn", "");
    private static final Map<CapLetters.Font, byte[]> FONTS = new EnumMap<>(CapLetters.Font.class);
    private static CapTheme drawnTheme;
    private static CapArt.Blend drawnBlend;
    private static byte[] drawn;
    private static Bitmap shown;

    /** The style as the owner chose it, and the files that this version makes for it. */
    static CapKit of(Context context, CapStyle chosen, CapArt.Blend blend) {
        CapTheme theme = chosen.theme();
        CapLetters letters = chosen.letters();
        try {
            byte[] type = letters.font() == CapLetters.Font.SYSTEM ? null : font(context, letters.font());
            // Only the owner's own background depends on the two colours.
            if (!theme.drawn() && (theme != drawnTheme || theme == CapTheme.CUSTOM && !blend.equals(drawnBlend))) {
                ByteArrayOutputStream file = new ByteArrayOutputStream();
                CapArt.image(theme, blend).compress(Bitmap.CompressFormat.WEBP_LOSSY, QUALITY, file);
                drawn = file.toByteArray();
                shown = CapParts.image(drawn);
                drawnTheme = theme;
                drawnBlend = blend;
            }
            byte[] image = theme.drawn() ? null : drawn;
            Typeface name = type == null ? null : CapParts.typeface(type, letters.weight());
            return new CapKit(chosen.withFiles(image == null ? "" : CapParts.hash(image), type == null ? "" : CapParts.hash(type)),
                    image, type, new CapParts(image == null ? null : shown, name, type == null ? null : CapParts.line(type, letters.font())));
        } catch (IOException ownFile) {
            throw new IllegalStateException(ownFile);
        }
    }

    /** What is stored on this phone. The files are made again from it. */
    static CapKit load(Context context) {
        SharedPreferences store = PhoneState.config(context);
        return of(context, CapStyle.load(store), blend(store));
    }

    static CapArt.Blend blend(SharedPreferences store) {
        return CapArt.Blend.decode(store.getAll().get(BLEND) instanceof String text ? text : null);
    }

    void save(Context context, CapArt.Blend blend) {
        SharedPreferences store = PhoneState.config(context);
        style.withFiles("", "").save(store);
        store.edit().putString(BLEND, blend.encode()).apply();
    }

    /** Whether the owner's letter colour can be read on this background, for a call from any app. */
    boolean readable() {
        if (style.letters().ink() == CapLetters.Ink.AUTO) return true;
        for (String app : style.theme() == CapTheme.APP ? APPS : List.of(CapDemo.APP)) {
            CapGround ground = CapGround.of(style, parts.image(), 227, Math.round(2.27f * style.cover()), true, app, CapDemo.picture());
            if (ground.name() != style.letters().ink().color || ground.veil() > CapGround.THICKEST) return false;
        }
        return true;
    }

    static Typeface sample(Context context, CapLetters.Font font) {
        if (font == CapLetters.Font.SYSTEM) return Typeface.DEFAULT_BOLD;
        try {
            return CapParts.typeface(font(context, font), CapLetters.Weight.BOLD);
        } catch (IOException ownFile) {
            throw new IllegalStateException(ownFile);
        }
    }

    private static byte[] font(Context context, CapLetters.Font font) throws IOException {
        byte[] known = FONTS.get(font);
        if (known != null) return known;
        int file = switch (font) {
            case ROUND -> R.font.cap_round;
            case SERIF -> R.font.cap_serif;
            case SCRIPT -> R.font.cap_script;
            case SYSTEM -> throw new IllegalArgumentException();
        };
        byte[] read = read(context, file);
        FONTS.put(font, read);
        return read;
    }

    static byte[] read(Context context, int file) throws IOException {
        try (InputStream stream = context.getResources().openRawResource(file)) {
            ByteArrayOutputStream content = new ByteArrayOutputStream();
            byte[] part = new byte[8_192];
            for (int read; (read = stream.read(part)) >= 0; ) content.write(part, 0, read);
            return content.toByteArray();
        }
    }
}
