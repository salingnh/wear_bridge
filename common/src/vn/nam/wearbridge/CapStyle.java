package vn.nam.wearbridge;

import android.content.SharedPreferences;
import java.nio.charset.StandardCharsets;
import org.json.JSONException;
import org.json.JSONObject;

/** How the caller's name looks on the watch. Chosen on the phone and kept on both. */
record CapStyle(int cover, CapTheme theme) {
    /** The data item with the choice. It waits in the Data Layer while the watch is away. */
    static final String PATH = "/wear-bridge/cap-style";
    /** A request to show the name for a moment. Carries a style and gets one of the answers below. */
    static final String TRY_PATH = "/wear-bridge/cap-try";
    static final String SHOWN = "shown", LOCKED = "locked", ASLEEP = "asleep", NO_GRANT = "no-grant",
            RINGING = "ringing", MUTED = "muted", REFUSED = "refused";
    /**
     * Percent of the screen height. Two lines at font scale 1.3 still fit in the lowest one. 42 was tried with real
     * calls on Watch8. The highest one adds only a little, because nobody has measured where the call controls begin.
     */
    static final int LOWEST = 36, STANDARD = 42, HIGHEST = 46, STEP = 2;
    static final CapStyle DEFAULT = new CapStyle(STANDARD, CapTheme.EMERALD);
    private static final int LIMIT = 200;
    private static final String KEY = "cap_style";

    byte[] encode() {
        try {
            return new JSONObject().put("cover", cover).put("theme", theme.id).toString().getBytes(StandardCharsets.UTF_8);
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** Anything that this version does not know becomes the default, each part by itself. */
    static CapStyle decode(byte[] data) {
        if (data == null || data.length > LIMIT) return DEFAULT;
        try {
            JSONObject json = new JSONObject(new String(data, StandardCharsets.UTF_8));
            Object cover = json.opt("cover");
            boolean known = cover instanceof Integer value && value >= LOWEST && value <= HIGHEST;
            return new CapStyle(known ? (Integer) cover : STANDARD, CapTheme.from(json.optString("theme")));
        } catch (JSONException damaged) {
            return DEFAULT;
        }
    }

    static CapStyle load(SharedPreferences store) {
        String saved = store.getAll().get(KEY) instanceof String text ? text : null;
        return saved == null ? DEFAULT : decode(saved.getBytes(StandardCharsets.UTF_8));
    }

    void save(SharedPreferences store) {
        store.edit().putString(KEY, new String(encode(), StandardCharsets.UTF_8)).apply();
    }

    static boolean saved(SharedPreferences store) {
        return store.contains(KEY);
    }
}
