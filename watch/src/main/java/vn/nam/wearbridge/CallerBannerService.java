package vn.nam.wearbridge;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;

/** Only lends CallBanner a window above the call screen. It asks for no events and no screen content. */
public final class CallerBannerService extends AccessibilityService {
    static CallerBannerService connected;

    /** The owner has switched the service on. Android connects it a moment later. */
    static boolean switchedOn(Context context) {
        ComponentName service = new ComponentName(context, CallerBannerService.class);
        return context.getSystemService(AccessibilityManager.class)
                .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).stream()
                .anyMatch(info -> service.equals(ComponentName.unflattenFromString(info.getId())));
    }

    @Override protected void onServiceConnected() {
        connected = this;
        CallBanner.grantsChanged();
    }

    @Override public boolean onUnbind(Intent intent) {
        connected = null;
        CallBanner.grantsChanged();
        return false;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}

    @Override public void onInterrupt() {}
}
