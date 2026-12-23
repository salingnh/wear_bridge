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
import java.util.HashSet;
import java.util.Set;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public final class CapSettingsTest {
    private final Context context = RuntimeEnvironment.getApplication();

    @Test public void choicesAreStoredAndShownAtOnce() {
        Activity screen = open();
        assertEquals(CapStyle.DEFAULT, stored());
        assertFalse(CapStyle.saved(PhoneState.config(context)));
        assertNotNull(PhoneScreensTest.shown(screen, "Độ cao: 42% màn hình (mặc định)"));
        for (CapTheme theme : CapTheme.values()) {
            PhoneScreensTest.shown(screen, theme.label).performClick();
            assertEquals(new CapStyle(CapStyle.STANDARD, theme), stored());
            assertTrue(PhoneScreensTest.shown(screen, theme.label).isSelected());
            assertTrue(theme.label, PhoneScreensTest.shown(screen, theme.label).getHeight() >= Ui.px(context, 48));
            assertTrue(find(screen, WatchFace.class).getContentDescription().toString().contains(theme.label));
        }
        SeekBar slider = find(screen, SeekBar.class);
        for (int step = 0; step <= slider.getMax(); step++) {
            // What a finger or a volume key does.
            slider.performAccessibilityAction(android.R.id.accessibilityActionSetProgress, progress(step));
            assertEquals(CapStyle.LOWEST + step * CapStyle.STEP, stored().cover());
            CallerCap cap = find(screen, CallerCap.class);
            assertEquals(Math.round(Ui.px(context, WatchFace.SIZE) * stored().cover() / 100f), cap.height);
            assertEquals(stored().cover() > CapStyle.STANDARD, PhoneScreensTest.texts(screen).stream()
                    .anyMatch(view -> view.getText().toString().startsWith("Trên 42%")));
        }
        assertEquals(CapStyle.HIGHEST, stored().cover());
        assertEquals(CapTheme.PICTURE, stored(open()).theme());

        PhoneScreensTest.shown(screen, "Về mặc định").performClick();
        assertEquals(CapStyle.DEFAULT, stored());
        assertTrue(PhoneScreensTest.shown(screen, CapTheme.EMERALD.label).isSelected());
        assertEquals((CapStyle.STANDARD - CapStyle.LOWEST) / CapStyle.STEP, slider.getProgress());
    }

    @Test public void theChoiceTravelsAsAnUrgentItemThatTheWatchCanRead() {
        CapStyle style = new CapStyle(38, CapTheme.SUNSET);
        PutDataRequest item = CapSync.item(style);
        assertEquals(CapStyle.PATH, item.getUri().getPath());
        assertTrue(item.isUrgent());
        assertEquals(style, CapStyle.decode(item.getData()));
        assertTrue(item.getAssets().isEmpty());
        assertEquals("{\"cover\":38,\"theme\":\"sunset\"}", new String(item.getData(), StandardCharsets.UTF_8));
    }

    @Test public void everyAnswerOfTheWatchHasItsOwnText() {
        Set<String> texts = new HashSet<>();
        for (String answer : new String[]{CapStyle.SHOWN, CapStyle.LOCKED, CapStyle.ASLEEP, CapStyle.NO_GRANT, CapStyle.RINGING,
                CapStyle.MUTED, CapStyle.REFUSED}) {
            texts.add(CapSync.meaning(answer.getBytes(StandardCharsets.UTF_8)));
        }
        assertEquals(7, texts.size());
        assertFalse(texts.contains(CapSync.SILENT));
        assertEquals(CapSync.SILENT, CapSync.meaning(null));
        assertEquals(CapSync.SILENT, CapSync.meaning(new byte[0]));
        assertEquals(CapSync.SILENT, CapSync.meaning("from-rc-99".getBytes(StandardCharsets.UTF_8)));
    }

    @Test public void saysWhenTheWatchDoesNotAnswer() {
        Activity screen = open();
        PhoneScreensTest.shown(screen, "Xem thử trên đồng hồ").performClick();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(9));
        assertNotNull(PhoneScreensTest.shown(screen, CapSync.SILENT));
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
        return Robolectric.buildActivity(CallerGuideActivity.class).setup().get();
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
