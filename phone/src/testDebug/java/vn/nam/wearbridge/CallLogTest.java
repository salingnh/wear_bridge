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
public final class CallLogTest {
    private final Context context = RuntimeEnvironment.getApplication();

    @Test public void matchedCallIsLoggedWithFlagsOnly() {
        PhoneState.config(context).edit().putBoolean("com.whatsapp", true).putBoolean("probe_only", false).commit();
        Notification ringing = call("Lan").setStyle(Notification.CallStyle.forIncomingCall(
                new Person.Builder().setName("Lan").setKey("84000000000").build(), action(1), action(2))).build();
        CallLog.log(context, PhoneState.Source.WHATSAPP, ringing, true, true);
        assertEquals("source=WHATSAPP enabled=true relay=true summary=true category=call type=incoming person=true "
                + "personName=true answer=true decline=true actions=two fullScreen=false service=false titleIsApp=false "
                + "incoming=true named=true reason=matched", only());
    }

    @Test public void everyUnmatchedCallSaysWhy() {
        for (String source : new String[]{"com.whatsapp", "com.zing.zalo", "org.telegram.messenger", "com.viber.voip",
                "com.kakao.talk", "com.facebook.orca"}) PhoneState.config(context).edit().putBoolean(source, true).commit();
        Person lan = new Person.Builder().setName("Lan").build();
        assertReason("source_off", PhoneState.Source.WHATSAPP_BUSINESS, call("Lan"));
        assertReason("type_ongoing", PhoneState.Source.ZALO,
                call("Lan").setStyle(Notification.CallStyle.forOngoingCall(lan, action(1))));
        assertReason("type_screening", PhoneState.Source.TELEGRAM,
                call("Lan").setStyle(Notification.CallStyle.forScreeningCall(lan, action(1), action(2))));
        assertReason("missed_call", PhoneState.Source.WHATSAPP, call("Lan").setCategory(Notification.CATEGORY_MISSED_CALL));
        assertReason("summary_without_type", PhoneState.Source.MESSENGER, call("Lan"));
        for (var source : new PhoneState.Source[]{PhoneState.Source.WHATSAPP, PhoneState.Source.TELEGRAM,
                PhoneState.Source.VIBER, PhoneState.Source.KAKAOTALK}) {
            assertReason("needs_call_type", source, call("Lan").setGroupSummary(false));
        }
        assertReason("no_incoming_text", PhoneState.Source.ZALO, call("Lan").setGroupSummary(false));
        assertReason("text_ended_or_outgoing", PhoneState.Source.ZALO,
                call("Lan").setGroupSummary(false).setContentText("Cuộc gọi nhỡ"));
        assertReason("no_call_category", PhoneState.Source.ZALO,
                call("Lan").setGroupSummary(false).setCategory(null).setFullScreenIntent(action(1), true));
    }

    @Test public void ordinaryMessagesAreNotLogged() {
        CallLog.log(context, PhoneState.Source.WHATSAPP, call("Lan").setCategory(Notification.CATEGORY_MESSAGE).build(),
                false, false);
        assertTrue(ShadowLog.getLogsForTag("WearBridgeCall").isEmpty());
    }

    private void assertReason(String reason, PhoneState.Source source, Notification.Builder call) {
        CallLog.log(context, source, call.build(), false, false);
        String line = only();
        assertTrue(line, line.endsWith(" reason=" + reason));
        assertFalse(line, line.contains("Lan") || line.contains("Riêng tư"));
    }

    private static String only() {
        var lines = ShadowLog.getLogsForTag("WearBridgeCall");
        assertEquals(1, lines.size());
        ShadowLog.clear();
        return lines.get(0).msg;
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
