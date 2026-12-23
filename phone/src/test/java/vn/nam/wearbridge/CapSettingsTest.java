package vn.nam.wearbridge;

import android.app.Activity;
import android.content.Context;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;
import com.google.android.gms.wearable.PutDataRequest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public final class CapSettingsTest {
    private final Context context = RuntimeEnvironment.getApplication();

    @Test public void choicesAreStoredAndShownAtOnce() {
        Activity screen = open();
        assertEquals(CapStyle.DEFAULT, stored());
        assertFalse(CapStyle.saved(PhoneState.config(context)));
        for (CapTheme theme : CapTheme.values()) {
            PhoneScreensTest.shown(screen, CapNames.of(theme)).performClick();
            assertEquals(new CapStyle(CapStyle.STANDARD, theme), stored());
            assertTrue(PhoneScreensTest.shown(screen, CapNames.of(theme)).isSelected());
            assertTrue(find(screen, WatchFace.class).getContentDescription().toString().contains(CapNames.of(theme)));
            assertEquals(theme == CapTheme.CUSTOM, PhoneScreensTest.shown(screen, "Màu") != null);
        }
        CapTheme last = CapTheme.values()[CapTheme.values().length - 1];
        click(screen, "Độ cao");
        assertNotNull(PhoneScreensTest.shown(screen, "Độ cao: 42% (mặc định)"));
        SeekBar slider = slider(screen, "Độ cao băng tên");
        for (int step = 0; step <= slider.getMax(); step++) {
            slide(slider, step);
            assertEquals(CapStyle.LOWEST + step * CapStyle.STEP, stored().cover());
            CallerCap cap = find(screen, CallerCap.class);
            assertEquals(Math.round(find(screen, WatchFace.class).side * stored().cover() / 100f), cap.height);
            assertEquals(stored().cover() > CapStyle.STANDARD, PhoneScreensTest.texts(screen).stream()
                    .anyMatch(view -> view.getText().toString().startsWith("Trên 42%")));
        }
        assertEquals(CapStyle.HIGHEST, stored().cover());
        assertEquals(last, stored(open()).theme());

        click(screen, "Về mặc định");
        assertEquals(CapStyle.DEFAULT, stored());
        assertTrue(PhoneScreensTest.shown(screen, CapNames.of(CapTheme.EMERALD)).isSelected());
        assertEquals((CapStyle.STANDARD - CapStyle.LOWEST) / CapStyle.STEP, slider.getProgress());
    }

    @Test public void lettersOpacityAndColoursAreStoredTogether() {
        Activity screen = open();
        assertNull(PhoneScreensTest.shown(screen, "Có chân"));
        click(screen, "Kiểu chữ");
        for (String label : new String[]{"Có chân", "Vừa", "Lớn"}) click(screen, label);
        spoken(screen, "Vàng").performClick();
        CapLetters letters = new CapLetters(CapLetters.Font.SERIF, CapLetters.Weight.MEDIUM, CapLetters.Size.LARGE, CapLetters.Ink.YELLOW);
        assertEquals(letters, stored().letters());
        click(screen, "Độ mờ");
        assertNull("only one part is open", PhoneScreensTest.shown(screen, "Có chân"));
        slide(slider(screen, "Độ đậm của nền"), 2);
        assertEquals(80, stored().opacity());

        click(screen, "Tự chọn");
        spoken(screen, "Đỏ").performClick();
        click(screen, "Từ giữa ra");
        assertEquals(new CapArt.Blend(0xb91c1c, CapArt.Blend.DEFAULT.to(), CapArt.Direction.CENTER), CapKit.blend(PhoneState.config(context)));
        click(screen, "Một màu");
        assertEquals(0xb91c1c, CapKit.blend(PhoneState.config(context)).to());
        assertNull(PhoneScreensTest.shown(screen, "Màu thứ hai"));
        spoken(screen, "Nâu").performClick();
        assertEquals("one colour stays one", 0x78350f, CapKit.blend(PhoneState.config(context)).to());
        click(screen, "Chéo");
        assertNotEquals(CapKit.blend(PhoneState.config(context)).from(), CapKit.blend(PhoneState.config(context)).to());
        assertEquals(new CapStyle(CapStyle.STANDARD, CapTheme.CUSTOM, 80, letters, "", ""), stored());
        // The other themes keep the rest of the choice.
        click(screen, "Biển sâu");
        assertEquals(letters, stored().letters());
        assertEquals(80, stored().opacity());
    }

    @Test public void aColourThatCannotBeReadIsRefusedWithAHint() {
        Activity screen = open();
        click(screen, "Kiểu chữ");
        spoken(screen, "Đen").performClick();
        assertEquals(CapLetters.Ink.AUTO, stored().letters().ink());
        assertTrue(hinted(screen, "Đen"));
        // The colour fits one background and not the next one.
        click(screen, "Mây hồng");
        spoken(screen, "Đen").performClick();
        assertEquals(CapLetters.Ink.BLACK, stored().letters().ink());
        assertFalse(hinted(screen, "Đen"));
        click(screen, "Phố đêm");
        assertEquals(CapTheme.CITY, stored().theme());
        assertEquals(CapLetters.Ink.AUTO, stored().letters().ink());
        assertTrue(hinted(screen, "Đen"));
    }

    /** What the other controls can lead to is allowed as well. */
    @Test public void nothingUnreadableIsEverStored() {
        Activity screen = open();
        for (CapTheme theme : new CapTheme[]{CapTheme.CLOUDS, CapTheme.CITY, CapTheme.APP}) for (CapLetters.Ink ink : CapLetters.Ink.values()) {
            click(screen, CapNames.of(theme));
            click(screen, "Kiểu chữ");
            if (ink == CapLetters.Ink.AUTO) click(screen, CapNames.of(ink));
            else spoken(screen, CapNames.of(ink)).performClick();
            click(screen, "Độ mờ");
            for (int step : new int[]{0, 6}) {
                slide(slider(screen, "Độ đậm của nền"), step);
                assertTrue(stored().toString(), CapKit.load(context).readable());
            }
        }
    }

    private static boolean hinted(Activity screen, String colour) {
        return PhoneScreensTest.shown(screen, "Chữ màu " + colour + " khó đọc trên nền này. Wear Bridge dùng màu chữ tự động.") != null;
    }

    private static void click(Activity screen, String label) {
        PhoneScreensTest.shown(screen, label).performClick();
    }

    /** What a finger or a volume key does. */
    private static void slide(SeekBar slider, int step) {
        slider.performAccessibilityAction(android.R.id.accessibilityActionSetProgress, progress(step));
    }

    private static SeekBar slider(Activity screen, String name) {
        return (SeekBar) spoken(screen, name);
    }

    private static View spoken(Activity screen, String name) {
        ArrayList<View> found = new ArrayList<>();
        screen.findViewById(android.R.id.content).findViewsWithText(found, name, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        return found.stream().filter(view -> name.contentEquals(view.getContentDescription())).findFirst().orElseThrow();
    }

    @Test public void theChoiceTravelsAsOneUrgentItemWithItsFiles() {
        CapStyle style = new CapStyle(38, CapTheme.SUNSET).withLetters(CapLetters.DEFAULT.with(CapLetters.Font.SERIF));
        CapKit kit = CapKit.of(context, style, CapArt.Blend.DEFAULT);
        PutDataRequest item = CapSync.item(kit);
        assertEquals(CapStyle.PATH, item.getUri().getPath());
        assertTrue(item.isUrgent());
        assertEquals(kit.style(), CapStyle.decode(item.getData()));
        assertEquals(Set.of(CapStyle.IMAGE, CapStyle.TYPE), item.getAssets().keySet());
        assertEquals(CapParts.hash(kit.image()), kit.style().image());
        assertEquals(CapParts.hash(kit.type()), kit.style().type());
        // The default needs no file, and neither do the two that depend on the call.
        for (CapTheme theme : new CapTheme[]{CapTheme.EMERALD, CapTheme.APP, CapTheme.PICTURE}) {
            item = CapSync.item(CapKit.of(context, new CapStyle(38, theme), CapArt.Blend.DEFAULT));
            assertTrue(item.getAssets().isEmpty());
            assertEquals("{\"cover\":38,\"theme\":\"" + theme.id + "\"}", new String(item.getData(), StandardCharsets.UTF_8));
        }
    }

    /** The choice made with rc.30 has no files. The new version sends it once with them, even if nobody opens the app. */
    @Test public void aChoiceOfAnOlderVersionIsSentAgainAfterTheUpdate() {
        List<String> sent = record(true);
        CapSync.afterUpdate(context);
        settle();
        assertEquals("nothing was ever chosen", List.of(), sent);
        PhoneState.config(context).edit().putString("cap_style", "{\"cover\":44,\"theme\":\"ocean\"}").commit();
        for (int i = 0; i < 3; i++) {
            CapSync.afterUpdate(context);
            settle();
        }
        assertEquals(1, sent.size());
        CapStyle style = CapStyle.decode(sent.get(0).getBytes(StandardCharsets.UTF_8));
        assertEquals(new CapStyle(44, CapTheme.OCEAN), style.withFiles("", ""));
        assertFalse(style.image().isEmpty());
        open();
        settle();
        assertEquals(1, sent.size());
    }

    @Test public void saysWhereTheLookIs() {
        List<String> sent = record(true);
        PhoneState.config(context).edit().putString("cap_style", "{\"cover\":44,\"theme\":\"tet\"}").commit();
        Activity screen = open();
        CapSettings look = ((PhoneActivity) screen).look;
        look.refresh(PhoneStatus.Watch.NEARBY);
        assertNotNull(PhoneScreensTest.shown(screen, "Đang gửi xuống đồng hồ…"));
        look.refresh(PhoneStatus.Watch.NONE);
        assertNotNull(PhoneScreensTest.shown(screen, "Sẽ cài khi đồng hồ kết nối lại."));
        // Another look is no answer to this one.
        installed.add("{\"cover\":44,\"theme\":\"tet\"}");
        look.refresh(PhoneStatus.Watch.NONE);
        assertNull(PhoneScreensTest.shown(screen, "Đã cài trên đồng hồ."));
        installed.add(sent.get(0));
        look.refresh(PhoneStatus.Watch.NEARBY);
        assertNotNull(PhoneScreensTest.shown(screen, "Đã cài trên đồng hồ."));
        click(screen, CapNames.of(CapTheme.CITY));
        assertNull(PhoneScreensTest.shown(screen, "Đã cài trên đồng hồ."));
        assertNotNull(PhoneScreensTest.shown(screen, "Đang gửi xuống đồng hồ…"));
    }

    /** One send for each choice that the owner stops at, and never the same one twice. */
    @Test public void aRowOfChoicesIsSentOnce() {
        List<String> sent = record(true);
        ActivityController<PhoneActivity> main = Robolectric.buildActivity(PhoneActivity.class).setup();
        Activity screen = main.get();
        settle();
        assertEquals("nothing was chosen yet", List.of(), sent);
        for (String theme : new String[]{"Biển sâu", "Hoàng hôn", "Phố đêm"}) click(screen, theme);
        assertEquals(List.of(), sent);
        settle();
        assertEquals(1, sent.size());
        assertEquals(new CapStyle(42, CapTheme.CITY), CapStyle.decode(sent.get(0).getBytes(StandardCharsets.UTF_8)).withFiles("", ""));

        // Away and back again within the time is no change.
        click(screen, "Ngày Tết");
        click(screen, "Phố đêm");
        settle();
        assertEquals(1, sent.size());

        // A finger that stays on the slider sends nothing until it lifts.
        click(screen, "Độ mờ");
        SeekBar slider = slider(screen, "Độ đậm của nền");
        shadowOf(slider).getOnSeekBarChangeListener().onStartTrackingTouch(slider);
        for (int step = 5; step >= 2; step--) {
            slide(slider, step);
            assertEquals(CapStyle.THINNEST + step * CapStyle.THINNER, stored().opacity());
            settle();
        }
        assertEquals(1, sent.size());
        shadowOf(slider).getOnSeekBarChangeListener().onStopTrackingTouch(slider);
        settle();
        assertEquals(2, sent.size());
        assertTrue(sent.get(1), sent.get(1).contains("\"opacity\":80"));

        // Leaving the screen does not lose the last choice, and coming back sends nothing.
        click(screen, "Mây hồng");
        main.pause().stop();
        assertEquals(3, sent.size());
        main.destroy();
        settle();
        open();
        settle();
        assertEquals(3, sent.size());
        for (String text : sent) assertTrue(text.length() <= CapStyle.OLD_LIMIT);
    }

    @Test public void whatDidNotGoOutIsSentAgain() {
        List<String> sent = record(false);
        Activity screen = open();
        click(screen, "Phố đêm");
        settle();
        assertEquals(1, sent.size());
        assertNotNull(PhoneScreensTest.shown(screen, "Chưa chuyển được lựa chọn cho đồng hồ. Mở lại màn này để thử lại."));
        // Nothing is on its way, whatever the watch says.
        ((PhoneActivity) screen).look.refresh(PhoneStatus.Watch.NEARBY);
        assertNull(PhoneScreensTest.shown(screen, "Đang gửi xuống đồng hồ…"));
        assertNotNull(PhoneScreensTest.shown(screen, "Chưa chuyển được lựa chọn cho đồng hồ. Mở lại màn này để thử lại."));
        sent = record(true);
        open();
        assertEquals(1, sent.size());
    }

    private final Set<String> installed = new HashSet<>();

    private List<String> record(boolean arrives) {
        List<String> sent = new ArrayList<>();
        CapSync.way = new CapSync.Way() {
            @Override public void put(Context app, PutDataRequest item, Runnable done, Runnable failed) {
                sent.add(new String(item.getData(), StandardCharsets.UTF_8));
                (arrives ? done : failed).run();
            }

            @Override public void installed(Context app, Consumer<Set<String>> answer) {
                answer.accept(installed);
            }
        };
        return sent;
    }

    @After public void useTheDataLayerAgain() {
        CapSync.way = CapSync.DATA_LAYER;
    }

    private static void settle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(CapSettings.SETTLE + 50));
    }

    @Test public void everyAnswerOfTheWatchHasItsOwnText() {
        Set<String> texts = new HashSet<>();
        for (String answer : new String[]{CapStyle.SHOWN, CapStyle.LOCKED, CapStyle.ASLEEP, CapStyle.NO_GRANT, CapStyle.RINGING,
                CapStyle.MUTED, CapStyle.REFUSED, CapStyle.NOT_YET}) {
            texts.add(CapSync.meaning(answer.getBytes(StandardCharsets.UTF_8)));
        }
        assertEquals(8, texts.size());
        assertFalse(texts.contains(CapSync.SILENT));
        assertEquals(CapSync.SILENT, CapSync.meaning(null));
        assertEquals(CapSync.SILENT, CapSync.meaning(new byte[0]));
        assertEquals(CapSync.SILENT, CapSync.meaning("from-rc-99".getBytes(StandardCharsets.UTF_8)));
    }

    @Test public void saysWhenTheWatchDoesNotAnswer() {
        Activity screen = open();
        PhoneScreensTest.shown(screen, "Xem thử trên đồng hồ").performClick();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(21));
        assertNotNull(PhoneScreensTest.texts(screen).stream().map(view -> view.getText().toString())
                .filter(text -> text.equals(CapSync.SILENT) || text.equals(CapSync.LATE)).findFirst().orElse(null));
    }

    private static android.os.Bundle progress(int step) {
        android.os.Bundle arguments = new android.os.Bundle();
        arguments.putFloat(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, step);
        return arguments;
    }

    private CapStyle stored() {
        return CapStyle.load(PhoneState.config(context));
    }

    private CapStyle stored(Activity opened) {
        assertNotNull(opened);
        return stored();
    }

    private static Activity open() {
        return Robolectric.buildActivity(PhoneActivity.class).setup().get();
    }

    private static <T extends View> T find(Activity screen, Class<T> type) {
        return find(screen.findViewById(android.R.id.content), type);
    }

    private static <T extends View> T find(View view, Class<T> type) {
        if (type.isInstance(view)) return type.cast(view);
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            T found = find(group.getChildAt(i), type);
            if (found != null) return found;
        }
        return null;
    }
}
