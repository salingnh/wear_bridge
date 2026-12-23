package vn.nam.wearbridge;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class WatchMessageIdentityTest {
    private final String node = UUID.randomUUID().toString();
    private final String testApp = "Test-" + node.substring(0, 8);
    private final String scope = UUID.randomUUID().toString();
    private final long time = System.currentTimeMillis() - 100;
    private Context context;
    private NotificationManager manager;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        manager = context.getSystemService(NotificationManager.class);
        shadowOf(manager).setNotificationsEnabled(true);
    }

    @Test public void sameJpegForDistinctIdsStaysInThreadAndReplayCannotRestoreDismissedCard() throws Exception {
        byte[] jpeg = DemoImage.jpeg();
        Packet first = message("first", time, jpeg, UUID.randomUUID().toString());
        Packet second = message("second", time + 1, jpeg, UUID.randomUUID().toString());
        show(first);
        PendingIntent oldReply = messageCard(testApp).actions[0].actionIntent;
        show(second);
        assertEquals(1, messageCards());
        assertEquals(2, inbox().size());
        assertEquals(inbox().get(0).thread(), inbox().get(1).thread());
        assertTrue(shadowOf(oldReply).isCanceled());
        assertFalse(shadowOf(messageCard(testApp).actions[0].actionIntent).isCanceled());

        manager.cancel(MessageInbox.tag(node + ":" + scope), 4);
        show(first);
        assertEquals(0, messageCards());
        assertNull(messageCard(testApp));
    }

    @Test public void photoEnrichmentReplacesTextCardAndOldRevisionCannotUndoIt() throws Exception {
        String token = UUID.randomUUID().toString();
        Packet text = message("same", time, null, token);
        Packet photo = message("same", time + 1, DemoImage.jpeg(), token);
        show(text);
        PendingIntent originalReply = messageCard(testApp).actions[0].actionIntent;
        show(photo);
        show(text);
        assertEquals(1, messageCards());
        Notification updated = messageCard(testApp);
        assertEquals(1, cardMessages(updated).size());
        assertArrayEquals(photo.jpeg, read(cardMessages(updated).get(0).getDataUri()));
        assertEquals(originalReply, updated.actions[0].actionIntent);
        assertFalse(shadowOf(originalReply).isCanceled());
        assertEquals(text.expires(), shadowOf(originalReply).getSavedIntent().getLongExtra("expires", 0L));
    }

    @Test public void delayedOlderDeliveryStaysInThreadWithoutReplacingLatestReply() throws Exception {
        show(message("newer", time + 1, null, UUID.randomUUID().toString()));
        PendingIntent latest = messageCard(testApp).actions[0].actionIntent;
        show(message("older", time, DemoImage.jpeg(), UUID.randomUUID().toString()));
        assertEquals(1, messageCards());
        assertEquals(2, inbox().size());
        assertNotNull(inbox().get(1).packet().jpeg);
        assertNull(inbox().get(1).reply());
        assertEquals(latest, messageCard(testApp).actions[0].actionIntent);
    }

    @Test public void legacyPacketWithoutScopeStillAcceptsA320PixelPreview() throws Exception {
        Bitmap bitmap = Bitmap.createBitmap(320, 160, Bitmap.Config.ARGB_8888);
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        try {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 72, jpeg));
        } finally {
            bitmap.recycle();
        }
        show(new Packet("msg", "legacy", testApp, "Fixture", "Text", time, jpeg.toByteArray()));
        assertEquals(1, messageCards());
        assertArrayEquals(jpeg.toByteArray(), read(cardMessages(messageCard(testApp)).get(0).getDataUri()));
    }

    @Test public void callCardShowsNameThenAppAndKeepsButtonsBoundToTheirActions() throws Exception {
        String token = UUID.randomUUID().toString();
        show(new Packet("call", "active", "Zalo", "Fixture", "", time, null, "", "", token));
        Notification incoming = card("active");
        assertNotNull(incoming);
        assertEquals(Notification.CATEGORY_CALL, incoming.category);
        assertEquals("Fixture", incoming.extras.getCharSequence(Notification.EXTRA_TITLE).toString());
        assertEquals("Zalo", incoming.extras.getCharSequence(Notification.EXTRA_TEXT).toString());
        assertNull(incoming.extras.getCharSequence(Notification.EXTRA_SUB_TEXT));
        assertTrue((incoming.flags & Notification.FLAG_ONLY_ALERT_ONCE) != 0);
        assertEquals("Wear Bridge", incoming.publicVersion.extras.getCharSequence(Notification.EXTRA_TITLE).toString());
        var open = shadowOf(incoming.contentIntent).getSavedIntent();
        assertEquals(CallActivity.class.getName(), open.getComponent().getClassName());
        assertEquals(time, open.getLongExtra("call_time", 0));
        String callTag = open.getData().getSchemeSpecificPart();
        assertNotNull(CallActivity.activeCall(manager, callTag, time, time));
        assertNotNull(CallActivity.activeCall(manager, callTag, time, time + 60_000));
        assertNull(CallActivity.activeCall(manager, callTag, time, time + Packet.RING_TTL));
        assertEquals(2, incoming.actions.length);
        assertEquals("Nhận", incoming.actions[0].title.toString());
        assertEquals("Từ chối", incoming.actions[1].title.toString());
        assertNull(incoming.fullScreenIntent);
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

    @Test public void eachChatHasItsOwnCardAndANewCardFollowsThePrioritySetting() throws Exception {
        show(new Packet("msg", "m1", "Messenger", "Minh", "Một", time, null, "", scope));
        show(new Packet("msg", "m2", "Messenger", "An", "Hai", time + 1, null, "", UUID.randomUUID().toString()));
        WatchReceiver.setPriorityMessages(context, true);
        String chat = UUID.randomUUID().toString();
        show(new Packet("msg", "w1", "WhatsApp", "Lan", "Ba", time, null, "", chat));
        show(new Packet("msg", "w2", "WhatsApp", "Lan", "Bốn", time + 1, null, "", chat));
        show(new Packet("call", "call", "Messenger", "An", "", time, null));
        assertEquals(3, messageCards());
        assertNotEquals(WatchReceiver.MSG_HIGH, messageCard("Messenger").getChannelId());
        assertEquals(WatchReceiver.MSG_HIGH, messageCard("WhatsApp").getChannelId());
        assertEquals("Bốn", messageCard("WhatsApp").extras.getCharSequence(Notification.EXTRA_TEXT));
        assertNull(card("call").getGroup());
        var messenger = MessageInbox.messages("Messenger", time);
        var whatsApp = MessageInbox.messages("WhatsApp", time);
        assertNotEquals(messenger.get(0).thread(), messenger.get(1).thread());
        assertEquals(whatsApp.get(0).thread(), whatsApp.get(1).thread());
        Notification whatsAppCard = messageCard("WhatsApp");
        var opened = shadowOf(MessageInbox.open(whatsAppCard)).getSavedIntent();
        assertEquals(InboxActivity.class.getName(), opened.getComponent().getClassName());
        assertNull(whatsAppCard.actions);
        assertEquals(List.of("Ba", "Bốn"), cardMessages(whatsAppCard).stream()
                .map(message -> message.getText().toString()).collect(java.util.stream.Collectors.toList()));
        var cardHistory = MessageInbox.cardHistory(opened, time);
        assertEquals(2, cardHistory.size());
        assertEquals("Bốn", cardHistory.get(0).getString("text"));
        assertEquals("Ba", cardHistory.get(1).getString("text"));
        assertEquals(cardHistory.get(0).getString("thread"), cardHistory.get(1).getString("thread"));
        assertTrue(MessageInbox.cardHistory(opened, time + Packet.MESSAGE_TTL + 1).isEmpty());
    }

    @Test public void groupOnlyHidesAdjacentVerifiedSenderEvenWhenNamesMatch() throws Exception {
        String firstPerson = UUID.randomUUID().toString();
        String sameNamePerson = UUID.randomUUID().toString();
        show(message("first", time, null, "").withConversation(firstPerson, "Nhóm thử", false));
        show(message("second", time + 1, null, "").withConversation(firstPerson, "Nhóm thử", false));
        show(message("third", time + 2, null, "").withConversation(sameNamePerson, "Nhóm thử", false));
        show(message("fourth", time + 3, null, "").withConversation("", "Nhóm thử", false));
        show(message("fifth", time + 4, null, "").withConversation(firstPerson, "Nhóm thử", false));
        Intent intent = shadowOf(MessageInbox.open(messageCard(testApp))).getSavedIntent();
        try (var controller = Robolectric.buildActivity(InboxActivity.class, intent).setup()) {
            List<String> text = labels(controller.get().findViewById(android.R.id.content));
            assertEquals(List.of("Nhóm thử", testApp, "Fixture", "Text", "Text", "Fixture", "Text",
                    "Fixture", "Text", "Fixture", "Text"), text);
        }
    }

    @Test public void aHistoryRowOpensOnlyItsOwnChatWithItsReply() throws Exception {
        String secondScope = UUID.randomUUID().toString();
        show(message("first", time, null, UUID.randomUUID().toString()).withConversation("", "Nhóm một", false));
        show(new Packet("msg", "second", testApp, "Fixture", "Khác", time + 1, null, UUID.randomUUID().toString(), secondScope)
                .withConversation("", "Nhóm hai", false));
        assertEquals(2, messageCards());
        assertNotEquals(inbox().get(0).reply().actionIntent, inbox().get(1).reply().actionIntent);
        try (var home = Robolectric.buildActivity(WatchActivity.class).setup()) {
            View root = home.get().findViewById(android.R.id.content);
            String row = labels(root).stream().filter(label -> label.startsWith("Nhóm một\nFixture: Text\n" + testApp + " · "))
                    .findFirst().orElseThrow();
            findText(root, row).performClick();
            Intent opened = shadowOf(home.get()).getNextStartedActivity();
            try (var controller = Robolectric.buildActivity(InboxActivity.class, opened).setup()) {
                List<String> shown = labels(controller.get().findViewById(android.R.id.content));
                assertTrue(shown.contains("Nhóm một"));
                assertTrue(shown.contains("Trả lời"));
                assertFalse(shown.contains("Khác"));
            }
        }
    }

    @Test public void rc15SnapshotStillShowsBothRowsAndOpensOnlyItsStoredPhoto() {
        Intent intent = MessageInbox.open(context, testApp, null);
        Packet photo = message("legacy", time, DemoImage.jpeg(), "");
        MessageActivity.putDetails(intent, photo);
        var history = new ArrayList<Bundle>();
        for (String body : List.of("Ảnh cũ", "Chữ cũ")) {
            Bundle row = new Bundle();
            row.putString("thread", scope);
            row.putString("sender", "Minh");
            row.putString("text", body);
            row.putLong("expires", photo.expires() - history.size());
            history.add(row);
        }
        intent.putParcelableArrayListExtra("recent_messages", history);
        try (var controller = Robolectric.buildActivity(InboxActivity.class, intent).setup()) {
            View root = controller.get().findViewById(android.R.id.content);
            List<String> text = labels(root);
            assertTrue(text.indexOf("Chữ cũ") < text.indexOf("Ảnh cũ"));
            assertEquals(1, text.stream().filter("Mở ảnh"::equals).count());
            assertFalse(text.contains("Trả lời"));
            findText(root, "Mở ảnh").performClick();
            Intent opened = shadowOf(controller.get()).getNextStartedActivity();
            assertEquals(MessageActivity.class.getName(), opened.getComponent().getClassName());
            assertArrayEquals(photo.jpeg, opened.getByteArrayExtra("preview"));
        }
    }

    private static List<Notification.MessagingStyle.Message> cardMessages(Notification card) {
        assertEquals(Notification.MessagingStyle.class.getName(), card.extras.getString(Notification.EXTRA_TEMPLATE));
        return Notification.MessagingStyle.Message.getMessagesFromBundleArray(
                card.extras.getParcelableArray(Notification.EXTRA_MESSAGES));
    }

    private static byte[] read(android.net.Uri uri) throws Exception {
        assertNotNull(uri);
        var provider = Robolectric.setupContentProvider(PreviewProvider.class);
        try (var stream = new android.os.ParcelFileDescriptor.AutoCloseInputStream(provider.openFile(uri, "r"))) {
            // Robolectric's pipe reports the end of the file until its writer thread has run.
            byte[] data = stream.readAllBytes();
            for (int i = 0; i < 100 && data.length == 0; i++) {
                Thread.sleep(20);
                data = stream.readAllBytes();
            }
            return data;
        }
    }

    private static List<String> labels(View view) {
        List<String> result = new ArrayList<>();
        if (view instanceof TextView text) result.add(text.getText().toString());
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) result.addAll(labels(group.getChildAt(i)));
        }
        return result;
    }

    private static TextView findText(View view, String label) {
        if (view instanceof TextView text && label.contentEquals(text.getText())) return text;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView match = findText(group.getChildAt(i), label);
                if (match != null) return match;
            }
        }
        return null;
    }

    private java.util.List<MessageInbox.Entry> inbox() {
        return MessageInbox.messages(testApp, time).stream().filter(entry -> node.equals(entry.node()))
                .collect(java.util.stream.Collectors.toList());
    }

    private Notification messageCard(String app) {
        return Arrays.stream(manager.getActiveNotifications())
                .filter(entry -> MessageInbox.isCard(entry) && entry.getTag().contains(node))
                .map(StatusBarNotification::getNotification).filter(card -> app.equals(MessageInbox.app(card))).findFirst().orElse(null);
    }

    private Packet message(String id, long at, byte[] jpeg, String replyToken) {
        return new Packet("msg", id, testApp, "Fixture", "Text", at, jpeg, replyToken, scope);
    }

    @After public void endCalls() {
        while (CallBanner.held() != null) {
            CallBanner.end(context, CallBanner.held().tag());
            ShadowLooper.idleMainLooper();
        }
    }

    private void show(Packet packet) throws Exception {
        WatchReceiver.show(context, node, packet.encode());
        ShadowLooper.idleMainLooper();
    }

    private int messageCards() {
        return (int) Arrays.stream(manager.getActiveNotifications())
                .map(StatusBarNotification::getTag).filter(tag -> tag != null && tag.startsWith("chat:")).count();
    }

    private Notification card(String id) {
        return Arrays.stream(manager.getActiveNotifications())
                .filter(entry -> (node + ":" + id).equals(entry.getTag()))
                .map(StatusBarNotification::getNotification).findFirst().orElse(null);
    }
}
