package vn.nam.wearbridge;

import android.content.SharedPreferences;
import java.nio.charset.StandardCharsets;
import java.util.function.Function;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * How the caller's name looks on the watch. Chosen on the phone and kept on both. An image and a font that the watch does
 * not have come as files with the same data item, and stand here by the hash of their content.
 */
record CapStyle(int cover, CapTheme theme, int opacity, CapLetters letters, String image, String type) {
    /** The data item with the choice. It waits in the Data Layer while the watch is away. */
    static final String PATH = "/wear-bridge/cap-style";
    /** The watch puts the data of the item above here, once the whole look is ready for the next call. */
    static final String INSTALLED_PATH = "/wear-bridge/cap-installed";
    /** The assets of the item. */
    static final String IMAGE = "image", TYPE = "type";
    /** A request to show the name for a moment. Carries a style and gets one of the answers below. */
    static final String TRY_PATH = "/wear-bridge/cap-try";
    static final String SHOWN = "shown", LOCKED = "locked", ASLEEP = "asleep", NO_GRANT = "no-grant",
            RINGING = "ringing", MUTED = "muted", REFUSED = "refused",
            NOT_YET = "not-yet";
    /**
     * Percent of the screen height. Two lines at font scale 1.3 still fit in the lowest one. 42 was tried with real
     * calls on Watch8. The highest one adds only a little, because nobody has measured where the call controls begin.
     */
    static final int LOWEST = 36, STANDARD = 42, HIGHEST = 46, STEP = 2;
    /**
     * Percent of the background. The letters are always opaque. Below 70 the veil that keeps them readable takes the
     * colour of most backgrounds away, and the screen behind hardly shows more.
     */
    static final int THINNEST = 70, OPAQUE = 100, THINNER = 5;
    static final CapStyle DEFAULT = new CapStyle(STANDARD, CapTheme.EMERALD);
    /** rc.30 and rc.31 take the default for everything when the data is longer than this. */
    static final int OLD_LIMIT = 200;
    private static final int LIMIT = 1_000;
    private static final String KEY = "cap_style";

    /** What rc.30 could choose. */
    CapStyle(int cover, CapTheme theme) {
        this(cover, theme, OPAQUE, CapLetters.DEFAULT, "", "");
    }

    CapStyle withCover(int next) {
        return new CapStyle(next, theme, opacity, letters, image, type);
    }

    CapStyle withTheme(CapTheme next) {
        return new CapStyle(cover, next, opacity, letters, image, type);
    }

    CapStyle withOpacity(int next) {
        return new CapStyle(cover, theme, next, letters, image, type);
    }

    CapStyle withLetters(CapLetters next) {
        return new CapStyle(cover, theme, opacity, next, image, type);
    }

    /** With the names of the image and the font that belong to it. Empty when there is none. */
    CapStyle withFiles(String image, String type) {
        return new CapStyle(cover, theme, opacity, letters, image, type);
    }

    /** The first two parts are what rc.30 and rc.31 read. The others are left out at their default. */
    byte[] encode() {
        try {
            JSONObject json = new JSONObject().put("cover", cover).put("theme", theme.id);
            if (opacity != OPAQUE) json.put("opacity", opacity);
            if (letters.font() != CapLetters.DEFAULT.font()) json.put("font", letters.font().id);
            if (letters.weight() != CapLetters.DEFAULT.weight()) json.put("weight", letters.weight().id);
            if (letters.size() != CapLetters.DEFAULT.size()) json.put("size", letters.size().id);
            if (letters.ink() != CapLetters.DEFAULT.ink()) json.put("ink", letters.ink().id);
            if (!image.isEmpty()) json.put(IMAGE, image);
            if (!type.isEmpty()) json.put(TYPE, type);
            return json.toString().getBytes(StandardCharsets.UTF_8);
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** Anything that this version does not know becomes the default, each part by itself. */
    static CapStyle decode(byte[] data) {
        if (data == null || data.length > LIMIT) return DEFAULT;
        try {
            JSONObject json = new JSONObject(new String(data, StandardCharsets.UTF_8));
            CapLetters plain = CapLetters.DEFAULT;
            CapLetters letters = new CapLetters(one(json, "font", CapLetters.Font.values(), font -> font.id, plain.font()),
                    one(json, "weight", CapLetters.Weight.values(), weight -> weight.id, plain.weight()),
                    one(json, "size", CapLetters.Size.values(), size -> size.id, plain.size()),
                    one(json, "ink", CapLetters.Ink.values(), ink -> ink.id, plain.ink()));
            return new CapStyle(number(json, "cover", LOWEST, HIGHEST, STANDARD),
                    one(json, "theme", CapTheme.values(), theme -> theme.id, CapTheme.EMERALD),
                    number(json, "opacity", THINNEST, OPAQUE, OPAQUE), letters, file(json, IMAGE), file(json, TYPE));
        } catch (JSONException damaged) {
            return DEFAULT;
        }
    }

    private static int number(JSONObject json, String key, int least, int most, int otherwise) {
        return json.opt(key) instanceof Integer value && value >= least && value <= most ? value : otherwise;
    }

    private static <T> T one(JSONObject json, String key, T[] all, Function<T, String> id, T otherwise) {
        for (T each : all) if (id.apply(each).equals(json.opt(key))) return each;
        return otherwise;
    }

    /** The name of a file is its hash, so nothing else may stand there. */
    private static String file(JSONObject json, String key) {
        return json.opt(key) instanceof String name && name.matches("[A-Za-z0-9_-]{22}") ? name : "";
    }

    static CapStyle load(SharedPreferences store) {
        String saved = store.getAll().get(KEY) instanceof String text ? text : null;
        return saved == null ? DEFAULT : decode(saved.getBytes(StandardCharsets.UTF_8));
    }

    void save(SharedPreferences store) {
        store.edit().putString(KEY, text()).apply();
    }

    /** Waits until it is on the storage. Not on the main thread. */
    boolean saveNow(SharedPreferences store) {
        return store.edit().putString(KEY, text()).commit();
    }

    /** What the data item carries. */
    String text() {
        return new String(encode(), StandardCharsets.UTF_8);
    }

    static boolean saved(SharedPreferences store) {
        return store.contains(KEY);
    }
}
