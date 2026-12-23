package vn.nam.wearbridge;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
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

    private void states(String overlay, String accessibility) {
        Activity screen = Robolectric.buildActivity(CallerSetupActivity.class).setup().get();
        assertNotNull(find(screen, "Quyền phủ\n" + overlay));
        assertNotNull(find(screen, "Trợ năng\n" + accessibility));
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
