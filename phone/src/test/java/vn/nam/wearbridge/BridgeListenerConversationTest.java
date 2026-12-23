package vn.nam.wearbridge;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Person;
import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Looper;
import android.os.Process;
import android.service.notification.StatusBarNotification;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowNotificationListenerService;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class BridgeListenerConversationTest {
    private static final String SRC = "com.whatsapp";
    private static final String ACTION = "vn.nam.wearbridge.TEST_CHAT_REPLY", INPUT = "synthetic_input";
    private static final Person SELF = new Person.Builder().setName("Tôi").setKey("self").build();
    private final BlockingQueue<Packet> sent = new LinkedBlockingQueue<>();
    private final BlockingQueue<String> delivered = new LinkedBlockingQueue<>();
    private final Map<String, StatusBarNotification> posted = new LinkedHashMap<>();
    private final long time = System.currentTimeMillis() - 10_000;
    private long postTime = time;
    private Context context;
    private BridgeListener listener;
    private ServiceController<BridgeListener> controller;
    private ShadowNotificationListenerService active;
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent intent) {
            Bundle result = RemoteInput.getResultsFromIntent(intent);
            delivered.add(intent.getData().getSchemeSpecificPart() + ":" + result.getString(INPUT));
        }
    };

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        PhoneState.config(context).edit().putBoolean(SRC, true).putBoolean("probe_only", false).commit();
        listener = new BridgeListener(Preview::decode, (app, packet, guard) -> {
            if (guard.getAsBoolean()) sent.add(packet);
        });
        controller = ServiceController.of(listener, new Intent()).create();
        listener.onListenerConnected();
        active = Shadow.extract(listener);
        IntentFilter filter = new IntentFilter(ACTION);
        filter.addDataScheme("chat");
        context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
    }

    @After public void tearDown() {
        context.unregisterReceiver(receiver);
        controller.destroy();
    }

    @Test public void chatKeepsItsIdentityAfterItsNotificationIsRemovedAndPostedAgain() throws Exception {
        Packet first = next(post(1, chat("minh", said("Một", 1, "minh"))));
        remove(1);
        assertEquals(Packet.UNAVAILABLE, reply(first.replyToken, "cũ"));
        // The source app repeats what the watch already has.
        Packet second = next(post(1, chat("minh", said("Một", 1, "minh"), said("Hai", 2, "minh"))));
        assertEquals("Hai", second.text);
        assertEquals(first.scope, second.scope);
        assertEquals(first.senderIdentity, second.senderIdentity);
        assertTrue(second.time > first.time);
        assertNotEquals(first.id, second.id);
        assertNull(sent.poll(200, TimeUnit.MILLISECONDS));
        assertEquals(Packet.UNAVAILABLE, reply(first.replyToken, "cũ"));
        assertEquals(Packet.ACCEPTED, reply(second.replyToken, "mới"));
        assertDelivered("minh:mới");
    }

    @Test public void newestMessageWithoutTextStillCarriesTheReply() throws Exception {
        next(post(1, chat("minh", said("Một", 1, "minh"))));
        Packet newest = next(post(1, chat("minh", said("Một", 1, "minh"), said("", 2, "minh"))));
        assertFalse(newest.replyToken.isEmpty());
    }

    @Test public void ownMessageInBetweenIsNotForwardedAndDoesNotEndTheReply() throws Exception {
        Packet first = next(post(1, chat("minh", said("Một", 1, "minh"))));
        var own = new Notification.MessagingStyle.Message("Của tôi", time + 2, SELF);
        post(1, chat("minh", said("Một", 1, "minh"), own));
        assertNull(sent.poll(200, TimeUnit.MILLISECONDS));
        Packet second = next(post(1, chat("minh", said("Một", 1, "minh"), own, said("Hai", 3, "minh"))));
        assertEquals("Hai", second.text);
        assertEquals(first.scope, second.scope);
        assertFalse(second.replyToken.isEmpty());
    }

    @Test public void messagesThatArriveTogetherEndWithAReply() throws Exception {
        post(1, chat("minh", said("Một", 1, "minh"), said("Hai", 2, "minh"), said("Ba", 3, "minh")));
        assertEquals("", next(null).replyToken);
        assertEquals("", next(null).replyToken);
        assertFalse(next(null).replyToken.isEmpty());
    }

    @Test public void differentChatsNeverShareAConversationEvenInOneReusedNotification() throws Exception {
        Packet minh = next(post(1, chat("minh", said("Một", 1, "minh"))));
        Packet lan = next(post(1, chat("lan", said("Hai", 2, "lan"))));
        Packet other = next(post(2, chat("an", said("Ba", 3, "an"))));
        assertNotEquals(minh.scope, lan.scope);
        assertNotEquals(lan.scope, other.scope);
        assertEquals(Packet.UNAVAILABLE, reply(minh.replyToken, "sai"));
        assertEquals(Packet.ACCEPTED, reply(lan.replyToken, "đúng"));
        assertDelivered("lan:đúng");
        assertEquals(minh.scope, next(post(1, chat("minh", said("Bốn", 4, "minh")))).scope);
    }

    @Test public void oneShortcutUsedForDifferentPeopleStaysApart() throws Exception {
        Packet minh = next(post(1, chat("inbox", said("Một", 1, "minh"))));
        Packet lan = next(post(2, chat("inbox", said("Hai", 2, "lan"))));
        assertNotEquals(minh.scope, lan.scope);
    }

    @Test public void chatWithoutAProvenIdentityStartsAgainAfterRemoval() throws Exception {
        Packet first = next(post(1, chat("minh", said("Một", 1, null)).setShortcutId(null)));
        assertEquals(first.scope, next(post(1, chat("minh", said("Hai", 2, null)).setShortcutId(null))).scope);
        remove(1);
        assertNotEquals(first.scope, next(post(1, chat("minh", said("Ba", 3, null)).setShortcutId(null))).scope);
    }

    @Test public void samePersonInTheSameNotificationIsEnoughWithoutAShortcut() throws Exception {
        Packet first = next(post(1, chat("minh", said("Một", 1, "minh")).setShortcutId(null)));
        remove(1);
        assertEquals(first.scope, next(post(1, chat("minh", said("Hai", 2, "minh")).setShortcutId(null))).scope);
        // A second chat with the same person, such as a secret one, has its own notification.
        assertNotEquals(first.scope, next(post(2, chat("minh", said("Ba", 3, "minh")).setShortcutId(null))).scope);
    }

    @Test public void plainNotificationsSplitWhenTheirTitleNamesAnotherChat() throws Exception {
        Packet first = next(post(1, plain("Minh", "Một")));
        assertEquals(first.scope, next(post(1, plain("Minh (2 tin nhắn)", "Hai"))).scope);
        assertNotEquals(first.scope, next(post(1, plain("Lan", "Ba"))).scope);
    }

    @Test public void oneNotificationPerMessageStaysOneChatAndRemovingTheOldKeepsTheNewReply() throws Exception {
        Packet first = next(post(1, chat("minh", said("Một", 1, "minh"))));
        Packet second = next(post(2, chat("minh", said("Hai", 2, "minh"))));
        assertEquals(first.scope, second.scope);
        assertEquals(Packet.UNAVAILABLE, reply(first.replyToken, "cũ"));
        remove(1);
        assertEquals(Packet.ACCEPTED, reply(second.replyToken, "mới"));
        assertDelivered("minh:mới");
    }

    @Test public void repostedMessageKeepsItsIdButGetsANewReply() throws Exception {
        Packet first = next(post(1, chat("minh", said("Một", 1, "minh"))));
        remove(1);
        Packet again = next(post(1, chat("minh", said("Một", 1, "minh"))));
        assertEquals(first.id, again.id);
        assertNotEquals(first.replyToken, again.replyToken);
        assertEquals(Packet.UNAVAILABLE, reply(first.replyToken, "cũ"));
        assertEquals(Packet.ACCEPTED, reply(again.replyToken, "mới"));
        assertDelivered("minh:mới");
    }

    @Test public void secondReplyToOneMessageIsSentOnlyIfItIsTheSameRetry() throws Exception {
        Packet card = next(post(1, chat("minh", said("Một", 1, "minh"))));
        assertEquals(Packet.ACCEPTED, reply(card.replyToken, "đầu"));
        assertEquals(Packet.ACCEPTED, reply(card.replyToken, "đầu"));
        assertEquals(Packet.UNAVAILABLE, reply(card.replyToken, "khác"));
        assertDelivered("minh:đầu");
    }

    @Test public void sourceIdentifiersNeverReachTheWatch() throws Exception {
        String data = new String(next(post(1, chat("minh", said("Một", 1, "person-key")))).encode());
        assertFalse(data.contains("shortcut-minh"));
        assertFalse(data.contains("person-key"));
        assertTrue(PhoneState.config(context).getAll().keySet().stream().noneMatch(key -> key.contains("shortcut")));
    }

    private Notification.Builder plain(String title, String text) {
        return new Notification.Builder(context, "fixture").setCategory(Notification.CATEGORY_MESSAGE)
                .setContentTitle(title).setContentText(text);
    }

    private Notification.MessagingStyle.Message said(String text, long offset, String person) {
        return new Notification.MessagingStyle.Message(text, time + offset,
                new Person.Builder().setName("Lan").setKey(person).build());
    }

    private Notification.Builder chat(String target, Notification.MessagingStyle.Message... messages) {
        var style = new Notification.MessagingStyle(SELF);
        for (var message : messages) style.addMessage(message);
        PendingIntent callback = PendingIntent.getBroadcast(context, 0, new Intent(ACTION)
                .setData(android.net.Uri.fromParts("chat", target, null)).setPackage(context.getPackageName()),
                PendingIntent.FLAG_MUTABLE);
        return new Notification.Builder(context, "fixture").setStyle(style).setShortcutId("shortcut-" + target)
                .addAction(new Notification.Action.Builder(null, "Trả lời", callback)
                        .setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY)
                        .addRemoteInput(new RemoteInput.Builder(INPUT).build()).build());
    }

    private Object post(int id, Notification.Builder builder) {
        var sbn = new StatusBarNotification(SRC, SRC, id, "chat", 1, 1, 0, builder.build(),
                Process.myUserHandle(), ++postTime);
        posted.put(sbn.getKey(), sbn);
        syncActive();
        listener.onNotificationPosted(sbn);
        return null;
    }

    private void remove(int id) {
        var gone = posted.values().stream().filter(entry -> entry.getId() == id).findFirst().orElseThrow();
        posted.remove(gone.getKey());
        syncActive();
        listener.onNotificationRemoved(gone);
    }

    private void syncActive() {
        listener.cancelAllNotifications();
        posted.values().forEach(active::addActiveNotification);
    }

    private Packet next(Object ignored) throws InterruptedException {
        Packet packet = sent.poll(5, TimeUnit.SECONDS);
        assertNotNull(packet);
        return packet;
    }

    private String reply(String token, String text) throws InterruptedException {
        BlockingQueue<String> result = new LinkedBlockingQueue<>();
        BridgeListener.reply(new Packet("reply", token, "", "", text, System.currentTimeMillis(), null), result::add);
        return result.poll(5, TimeUnit.SECONDS);
    }

    private void assertDelivered(String expected) {
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(expected, delivered.poll());
        assertNull(delivered.poll());
    }
}
