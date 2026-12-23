package vn.nam.wearbridge;

import android.app.Activity;
import android.app.NotificationManager;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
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
public final class WatchScreensTest {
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

    @Test public void emptyListSaysWhyItIsEmpty() {
        var manager = shadowOf(RuntimeEnvironment.getApplication().getSystemService(NotificationManager.class));
        manager.setNotificationsEnabled(true);
        assertNotNull(containing(list(), "Chưa có tin nào"));
        manager.setNotificationsEnabled(false);
        Activity off = list();
        assertNull(containing(off, "Chưa có tin nào"));
        assertTrue(containing(off, "Hiện thông báo").getText().toString().contains("Đang tắt"));
    }

    @Test public void settingsLookDifferentFromTheHistory() throws Exception {
        shadowOf(RuntimeEnvironment.getApplication().getSystemService(NotificationManager.class)).setNotificationsEnabled(true);
        String thread = java.util.UUID.randomUUID().toString();
        WatchReceiver.show(RuntimeEnvironment.getApplication(), "settings-node", new Packet("msg", "s1", "Zalo", "Lan", "Chào",
                System.currentTimeMillis() - 50, null, "", thread).withConversation(thread, "", true).encode());
        Activity home = list();
        TextView row = containing(home, "Lan\nChào\nZalo · ");
        assertNotNull(row.getCompoundDrawablesRelative()[0]);
        ArrayList<View> settings = new ArrayList<>();
        home.findViewById(android.R.id.content).findViewsWithText(settings, "Cài đặt", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        assertTrue(settings.get(0) instanceof android.widget.ImageButton);
        settings.get(0).performClick();
        assertNotNull(containing(home, "Ưu tiên tin nhắn"));
    }

    private static Activity list() {
        return Robolectric.buildActivity(WatchActivity.class).setup().get();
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
