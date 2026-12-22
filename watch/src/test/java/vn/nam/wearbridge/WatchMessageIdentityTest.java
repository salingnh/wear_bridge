package vn.nam.wearbridge;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.graphics.Bitmap;
import android.service.notification.StatusBarNotification;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.UUID;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class WatchMessageIdentityTest {
    private final String node = UUID.randomUUID().toString();
    private final String scope = UUID.randomUUID().toString();
    private final long time = System.currentTimeMillis() - 100;
    private Context context;
    private NotificationManager manager;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        manager = context.getSystemService(NotificationManager.class);
        shadowOf(manager).setNotificationsEnabled(true);
    }

    @Test public void sameJpegForDistinctIdsHasTwoCardsAndReplayCannotRestoreDismissedCard() throws Exception {
        byte[] jpeg = DemoImage.jpeg();
        Packet first = message("first", time, jpeg, UUID.randomUUID().toString());
        Packet second = message("second", time + 1, jpeg, UUID.randomUUID().toString());
        show(first);
        PendingIntent oldReply = card("first").actions[0].actionIntent;
        show(second);
        assertEquals(2, cards());
        assertTrue(shadowOf(oldReply).isCanceled());
        assertFalse(shadowOf(card("second").actions[0].actionIntent).isCanceled());

        manager.cancel(node + ":first", 1);
        show(first);
        assertEquals(1, cards());
        assertNull(card("first"));
    }

    @Test public void photoEnrichmentReplacesTextCardAndOldRevisionCannotUndoIt() throws Exception {
        String token = UUID.randomUUID().toString();
        Packet text = message("same", time, null, token);
        Packet photo = message("same", time + 1, DemoImage.jpeg(), token);
        show(text);
        PendingIntent originalReply = card("same").actions[0].actionIntent;
        show(photo);
        show(text);
        assertEquals(1, cards());
        Notification updated = card("same");
        assertEquals(Notification.BigPictureStyle.class.getName(), updated.extras.getString(Notification.EXTRA_TEMPLATE));
        assertEquals(originalReply, updated.actions[0].actionIntent);
        assertFalse(shadowOf(originalReply).isCanceled());
        assertEquals(text.expires(), shadowOf(originalReply).getSavedIntent().getLongExtra("expires", 0L));
    }

    @Test public void olderFirstDeliveryKeepsItsPhotoCardButCannotAddAnAction() throws Exception {
        show(message("newer", time + 1, null, UUID.randomUUID().toString()));
        show(message("older", time, DemoImage.jpeg(), UUID.randomUUID().toString()));
        assertEquals(2, cards());
        assertEquals(Notification.BigPictureStyle.class.getName(),
                card("older").extras.getString(Notification.EXTRA_TEMPLATE));
        assertTrue(card("older").actions == null || card("older").actions.length == 0);
    }

    @Test public void legacyPacketWithoutScopeStillAcceptsA320PixelPreview() throws Exception {
        Bitmap bitmap = Bitmap.createBitmap(320, 160, Bitmap.Config.ARGB_8888);
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        try {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 72, jpeg));
        } finally {
            bitmap.recycle();
        }
        show(new Packet("msg", "legacy", "Test", "Fixture", "Text", time, jpeg.toByteArray()));
        assertEquals(1, cards());
        assertEquals(Notification.BigPictureStyle.class.getName(),
                card("legacy").extras.getString(Notification.EXTRA_TEMPLATE));
    }

    @Test public void callCardPostsWithControlsWithoutRequiringCallStylePrivileges() throws Exception {
        String token = UUID.randomUUID().toString();
        show(new Packet("call", "active", "Zalo", "Fixture", "", time, null, "", "", token));
        Notification incoming = card("active");
        assertNotNull(incoming);
        assertEquals(Notification.CATEGORY_CALL, incoming.category);
        assertFalse(Notification.CallStyle.class.getName().equals(
                incoming.extras.getString(Notification.EXTRA_TEMPLATE)));
        assertNull(incoming.fullScreenIntent);
        var open = shadowOf(incoming.contentIntent).getSavedIntent();
        assertEquals(CallActivity.class.getName(), open.getComponent().getClassName());
        assertEquals(time, open.getLongExtra("call_time", 0));
        String callTag = open.getData().getSchemeSpecificPart();
        assertNotNull(CallActivity.activeCall(manager, callTag, time, time));
        assertNull(CallActivity.activeCall(manager, callTag, time, time + Packet.CALL_TTL));
        assertEquals(2, incoming.actions.length);
        PendingIntent answer = incoming.actions[0].actionIntent;
        PendingIntent decline = incoming.actions[1].actionIntent;
        assertNotEquals(answer, decline);
        assertEquals(Packet.ANSWER, shadowOf(answer).getSavedIntent().getAction());
        assertEquals(Packet.DECLINE, shadowOf(decline).getSavedIntent().getAction());
        assertTrue(shadowOf(answer).isImmutable());
        assertTrue(shadowOf(decline).isImmutable());

        show(new Packet("call", "plain", "Zalo", "Fixture", "", time, null));
        Notification plain = card("plain");
        assertNotNull(plain);
        assertTrue(plain.actions == null || plain.actions.length == 0);
        show(new Packet("clear", "active", "", "", "", time + 1, null));
        assertNull(card("active"));
        assertNull(CallActivity.activeCall(manager, callTag, time, time + 1));
    }

    @Test public void requestResponseCapabilityReachesButtonsAndLateUnrelatedResultsAreIgnored() throws Exception {
        String token = UUID.randomUUID().toString();
        Packet legacy = new Packet("call", "legacy-control", "Zalo", "Fixture", "", time, null, "", "", token);
        show(legacy);
        assertFalse(shadowOf(card("legacy-control").actions[1].actionIntent).getSavedIntent()
                .getBooleanExtra("rpc", false));
        String newToken = UUID.randomUUID().toString();
        Packet updated = new Packet("call", "rpc-control", "Zalo", "Fixture", "", time, null, "", "", newToken)
                .withRequestResponse();
        show(updated);
        assertTrue(shadowOf(card("rpc-control").actions[1].actionIntent).getSavedIntent()
                .getBooleanExtra("rpc", false));
        Packet request = new Packet(Packet.CALL_ACTION, newToken, "", "", Packet.DECLINE, time, null);
        Packet response = new Packet(Packet.CALL_RECEIPT, newToken, "", "", Packet.ACCEPTED, time + 15_000, null);
        assertEquals(Packet.ACCEPTED, WatchReplyReceiver.actionResponse(request, response.encode(), time).text);
        Packet old = new Packet(Packet.CALL_RECEIPT, token, "", "", Packet.ACCEPTED, time, null);
        assertNull(WatchReplyReceiver.actionResponse(request, old.encode(), time));
        Packet wrong = new Packet("receipt", newToken, "", "", Packet.ACCEPTED, time, null);
        assertNull(WatchReplyReceiver.actionResponse(request, wrong.encode(), time));
    }

    @Test public void messageGroupsKeepSourceAndAlertPrioritySeparateFromCalls() throws Exception {
        show(new Packet("msg", "zalo-one", "Zalo", "Minh", "Một", time, null));
        WatchReceiver.setPriorityMessages(context, true);
        show(new Packet("msg", "zalo-two", "Zalo", "An", "Hai", time + 1, null));
        show(new Packet("msg", "messenger", "Messenger", "Lan", "Ba", time + 2, null));
        show(new Packet("call", "call", "Zalo", "An", "", time, null));
        String zalo = card("zalo-one").getGroup();
        assertEquals(zalo, card("zalo-two").getGroup());
        assertNotEquals(zalo, card("messenger").getGroup());
        assertNull(card("call").getGroup());
        assertNotEquals(WatchReceiver.MSG_HIGH, card("zalo-one").getChannelId());
        assertEquals(WatchReceiver.MSG_HIGH, card("zalo-two").getChannelId());
        Notification summary = summary(zalo);
        assertTrue((summary.flags & Notification.FLAG_GROUP_SUMMARY) != 0);
        assertEquals(Notification.GROUP_ALERT_CHILDREN, summary.getGroupAlertBehavior());
        manager.cancel(node + ":zalo-one", 1);
        MessageGroups.removeIfEmpty(context, zalo);
        assertNotNull(summary(zalo));
        manager.cancel(node + ":zalo-two", 1);
        MessageGroups.removeIfEmpty(context, zalo);
        assertNull(summary(zalo));
        assertNotNull(summary(card("messenger").getGroup()));
    }

    private Notification summary(String group) {
        return Arrays.stream(manager.getActiveNotifications())
                .filter(entry -> entry.getId() == 3 && group.equals(entry.getTag()))
                .map(StatusBarNotification::getNotification).findFirst().orElse(null);
    }

    private Packet message(String id, long at, byte[] jpeg, String replyToken) {
        return new Packet("msg", id, "Test", "Fixture", "Text", at, jpeg, replyToken, scope);
    }

    private void show(Packet packet) throws Exception {
        WatchReceiver.show(context, node, packet.encode());
    }

    private int cards() {
        return (int) Arrays.stream(manager.getActiveNotifications())
                .map(StatusBarNotification::getTag).filter(tag -> tag != null && tag.startsWith(node + ":")).count();
    }

    private Notification card(String id) {
        return Arrays.stream(manager.getActiveNotifications())
                .filter(entry -> (node + ":" + id).equals(entry.getTag()))
                .map(StatusBarNotification::getNotification).findFirst().orElse(null);
    }
}
