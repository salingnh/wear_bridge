package vn.nam.wearbridge;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Person;
import android.content.Context;
import android.content.Intent;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
public final class CallLogReleaseTest {
    @Test public void releaseBuildLogsNothing() {
        ShadowLog.clear();
        CallLog.log(RuntimeEnvironment.getApplication(), PhoneState.Source.WHATSAPP, call("Lan").setStyle(Notification.CallStyle.forIncomingCall(
                new Person.Builder().setName("Lan").build(), action(1), action(2))).build(), true, true);
        assertTrue(ShadowLog.getLogsForTag("WearBridgeCall").isEmpty());
    }

    private static Notification.Builder call(String title) {
        return new Notification.Builder(RuntimeEnvironment.getApplication(), "voip")
                .setCategory(Notification.CATEGORY_CALL).setContentTitle(title).setContentText("Riêng tư")
                .setGroup("calls").setGroupSummary(true);
    }

    private static PendingIntent action(int request) {
        Context context = RuntimeEnvironment.getApplication();
        return PendingIntent.getBroadcast(context, request, new Intent("test"), PendingIntent.FLAG_IMMUTABLE);
    }
}
