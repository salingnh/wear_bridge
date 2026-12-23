package vn.nam.wearbridge;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Switch;
import android.widget.TextView;
import java.nio.file.Files;
import java.nio.file.Paths;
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
public final class PhoneScreensTest {
    private static final String RESUME = "Bật chuyển thông báo", TEST_SCREEN = "Kiểm tra và chẩn đoán";
    private final Context context = RuntimeEnvironment.getApplication();

    @Test public void freshInstallIsPausedAndSaysSo() {
        assertTrue(PhoneState.probeOnly(context));
        for (PhoneState.Source source : PhoneState.Source.values()) assertFalse(PhoneState.enabled(context, source));
        assertNotNull(shown(main(), "Chuyển thông báo: đang tạm dừng"));
        assertNotNull(shown(main(), "Cấp quyền đọc thông báo"));
        allowReading();
        assertNotNull(shown(main(), RESUME));
    }

    @Test public void mainScreenTurnsForwardingBackOn() {
        allowReading();
        Activity main = main();
        shown(main, RESUME).performClick();
        assertFalse(PhoneState.probeOnly(context));
        assertNull(shown(main, RESUME));
    }

    @Test public void openingTheScreensKeepsStoredSettings() {
        PhoneState.config(context).edit().putBoolean("com.zing.zalo", true).putBoolean("com.whatsapp", false)
                .putBoolean("probe_only", false).commit();
        var before = PhoneState.config(context).getAll();
        Activity main = main();
        Robolectric.buildActivity(TestActivity.class).setup();
        assertEquals(before, PhoneState.config(context).getAll());
        assertNull(shown(main, RESUME));
        assertTrue(((Switch) shown(main, "Zalo")).isChecked());
        assertFalse(((Switch) shown(main, "WhatsApp")).isChecked());
    }

    @Test public void diagnosticsAreOnlyOnTheTestScreen() {
        PhoneState.lastProbe = "synthetic probe";
        Activity main = main();
        for (TextView view : texts(main)) assertFalse(view.getText().toString().contains("synthetic probe"));
        shown(main, TEST_SCREEN).performClick();
        assertEquals(TestActivity.class.getName(),
                shadowOf(main).getNextStartedActivity().getComponent().getClassName());

        Activity test = Robolectric.buildActivity(TestActivity.class).setup().get();
        assertTrue(texts(test).stream().anyMatch(view -> view.getText().toString().contains("synthetic probe")));
        ((Switch) shown(test, "Chỉ chẩn đoán, không chuyển tin thật")).setChecked(false);
        assertFalse(PhoneState.probeOnly(context));
    }

    @Test public void onlyAgreeingOpensTheAccessSettings() {
        for (Activity from : new Activity[]{main(), Robolectric.buildActivity(TestActivity.class).setup().get()}) {
            shown(from, from instanceof PhoneActivity ? "Cấp quyền đọc thông báo" : "Mở cài đặt quyền đọc thông báo").performClick();
            assertEquals(ConsentActivity.class.getName(), next(from).getComponent().getClassName());
        }
        Activity later = consent();
        assertNull(next(later));
        shown(later, "Để sau").performClick();
        assertTrue(later.isFinishing());
        assertNull(next(later));

        var left = Robolectric.buildActivity(ConsentActivity.class).setup();
        left.pause().stop().destroy();
        assertNull(next(left.get()));

        Activity agreed = consent();
        shown(agreed, "Đồng ý").performClick();
        assertEquals(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, next(agreed).getAction());
    }

    @Test public void anUpgradeWithAccessKeepsForwardingAndIsNotAsked() {
        allowReading();
        PhoneState.config(context).edit().putBoolean("com.zing.zalo", true).putBoolean("probe_only", false).commit();
        var before = PhoneState.config(context).getAll();
        Activity main = main();
        assertNull(next(main));
        assertEquals(before, PhoneState.config(context).getAll());
        assertTrue(PhoneState.enabled(context, PhoneState.Source.ZALO));
        assertFalse(PhoneState.probeOnly(context));
        Activity test = Robolectric.buildActivity(TestActivity.class).setup().get();
        shown(test, "Mở cài đặt quyền đọc thông báo").performClick();
        assertEquals(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, next(test).getAction());
        // The text stays readable, without asking.
        assertNull(shown(consent(), "Đồng ý"));
        assertNotNull(shown(consent(), "Đóng"));
    }

    @Test public void theGuideCopiesTheCommandForEachDevice() {
        Activity guide = Robolectric.buildActivity(CallerGuideActivity.class).setup().get();
        String command = "appops set vn.nam.wearbridge SYSTEM_ALERT_WINDOW allow";
        assertNotNull(shown(guide, command));
        shown(guide, "Chép lệnh cho điện thoại").performClick();
        assertEquals(command, copied());
        shown(guide, "Chép lệnh cho máy tính").performClick();
        assertEquals("adb shell " + command, copied());
    }

    private String copied() {
        return context.getSystemService(ClipboardManager.class).getPrimaryClip().getItemAt(0).getText().toString();
    }

    @Test public void thePrivacyPageSaysTheSameAsTheApp() throws Exception {
        String page = new String(Files.readAllBytes(Paths.get("../docs/privacy/index.html")), "UTF-8");
        for (String[] part : PrivacyActivity.policy()) for (String text : part) assertTrue(text, page.contains(">" + text + "<"));
        Activity policy = Robolectric.buildActivity(PrivacyActivity.class).setup().get();
        assertNotNull(shown(policy, PrivacyActivity.policy().get(0)[1]));
    }

    private static Activity consent() {
        return Robolectric.buildActivity(ConsentActivity.class).setup().get();
    }

    private static Intent next(Activity activity) {
        return shadowOf(activity).getNextStartedActivity();
    }

    private void allowReading() {
        shadowOf(context.getSystemService(NotificationManager.class)).setNotificationListenerAccessGranted(
                new ComponentName(context, BridgeListener.class), true);
    }

    private static Activity main() {
        return Robolectric.buildActivity(PhoneActivity.class).setup().get();
    }

    static TextView shown(Activity activity, String label) {
        return texts(activity).stream().filter(view -> view.getText().toString().equals(label)).findFirst().orElse(null);
    }

    static List<TextView> texts(Activity activity) {
        List<TextView> found = new ArrayList<>();
        collect(activity.findViewById(android.R.id.content), found);
        return found;
    }

    private static void collect(View view, List<TextView> found) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view instanceof TextView text) found.add(text);
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), found);
        }
    }
}
