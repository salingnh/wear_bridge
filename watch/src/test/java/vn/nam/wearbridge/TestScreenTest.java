package vn.nam.wearbridge;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public final class TestScreenTest {
    @Test public void settingsKeepRealSettingsAndLinkToTheTestScreen() {
        WatchReceiver.last = "synthetic event";
        Bundle state = new Bundle();
        state.putBoolean("settings", true);
        Activity settings = Robolectric.buildActivity(WatchActivity.class).setup(state).get();
        assertNotNull(containing(settings, "Ưu tiên tin nhắn"));
        assertNotNull(containing(settings, "Tên trên màn gọi"));
        assertNull(containing(settings, "synthetic event"));
        containing(settings, "Kiểm tra và chẩn đoán").performClick();
        assertEquals(TestActivity.class.getName(),
                shadowOf(settings).getNextStartedActivity().getComponent().getClassName());
        Activity test = Robolectric.buildActivity(TestActivity.class).setup().get();
        assertNotNull(containing(test, "synthetic event"));
    }

    private static TextView containing(Activity activity, String text) {
        ArrayList<View> views = new ArrayList<>(List.of(activity.findViewById(android.R.id.content)));
        while (!views.isEmpty()) {
            View view = views.remove(views.size() - 1);
            if (view instanceof TextView found && found.getText().toString().contains(text)) return found;
            if (view instanceof android.view.ViewGroup group) {
                for (int i = 0; i < group.getChildCount(); i++) views.add(group.getChildAt(i));
            }
        }
        return null;
    }
}
