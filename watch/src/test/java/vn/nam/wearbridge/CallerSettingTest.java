package vn.nam.wearbridge;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.provider.Settings;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowPackageManager;
import org.robolectric.shadows.ShadowSettings;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
public final class CallerSettingTest {
    private final Context context = RuntimeEnvironment.getApplication();

    @Before public void setUp() {
        grant(false, false);
    }

    @Test public void showsBothWaysTheirStateAndTheOneInUse() {
        states("Chưa cấp", "Chưa cấp");
        grant(true, false);
        states("Đã cấp · Đang dùng", "Chưa cấp");
        grant(false, true);
        states("Chưa cấp", "Đã cấp · Đang dùng");
        grant(true, true);
        states("Đã cấp · Đang dùng", "Đã cấp · Dự phòng");
    }

    @Test public void onlyAgreeingOpensTheAccessibilitySettings() {
        Activity guide = guide(CallerWay.ACCESSIBILITY);
        find(guide, "Mở Trợ năng").performClick();
        assertEquals(CallerConsentActivity.class.getName(), next(guide).getComponent().getClassName());

        Activity later = Robolectric.buildActivity(CallerConsentActivity.class).setup().get();
        assertNull(next(later));
        find(later, "Để sau").performClick();
        assertTrue(later.isFinishing());
        assertNull(next(later));

        var left = Robolectric.buildActivity(CallerConsentActivity.class).setup();
        left.pause().stop().destroy();
        assertNull(next(left.get()));

        Activity agreed = Robolectric.buildActivity(CallerConsentActivity.class).setup().get();
        find(agreed, "Đồng ý").performClick();
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, next(agreed).getAction());
    }

    @Test public void anOwnerWhoHasTheServiceOnIsNotAskedAgainButCanReadIt() {
        grant(false, true);
        Activity guide = guide(CallerWay.ACCESSIBILITY);
        find(guide, "Mở Trợ năng").performClick();
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, next(guide).getAction());
        find(guide, "Dịch vụ này làm gì?").performClick();
        assertEquals(CallerConsentActivity.class.getName(), next(guide).getComponent().getClassName());
        Activity text = Robolectric.buildActivity(CallerConsentActivity.class).setup().get();
        assertNull(find(text, "Đồng ý"));
        assertNotNull(find(text, "Đóng"));
    }

    @Test public void saysWhenTheWatchHasNoOverlayPage() throws Exception {
        assertNoPage();
        settingsPage("com.google.android.apps.wearable.settings");
        assertNoPage();
    }

    @Test public void opensTheOverlayPageWhereOneExists() throws Exception {
        settingsPage("com.example.settings");
        Activity guide = guide(CallerWay.OVERLAY);
        find(guide, "Mở trang cấp quyền").performClick();
        Intent opened = next(guide);
        assertEquals(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, opened.getAction());
        assertEquals("package:" + context.getPackageName(), opened.getDataString());
    }

    private void states(String overlay, String accessibility) {
        Activity screen = Robolectric.buildActivity(CallerSetupActivity.class).setup().get();
        assertNotNull(find(screen, "Quyền phủ\n" + overlay));
        assertNotNull(find(screen, "Trợ năng\n" + accessibility));
    }

    private void assertNoPage() {
        Activity guide = guide(CallerWay.OVERLAY);
        assertNull(find(guide, "Mở trang cấp quyền"));
        assertTrue(texts(guide).stream().anyMatch(view -> view.getText().toString().contains("không có trang cài đặt")));
    }

    private Activity guide(CallerWay way) {
        return Robolectric.buildActivity(CallerGuideActivity.class, CallerGuideActivity.open(context, way)).setup().get();
    }

    private void grant(boolean overlay, boolean service) {
        ShadowSettings.setCanDrawOverlays(overlay);
        AccessibilityServiceInfo info = new AccessibilityServiceInfo();
        ResolveInfo resolved = new ResolveInfo();
        resolved.serviceInfo = new ServiceInfo();
        resolved.serviceInfo.packageName = context.getPackageName();
        resolved.serviceInfo.name = CallerBannerService.class.getName();
        ReflectionHelpers.setField(info, "mResolveInfo", resolved);
        ReflectionHelpers.setField(info, "mComponentName", new ComponentName(context, CallerBannerService.class));
        shadowOf(context.getSystemService(AccessibilityManager.class))
                .setEnabledAccessibilityServiceList(service ? List.of(info) : List.of());
    }

    private void settingsPage(String app) throws Exception {
        ShadowPackageManager packages = shadowOf(context.getPackageManager());
        ComponentName page = new ComponentName(app, app + ".Overlay");
        packages.addActivityIfNotPresent(page);
        IntentFilter filter = new IntentFilter(Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
        filter.addCategory("android.intent.category.DEFAULT");
        filter.addDataScheme("package");
        packages.addIntentFilterForActivity(page, filter);
    }

    private static Intent next(Activity activity) {
        return shadowOf(activity).getNextStartedActivity();
    }

    private static TextView find(Activity activity, String text) {
        return texts(activity).stream().filter(view -> view.getText().toString().equals(text)).findFirst().orElse(null);
    }

    private static List<TextView> texts(Activity activity) {
        List<TextView> texts = new ArrayList<>();
        collect(activity.findViewById(android.R.id.content), texts);
        return texts;
    }

    private static void collect(View view, List<TextView> texts) {
        if (view instanceof TextView text) texts.add(text);
        if (view instanceof android.view.ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), texts);
        }
    }
}
