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
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public final class PhoneScreensTest {
    private static final String RESUME = "Bật lại", TEST_SCREEN = "Kiểm tra và chẩn đoán";
    private final Context context = RuntimeEnvironment.getApplication();

    @Test public void freshInstallIsPausedAndSaysSo() {
        assertTrue(PhoneState.probeOnly(context));
        for (PhoneState.Source source : PhoneState.Source.values()) assertFalse(PhoneState.enabled(context, source));
        assertNotNull(shown(main(), "Cần quyền đọc thông báo"));
        assertNotNull(shown(main(), "Cấp quyền"));
        allowReading();
        assertNotNull(shown(main(), "Đang tạm dừng"));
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
            shown(from, from instanceof PhoneActivity ? "Cấp quyền" : "Mở cài đặt quyền đọc thông báo").performClick();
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

    @Test public void theLookComesFirstAndTheAppsBelow() {
        List<String> labels = texts(main()).stream().map(view -> view.getText().toString()).collect(Collectors.toList());
        int last = -1;
        for (String label : new String[]{"Cấp quyền", "Băng tên người gọi", CapNames.of(CapTheme.EMERALD), "Xem thử trên đồng hồ",
                "Ứng dụng chuyển sang đồng hồ", "0/10 đang bật", "Bật tất cả", "Zalo", "Cách bật tên trên màn gọi", "Quyền riêng tư", TEST_SCREEN}) {
            assertTrue(label + " in " + labels, labels.indexOf(label) > last);
            last = labels.indexOf(label);
        }
    }

    /** One problem and one button. Nothing at all when there is no problem. */
    @Test public void theStripIsOnlyThereForAProblem() {
        allowReading();
        PhoneState.setProbeOnly(context, false);
        Activity main = main();
        assertNotNull(shown(main, "Chưa chọn ứng dụng"));
        assertNotNull(shown(main, "Chọn"));
        shown(main, "Bật tất cả").performClick();
        // The listener has a few seconds to connect before that is called a problem.
        assertNull(shown(main, "Chưa chọn ứng dụng"));
        assertNull(shown(main, "Mở cài đặt"));
    }

    @Test public void allOnAndAllOffCanBeTakenBackExactly() {
        for (int mask : new int[]{0b0000100110, 0b1111111110, 1, 0b1000000000}) for (boolean on : new boolean[]{true, false}) {
            Set<PhoneState.Source> before = EnumSet.noneOf(PhoneState.Source.class);
            for (PhoneState.Source source : PhoneState.choices()) if ((mask >> source.ordinal() & 1) != 0) before.add(source);
            PhoneState.setEnabled(context, before);
            PhoneState.config(context).edit().putBoolean("probe_only", false).commit();
            ActivityController<PhoneActivity> main = Robolectric.buildActivity(PhoneActivity.class).setup();
            assertNotNull(shown(main.get(), before.size() + "/10 đang bật"));
            assertNull(shown(main.get(), "Hoàn tác"));
            shown(main.get(), on ? "Bật tất cả" : "Tắt tất cả").performClick();
            assertEquals(on ? 10 : 0, PhoneState.enabled(context).size());
            assertNotNull(shown(main.get(), on ? "10/10 đang bật" : "0/10 đang bật"));
            // Neither a second tap nor turning the phone loses the way back.
            shown(main.get(), on ? "Bật tất cả" : "Tắt tất cả").performClick();
            main.recreate();
            shown(main.get(), "Hoàn tác").performClick();
            assertEquals(before, PhoneState.enabled(context));
            for (PhoneState.Source source : PhoneState.choices()) {
                assertEquals(before.contains(source), PhoneState.config(context).getBoolean(source.packages[0], false));
            }
            assertEquals(before.contains(PhoneState.Source.ZALO), ((Switch) shown(main.get(), "Zalo")).isChecked());
            assertNull(shown(main.get(), "Hoàn tác"));
            assertFalse(PhoneState.probeOnly(context));
        }
    }

    @Test public void aLaterChoiceEndsTheUndo() {
        PhoneState.setEnabled(context, PhoneState.Source.ZALO, true);
        Activity main = main();
        shown(main, "Tắt tất cả").performClick();
        ((Switch) shown(main, "Viber")).setChecked(true);
        assertNull(shown(main, "Hoàn tác"));
        assertEquals(EnumSet.of(PhoneState.Source.VIBER), PhoneState.enabled(context));
    }

    @Test public void theFontLicencesCanBeReadInEveryBuild() {
        Activity policy = Robolectric.buildActivity(PrivacyActivity.class).setup().get();
        shown(policy, "Giấy phép phông chữ").performClick();
        assertEquals(FontLicencesActivity.class.getName(), next(policy).getComponent().getClassName());
        String all = texts(Robolectric.buildActivity(FontLicencesActivity.class).setup().get()).stream()
                .map(view -> view.getText().toString()).collect(Collectors.joining("\n"));
        for (String part : new String[]{"Nunito", "Lora", "Dancing Script", "SIL OPEN FONT LICENSE Version 1.1",
                "OTHER DEALINGS IN THE FONT SOFTWARE."}) assertTrue(part, all.contains(part));
        for (CapLetters.Font font : CapLetters.Font.values()) {
            if (font != CapLetters.Font.SYSTEM) assertTrue(CapNames.of(font), all.contains(CapNames.of(font) + ": from"));
        }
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

    @Test public void previewShowsPhoneSampleLabelInsteadOfMessenger() {
        assertEquals("Điện thoại", CapDemo.APP);
        List<TextView> faceTexts = new ArrayList<>();
        collect(findWatchFace(main().findViewById(android.R.id.content)), faceTexts);
        assertTrue(faceTexts.stream().anyMatch(view -> "Điện thoại".equals(view.getText().toString())));
        assertFalse(faceTexts.stream().anyMatch(view -> "Messenger".equals(view.getText().toString())));
    }

    private static View findWatchFace(View view) {
        if (view instanceof WatchFace) return view;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findWatchFace(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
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
