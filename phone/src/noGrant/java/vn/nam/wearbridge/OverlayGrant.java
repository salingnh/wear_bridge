package vn.nam.wearbridge;

import android.app.Activity;
import android.widget.LinearLayout;

/** Stands in for src/grant when overlayFromPhone is false in gradle.properties. */
final class OverlayGrant {
    static final boolean AVAILABLE = false;

    static String[] privacy() {
        return new String[0];
    }

    static void open(Activity activity) {}

    static void licences(Activity activity, LinearLayout box) {}
}
