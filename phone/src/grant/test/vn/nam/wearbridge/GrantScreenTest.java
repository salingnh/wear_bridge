package vn.nam.wearbridge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class GrantScreenTest {
    private final WatchGrantTest.FakeWatch watch = new WatchGrantTest.FakeWatch();
    private ActivityController<GrantActivity> screen;

    @Before public void open() {
        GrantFlow.links = near -> watch;
        GrantFlow.patience = 0;
        screen = Robolectric.buildActivity(GrantActivity.class).setup();
    }

    @After public void restore() {
        GrantFlow.links = AdbLink::new;
        GrantFlow.patience = 6_000;
    }

    private GrantActivity activity() {
        return screen.get();
    }

    private GrantFlow flow() {
        return (GrantFlow) activity().onRetainNonConfigurationInstance();
    }

    /** Reports a Wi-Fi the way Android does. */
    private void wifi() {
        flow().wifi.onLinkPropertiesChanged(org.robolectric.shadows.ShadowNetwork.newInstance(7), new android.net.LinkProperties());
        shadowOf(Looper.getMainLooper()).idle();
    }

    private List<EditText> fields() {
        List<EditText> fields = new ArrayList<>();
        collect(activity().getWindow().getDecorView(), fields);
        return fields;
    }

    private static void collect(View view, List<EditText> into) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view instanceof EditText field) into.add(field);
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), into);
    }

    private void press() throws Exception {
        PhoneScreensTest.shown(activity(), "Bật quyền").performClick();
        for (int i = 0; i < 200 && flow().busy(); i++) {
            Thread.sleep(10);
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertFalse(flow().busy());
    }

    private void says(WatchGrant.Result result) {
        assertEquals(result, flow().result);
        assertNotNull(result.name(), PhoneScreensTest.shown(activity(), GrantActivity.problem(result)));
    }

    @Test public void openingAndLookingAroundRunsNothing() throws Exception {
        press();
        says(WatchGrant.Result.NO_WIFI);
        wifi();
        press();
        says(WatchGrant.Result.NO_DEVICE);
        assertTrue(watch.log.isEmpty());
    }

    @Test public void byHandToTheEndWithThePortAskedFor() throws Exception {
        wifi();
        PhoneScreensTest.shown(activity(), "Nhập địa chỉ bằng tay").performClick();
        assertEquals(2, fields().size());
        fields().get(0).setText("example.com:5555");
        fields().get(1).setText("123456");
        press();
        says(WatchGrant.Result.BAD_ADDRESS);
        fields().get(0).setText("192.168.1.20:37123");
        fields().get(1).setText("1234");
        press();
        says(WatchGrant.Result.BAD_CODE);
        fields().get(1).setText("123456");
        press();
        says(WatchGrant.Result.NEED_PORT);
        // Only the port is asked for now, also after a rotation.
        assertEquals(1, fields().size());
        screen.recreate();
        wifi();
        assertEquals(1, fields().size());
        fields().get(0).setText("nothing");
        press();
        says(WatchGrant.Result.BAD_PORT);
        fields().get(0).setText("41234");
        press();
        assertTrue(watch.allowed);
        assertNotNull(PhoneScreensTest.shown(activity(), "Đã bật quyền"));
        assertEquals(1, watch.log.stream().filter(entry -> entry.startsWith("pair")).count());
        PhoneScreensTest.shown(activity(), "Xong").performClick();
        assertTrue(activity().isFinishing());
    }

    @Test public void aDeviceThatIsNoWatchLeadsBackToTheChoice() throws Exception {
        wifi();
        flow().finder.put(WatchFinder.CONNECT + "/a", new Endpoint("192.168.1.20", 41234));
        watch.feature = "false";
        PhoneScreensTest.shown(activity(), "Nhập địa chỉ bằng tay").performClick();
        fields().get(0).setText("192.168.1.20:37123");
        fields().get(1).setText("123456");
        press();
        says(WatchGrant.Result.NOT_WATCH);
        assertEquals(2, fields().size());
        assertFalse(flow().paired());
        watch.feature = "true";
        watch.path = "";
        fields().get(1).setText("123456");
        press();
        // The watch stays paired, for another attempt after the installation or until the user starts over.
        says(WatchGrant.Result.NOT_INSTALLED);
        assertTrue(fields().isEmpty());
        PhoneScreensTest.shown(activity(), "Ghép nối lại").performClick();
        assertEquals(2, fields().size());
    }

    @Test public void onlyAChoiceOfTheUserSurvivesASecondDevice() {
        Endpoint first = new Endpoint("192.168.1.20", 1), second = new Endpoint("192.168.1.21", 2);
        flow().finder.put(WatchFinder.PAIRING + "/a", first);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(first, flow().chosen);
        flow().finder.put(WatchFinder.PAIRING + "/b", second);
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(flow().chosen);
        ((android.widget.RadioButton) PhoneScreensTest.shown(activity(), "192.168.1.21:2")).setChecked(true);
        assertEquals(second, flow().chosen);
        flow().finder.put(WatchFinder.PAIRING + "/c", new Endpoint("192.168.1.22", 3));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(second, flow().chosen);
        assertTrue(((android.widget.RadioButton) PhoneScreensTest.shown(activity(), "192.168.1.21:2")).isChecked());
        flow().finder.put(WatchFinder.PAIRING + "/b", null);
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(flow().chosen);
    }

    @Test public void aUsedCodeIsCleared() throws Exception {
        wifi();
        watch.pairingFails = WatchGrant.Result.WRONG_CODE;
        PhoneScreensTest.shown(activity(), "Nhập địa chỉ bằng tay").performClick();
        fields().get(0).setText("192.168.1.20:37123");
        fields().get(1).setText("123456");
        press();
        says(WatchGrant.Result.WRONG_CODE);
        assertEquals("", fields().get(1).getText().toString());
        assertEquals("192.168.1.20:37123", fields().get(0).getText().toString());
    }

    @Test public void theIntentIsIgnored() {
        Intent intent = new Intent().putExtra("command", "reboot").putExtra("address", "192.168.1.20:37123").putExtra("code", "123456");
        GrantActivity other = Robolectric.buildActivity(GrantActivity.class, intent).setup().get();
        GrantFlow flow = (GrantFlow) other.onRetainNonConfigurationInstance();
        assertEquals("", flow.address + flow.code + flow.port);
        assertNull(flow.chosen);
        assertTrue(watch.log.isEmpty());
    }

    @Test public void everyProblemHasItsOwnText() {
        Set<String> texts = new java.util.HashSet<>();
        for (WatchGrant.Result result : WatchGrant.Result.values()) if (!result.on()) assertTrue(result.name(), texts.add(GrantActivity.problem(result)));
        assertFalse(texts.contains(""));
    }

    @Test public void theFeatureBringsTwoPermissionsAndNoOpenDoor() throws Exception {
        var context = RuntimeEnvironment.getApplication();
        PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(),
                PackageManager.GET_PERMISSIONS | PackageManager.GET_ACTIVITIES);
        Set<String> asked = new java.util.HashSet<>(Set.of(info.requestedPermissions));
        // Test tools of the debug build.
        asked.removeAll(Set.of("android.permission.POST_NOTIFICATIONS", "android.permission.FOREGROUND_SERVICE", "android.permission.FOREGROUND_SERVICE_SPECIAL_USE"));
        assertEquals(Set.of("android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE"), asked);
        for (var activity : info.activities) {
            if (activity.name.endsWith("GrantActivity") || activity.name.endsWith("LicencesActivity")) assertFalse(activity.exported);
            if (activity.name.endsWith("GrantActivity")) assertTrue(activity.processName.endsWith(":grant"));
        }
    }

    @Test public void theGuideLeadsHereAndThePolicyAndTheLicencesAreReachable() {
        Activity guide = Robolectric.buildActivity(CallerGuideActivity.class).setup().get();
        PhoneScreensTest.shown(guide, "Bật quyền từ điện thoại").performClick();
        assertEquals(GrantActivity.class.getName(), shadowOf(guide).getNextStartedActivity().getComponent().getClassName());
        Activity policy = Robolectric.buildActivity(PrivacyActivity.class).setup().get();
        assertNotNull(PhoneScreensTest.shown(policy, OverlayGrant.privacy()[1]));
        PhoneScreensTest.shown(policy, "Giấy phép thư viện").performClick();
        Activity notices = Robolectric.buildActivity(LicencesActivity.class, shadowOf(policy).getNextStartedActivity()).setup().get();
        assertNotNull(PhoneScreensTest.shown(notices, "spake2-java 2.2.1 (with spake2-c)"));
        for (String[] licence : LicencesActivity.LICENCES) {
            PhoneScreensTest.shown(notices, licence[0]).performClick();
            Activity text = Robolectric.buildActivity(LicencesActivity.class, shadowOf(notices).getNextStartedActivity()).setup().get();
            assertNotNull(PhoneScreensTest.shown(text, licence[0]));
        }
    }
}
