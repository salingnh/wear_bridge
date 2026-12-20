package vn.nam.wearbridge;

import android.app.Activity;
import android.content.Context;
import android.service.notification.StatusBarNotification;
import android.widget.LinearLayout;

final class NotificationFixture {
    static void addControls(Activity activity, LinearLayout box) {}

    static boolean matches(Context context, StatusBarNotification notification) {
        return false;
    }
}
