package vn.nam.wearbridge;

import android.content.ComponentName;
import android.content.Context;
import android.content.IntentFilter;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.TextView;
import java.util.ArrayList;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowPackageManager;
import org.robolectric.shadows.ShadowSettings;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
public final class CallerSettingTest {
    private final Context context = RuntimeEnvironment.getApplication();
    private WatchActivity activity;

    @Before public void setUp() {
        ShadowSettings.setCanDrawOverlays(false);
    }

    @Test public void saysWhenItIsOn() throws Exception {
        ShadowSettings.setCanDrawOverlays(true);
        assertTrue(row().getText().toString().contains("Đang bật"));
    }

    @Test public void doesNotOpenAPageThatCannotGrantIt() throws Exception {
        assertNoPage();
        settingsPage("com.google.android.apps.wearable.settings");
        assertNoPage();
    }

    @Test public void opensTheGrantPageWhereOneExists() throws Exception {
        settingsPage("com.example.settings");
        TextView row = row();
        assertTrue(row.getText().toString().contains("Chạm để mở"));
        row.performClick();
        var opened = shadowOf(activity).getNextStartedActivity();
        assertEquals(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, opened.getAction());
        assertEquals("package:" + context.getPackageName(), opened.getDataString());
    }

    private void assertNoPage() {
        TextView row = row();
        assertTrue(row.getText().toString().contains("không có trang cài đặt"));
        assertFalse(row.isClickable());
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

    private TextView row() {
        Bundle settings = new Bundle();
        settings.putBoolean("settings", true);
        activity = Robolectric.buildActivity(WatchActivity.class).setup(settings).get();
        ArrayList<View> found = new ArrayList<>();
        activity.getWindow().getDecorView().findViewsWithText(found, "Tên trên màn gọi", View.FIND_VIEWS_WITH_TEXT);
        assertEquals(1, found.size());
        return (TextView) found.get(0);
    }
}
