package vn.nam.wearbridge;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.service.notification.StatusBarNotification;
import android.view.View;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class ConversationCardTest {
    private static final int CARD = 4;
    private final String node = UUID.randomUUID().toString();
    private final String app = "App-" + node.substring(0, 8);
    private final String minh = UUID.randomUUID().toString(), lan = UUID.randomUUID().toString();
    private final long time = System.currentTimeMillis() - 100;
    private Context context;
    private NotificationManager manager;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        manager = context.getSystemService(NotificationManager.class);
        shadowOf(manager).setNotificationsEnabled(true);
    }

    @Test public void manyMessagesInOneChatStayInOneCardWithTheNewestReply() throws Exception {
        for (int i = 0; i < 3; i++) show("m" + i, "Tin " + i, i, minh, "token");
        assertEquals(1, cards().size());
        assertReplies("m2", card("Tin 2"));
        assertEquals(List.of("Tin 0", "Tin 1", "Tin 2"), texts(card("Tin 2")));
    }

    @Test public void twoChatsOfOneAppGiveTwoCardsThatEachReplyToTheirOwnChat() throws Exception {
        show("a1", "Chào từ Minh", 0, minh, "token");
        show("b1", "Chào từ Lan", 1, lan, "token");
        show("a2", "Minh nữa", 2, minh, "token");
        assertEquals(2, cards().size());
        assertReplies("a2", card("Minh nữa"));
        assertReplies("b1", card("Chào từ Lan"));
        assertEquals(List.of("Chào từ Minh", "Minh nữa"), texts(card("Minh nữa")));
    }

    @Test public void cardHasNoContentIntentAndTheAppListStillOpensEachChat() throws Exception {
        show("a1", "Chào từ Minh", 0, minh, "token");
        show("b1", "Chào từ Lan", 1, lan, "token");
        for (String text : List.of("Chào từ Minh", "Chào từ Lan")) {
            Notification card = card(text);
            assertNull(card.contentIntent);
            assertEquals(app, MessageInbox.app(card));
            assertEquals("Wear Bridge", card.publicVersion.extras.getCharSequence(Notification.EXTRA_TITLE).toString());
            var opened = shadowOf(MessageInbox.open(card)).getSavedIntent();
            assertEquals(InboxActivity.class.getName(), opened.getComponent().getClassName());
            assertEquals(app, opened.getData().getSchemeSpecificPart());
            var history = MessageInbox.cardHistory(opened, time);
            assertEquals(1, history.size());
            assertEquals(text, history.get(0).getString("text"));
        }
    }

    @Test public void appListKeepsAChatReachableAfterTheProcessWasStopped() throws Exception {
        show("a1", "Chào từ Minh", 0, minh, "token");
        java.util.Map<String, ?> memory = ReflectionHelpers.getStaticField(MessageInbox.class, "RECENT");
        memory.clear();
        try (var controller = Robolectric.buildActivity(WatchActivity.class).setup()) {
            ArrayList<View> rows = new ArrayList<>();
            controller.get().getWindow().getDecorView().findViewsWithText(rows, app, View.FIND_VIEWS_WITH_TEXT);
            assertEquals(1, rows.size());
            rows.get(0).performClick();
            assertEquals(InboxActivity.class.getName(),
                    shadowOf(controller.get()).getNextStartedActivity().getComponent().getClassName());
        }
    }

    @Test public void acceptedReplyIsShownAndTheNextMessageBringsTheReplyBack() throws Exception {
        show("a1", "Một", 0, minh, "token");
        show("b1", "Của Lan", 1, lan, "token");
        assertTrue(MessageInbox.settle(context, node, token("a1"), "Mình trả lời", Packet.ACCEPTED));
        Notification answered = card("Mình trả lời");
        assertNull(answered.actions);
        assertTrue((answered.flags & Notification.FLAG_ONLY_ALERT_ONCE) != 0);
        assertReplies("b1", card("Của Lan"));
        // The same message again, with its photo, keeps the used token closed.
        Packet photo = new Packet("msg", "a1", app, "Người", "Một", time + 2, DemoImage.jpeg(), token("a1"), minh)
                .withConversation(minh, "", true);
        show(photo);
        assertNull(card("Mình trả lời").actions);

        show("a2", "Hai", 3, minh, "token");
        assertEquals(List.of("Một", "Mình trả lời", "Hai"), texts(card("Hai")));
        assertReplies("a2", card("Hai"));
        assertEquals(0, card("Hai").flags & Notification.FLAG_ONLY_ALERT_ONCE);
    }

    @Test public void failedReplyKeepsTheBoxButADeadOneIsRemoved() throws Exception {
        show("a1", "Một", 0, minh, "token");
        assertTrue(MessageInbox.settle(context, node, token("a1"), "x", ""));
        assertReplies("a1", card("Một"));
        assertTrue(MessageInbox.settle(context, node, token("a1"), "x", Packet.FAILED));
        assertReplies("a1", card("Một"));
        assertTrue(MessageInbox.settle(context, node, token("a1"), "x", Packet.UNAVAILABLE));
        assertNull(card("Một").actions);
        // The phone can post the same message again with a working token.
        show(new Packet("msg", "a1", app, "Người", "Một", time + 1, null, token("mới"), minh)
                .withConversation(minh, "", true));
        assertReplies("mới", card("Một"));
    }

    @Test public void replyThatFinishesAfterANewerMessageLeavesTheNewerReply() throws Exception {
        show("a1", "Một", 0, minh, "token");
        show("a2", "Hai", 1, minh, "token");
        assertTrue(MessageInbox.settle(context, node, token("a1"), "Mình trả lời", Packet.ACCEPTED));
        assertEquals(List.of("Một", "Mình trả lời", "Hai"), texts(card("Hai")));
        assertReplies("a2", card("Hai"));
    }

    @Test public void dismissedCardReturnsOnlyForANewMessage() throws Exception {
        show("a1", "Một", 0, minh, "token");
        manager.cancel(MessageInbox.tag(node + ":" + minh), CARD);
        show(new Packet("msg", "a1", app, "Người", "Một", time + 1, null, token("mới"), minh)
                .withConversation(minh, "", true));
        assertFalse(MessageInbox.settle(context, node, token("mới"), "x", Packet.ACCEPTED));
        assertEquals(0, cards().size());
        show("a2", "Hai", 2, minh, "token");
        assertReplies("a2", card("Hai"));
        assertEquals(0, card("Hai").flags & Notification.FLAG_ONLY_ALERT_ONCE);
    }

    @Test public void upgradeRemovesOldAppCardsAndKeepsOthers() throws Exception {
        WatchReceiver.channels(context);
        Notification old = new Notification.Builder(context, WatchReceiver.MSG).setSmallIcon(R.drawable.ic_bridge).build();
        manager.notify("inbox:Messenger", CARD, old);
        manager.notify("inbox:other", 9, old);
        manager.notify("rc13", 1, new Notification.Builder(context, WatchReceiver.MSG)
                .setSmallIcon(R.drawable.ic_bridge).setGroup("messages:Zalo").build());
        show("a1", "Một", 0, minh, "token");
        assertEquals(List.of("chat:" + node + ":" + minh, "inbox:other"), Arrays.stream(manager.getActiveNotifications())
                .map(StatusBarNotification::getTag).sorted().collect(Collectors.toList()));
    }

    private void assertReplies(String id, Notification card) {
        assertNotNull(card);
        assertNotNull("reply missing", card.actions);
        assertEquals(1, card.actions.length);
        assertNotNull(card.actions[0].getRemoteInputs());
        PendingIntent reply = card.actions[0].actionIntent;
        assertFalse(shadowOf(reply).isCanceled());
        assertEquals(token(id), shadowOf(reply).getSavedIntent().getData().getSchemeSpecificPart());
    }

    private static String token(String id) {
        return UUID.nameUUIDFromBytes(id.getBytes()).toString();
    }

    private void show(String id, String text, long offset, String scope, String reply) throws Exception {
        show(new Packet("msg", id, app, "Người " + scope.charAt(0), text, time + offset, null,
                reply.isEmpty() ? "" : token(id), scope).withConversation(scope, "", true));
    }

    private void show(Packet packet) throws Exception {
        WatchReceiver.show(context, node, packet.encode());
    }

    private List<StatusBarNotification> cards() {
        return Arrays.stream(manager.getActiveNotifications()).filter(entry -> entry.getId() == CARD)
                .collect(Collectors.toList());
    }

    private Notification card(String newest) {
        return cards().stream().map(StatusBarNotification::getNotification)
                .filter(card -> { var texts = texts(card); return Objects.equals(newest, texts.get(texts.size() - 1)); })
                .findFirst().orElse(null);
    }

    private static List<String> texts(Notification card) {
        return Notification.MessagingStyle.Message.getMessagesFromBundleArray(
                card.extras.getParcelableArray(Notification.EXTRA_MESSAGES)).stream()
                .map(message -> message.getText().toString()).collect(Collectors.toList());
    }
}
