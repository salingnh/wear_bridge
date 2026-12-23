package vn.nam.wearbridge;

import android.app.KeyguardManager;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Looper;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.wearable.DataItem;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSettings;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
public final class CapStyleTest {
    private final Context context = RuntimeEnvironment.getApplication();
    private final SharedPreferences store = WatchReceiver.settings(context);

    @Before public void start() {
        CapStore.restart();
        WatchReceiver.confirm = (app, data) -> {};
    }

    @Test public void everyChoiceSurvivesTheWayToTheWatch() {
        for (CapTheme theme : CapTheme.values()) for (int cover = CapStyle.LOWEST; cover <= CapStyle.HIGHEST; cover += CapStyle.STEP) {
            CapStyle style = new CapStyle(cover, theme);
            WatchReceiver.keepStyle(context, item("node", CapStyle.PATH, style.encode()));
            assertEquals(style, CapStyle.load(store));
        }
    }

    /** What rc.30 and rc.31 do with an item: the two first parts by themselves, and the default for an unknown theme. */
    @Test public void theOlderVersionsStillFindWhatTheyKnow() throws Exception {
        CapStyle style = new CapStyle(38, CapTheme.SUNSET, 80, CapLetters.DEFAULT.with(CapLetters.Font.SCRIPT), "A".repeat(22), "B".repeat(22));
        org.json.JSONObject json = new org.json.JSONObject(new String(style.encode(), StandardCharsets.UTF_8));
        assertEquals(38, json.get("cover"));
        assertEquals("sunset", json.get("theme"));
        // A choice that the older version could make is stored just as it did.
        assertEquals("{\"cover\":38,\"theme\":\"sunset\"}", new String(new CapStyle(38, CapTheme.SUNSET).encode(), StandardCharsets.UTF_8));
        store.edit().putString("cap_style", "{\"cover\":38,\"theme\":\"sunset\"}").commit();
        assertEquals(new CapStyle(38, CapTheme.SUNSET), CapStyle.load(store));
    }

    @Test public void unknownOrDamagedNewPartsBecomeTheDefaultOneByOne() {
        CapStyle plain = new CapStyle(40, CapTheme.RIM);
        String start = "{\"cover\":40,\"theme\":\"rim\",";
        for (String part : new String[]{"\"opacity\":10", "\"opacity\":101", "\"opacity\":\"80\"", "\"font\":\"comic\"", "\"weight\":7", "\"size\":null",
                "\"ink\":\"\"", "\"image\":\"../../shared_prefs/x.xml\"", "\"image\":7", "\"type\":\"short\""}) {
            assertEquals(part, plain, decode(start + part + "}"));
        }
        assertEquals(plain.withOpacity(80).withLetters(CapLetters.DEFAULT.with(CapLetters.Size.LARGE)),
                decode(start + "\"opacity\":80,\"font\":\"comic\",\"size\":\"large\"}"));
    }

    @Test public void unknownOrDamagedPartsBecomeTheDefault() {
        assertEquals(new CapStyle(CapStyle.STANDARD, CapTheme.OCEAN), decode("{\"cover\":47,\"theme\":\"ocean\"}"));
        assertEquals(new CapStyle(CapStyle.STANDARD, CapTheme.OCEAN), decode("{\"cover\":35,\"theme\":\"ocean\"}"));
        assertEquals(new CapStyle(CapStyle.STANDARD, CapTheme.OCEAN), decode("{\"cover\":\"40\",\"theme\":\"ocean\"}"));
        assertEquals(new CapStyle(CapStyle.STANDARD, CapTheme.OCEAN), decode("{\"cover\":40.5,\"theme\":\"ocean\"}"));
        assertEquals(new CapStyle(40, CapStyle.DEFAULT.theme()), decode("{\"cover\":40,\"theme\":\"from-rc-99\"}"));
        assertEquals(new CapStyle(40, CapTheme.RIM), decode("{\"cover\":40,\"theme\":\"rim\",\"later\":[1]}"));
        for (String bad : new String[]{"", "{", "[]", "null", "{}", "{\"cover\":null,\"theme\":7}", "x".repeat(100_000)}) {
            assertEquals(CapStyle.DEFAULT, decode(bad));
        }
        assertEquals(CapStyle.DEFAULT, CapStyle.decode(null));
        assertEquals(CapStyle.DEFAULT, CapStyle.decode(new byte[]{(byte) 0xff, 0, (byte) 0xfe}));
        assertEquals(CapStyle.DEFAULT, CapStyle.load(store));
        store.edit().putInt("cap_style", 3).commit();
        assertEquals(CapStyle.DEFAULT, CapStyle.load(store));
    }

    @Test public void onlyTheRightItemOfAKnownNodeIsKept() {
        WatchReceiver.setPriorityMessages(context, true);
        byte[] ocean = new CapStyle(40, CapTheme.OCEAN).encode();
        WatchReceiver.keepStyle(context, item("", CapStyle.PATH, ocean));
        WatchReceiver.keepStyle(context, item("node", CapStyle.PATH + "/other", ocean));
        assertFalse(CapStyle.saved(store));
        WatchReceiver.keepStyle(context, item("node", CapStyle.PATH, ocean));
        assertEquals(CapTheme.OCEAN, CapStyle.load(store).theme());
        assertTrue(WatchReceiver.priorityMessages(context));
    }

    @Test public void theWatchAnswersATryAndNothingElse() {
        WatchReceiver receiver = Robolectric.setupService(WatchReceiver.class);
        shadowOf(context.getSystemService(NotificationManager.class)).setNotificationsEnabled(true);
        assertNull(receiver.onRequest("node", "/wear-bridge/other", new byte[0]));
        ShadowSettings.setCanDrawOverlays(false);
        assertEquals(CapStyle.NO_GRANT, answer(receiver, CapStyle.DEFAULT.encode()));
        ShadowSettings.setCanDrawOverlays(true);
        shadowOf(context.getSystemService(KeyguardManager.class)).setIsDeviceLocked(true);
        assertEquals(CapStyle.LOCKED, answer(receiver, CapStyle.DEFAULT.encode()));
        shadowOf(context.getSystemService(KeyguardManager.class)).setIsDeviceLocked(false);
        assertEquals(CapStyle.SHOWN, answer(receiver, "damaged".getBytes(StandardCharsets.UTF_8)));
        CallBanner.endTryOut();
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(CallBanner.visible());
    }

    private static String answer(WatchReceiver receiver, byte[] data) {
        Task<byte[]> task = receiver.onRequest("node", CapStyle.TRY_PATH, data);
        shadowOf(Looper.getMainLooper()).idle();
        return new String(task.getResult(), StandardCharsets.UTF_8);
    }

    private static CapStyle decode(String json) {
        return CapStyle.decode(json.getBytes(StandardCharsets.UTF_8));
    }

    private static DataItem item(String node, String path, byte[] data) {
        Uri uri = new Uri.Builder().scheme("wear").authority(node).path(path).build();
        return (DataItem) Proxy.newProxyInstance(DataItem.class.getClassLoader(), new Class<?>[]{DataItem.class},
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "getUri" -> uri;
                    case "getData" -> data;
                    case "getAssets" -> Map.of();
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }
}
