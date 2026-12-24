package vn.nam.wearbridge;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowSettings;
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
        String thread = UUID.randomUUID().toString();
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

    @Test public void aCallWithoutACardKeepsItsRowAndItsButtons() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        shadowOf(manager).setNotificationsEnabled(true);
        ShadowSettings.setCanDrawOverlays(true);
        long time = System.currentTimeMillis() - 50;
        WatchReceiver.show(context, "node", new Packet("call", "c", "Messenger", "Lan", "", time, null, "", "",
                UUID.randomUUID().toString()).encode());
        ShadowLooper.idleMainLooper();
        assertTrue(CallBanner.visible());
        assertEquals(0, manager.getActiveNotifications().length);

        containing(list(), "Messenger · Đang gọi").performClick();
        Intent open = shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity();
        assertEquals(CallActivity.class.getName(), open.getComponent().getClassName());
        Activity screen = Robolectric.buildActivity(CallActivity.class, open).setup().get();
        assertNotNull(containing(screen, "Lan"));
        assertNotNull(containing(screen, "Nhận"));
        containing(screen, "Từ chối").performClick();
        assertTrue(screen.isFinishing());
        Intent press = shadowOf(RuntimeEnvironment.getApplication()).getBroadcastIntents().stream()
                .filter(sent -> Packet.DECLINE.equals(sent.getAction())).findFirst().get();
        assertEquals("node:c", press.getStringExtra("card"));

        // After a press the name leaves, no card takes its place, and the call stays listed until the phone ends it.
        CallBanner.pressed("node:c");
        ShadowLooper.idleMainLooper();
        CallBanner.grantsChanged();
        assertFalse(CallBanner.visible());
        assertEquals(0, manager.getActiveNotifications().length);
        assertNotNull(containing(list(), "Messenger · Đang gọi"));
        WatchReceiver.show(context, "node", new Packet("clear", "c", "", "", "", time + 1, null).encode());
        ShadowLooper.idleMainLooper();
        assertNull(containing(list(), "Messenger · Đang gọi"));
    }

    @Test public void firstStartShowsAccessibilityDisclosureOnceWhenNotGranted() {
        Context context = RuntimeEnvironment.getApplication();
        ShadowSettings.setCanDrawOverlays(false);
        assertFalse(WatchReceiver.callerDisclosureShown(context));

        Activity first = list();
        Intent next = shadowOf(first).getNextStartedActivity();
        assertNotNull(next);
        assertEquals(CallerConsentActivity.class.getName(), next.getComponent().getClassName());
        assertTrue(WatchReceiver.callerDisclosureShown(context));

        Activity second = list();
        assertNull(shadowOf(second).getNextStartedActivity());
    }

    @Test public void firstStartSkipsAccessibilityDisclosureWhenAlreadyGranted() {
        ShadowSettings.setCanDrawOverlays(true);
        Activity first = list();
        assertNull(shadowOf(first).getNextStartedActivity());
    }

    @Test public void watchScreensUsePureBlackBackground() {
        Activity home = list();
        assertEquals(0xff000000, ((ColorDrawable) home.getWindow().getDecorView().getBackground()).getColor());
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
