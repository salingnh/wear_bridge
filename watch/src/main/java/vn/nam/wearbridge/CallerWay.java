package vn.nam.wearbridge;

import android.content.Context;
import android.provider.Settings;
import android.view.WindowManager;
import java.util.ArrayList;
import java.util.List;

/** The two ways to draw above the call screen, in the order in which they are used. */
enum CallerWay {
    /** First, because the system itself keeps this window below the lock screen. */
    OVERLAY("Quyền phủ", WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY),
    /** Stays above the lock screen, so CallBanner must watch the lock itself. */
    ACCESSIBILITY("Trợ năng", WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY);

    final String label;
    final int windowType;
    CallerWay(String label, int windowType) {
        this.label = label;
        this.windowType = windowType;
    }

    static List<CallerWay> granted(boolean overlay, boolean service) {
        List<CallerWay> ways = new ArrayList<>();
        if (overlay) ways.add(OVERLAY);
        if (service) ways.add(ACCESSIBILITY);
        return ways;
    }

    /** What the owner has allowed. The first one is in use. */
    static List<CallerWay> granted(Context context) {
        return granted(Settings.canDrawOverlays(context), CallerBannerService.switchedOn(context));
    }

    /** What can draw at this moment. */
    static List<CallerWay> ready(Context context) {
        return granted(Settings.canDrawOverlays(context), CallerBannerService.connected != null);
    }
}
