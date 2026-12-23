package vn.nam.wearbridge;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Person;
import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Looper;
import android.os.UserHandle;
import android.service.notification.StatusBarNotification;
import java.text.Normalizer;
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
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowNotificationListenerService;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Call shapes of the chat apps. WhatsApp marks its ringing notification as a group summary. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
public final class BridgeListenerCallShapesTest {
    private static final String WHATSAPP = "com.whatsapp", BUSINESS = "com.whatsapp.w4b";
    private static final String ZALO = "com.zing.zalo", TELEGRAM = "org.telegram.messenger";
    private static final String[] ALL = {WHATSAPP, BUSINESS, "com.viber.voip", "com.kakao.talk",
            TELEGRAM, ZALO, "com.facebook.orca"};
    private static final String ACTION = "vn.nam.wearbridge.TEST_SUMMARY_CALL";
    private static final int UID = 10300, CALL_ID = 23;
    private final BlockingQueue<Packet> packets = new LinkedBlockingQueue<>();
    private final BlockingQueue<String> invoked = new LinkedBlockingQueue<>();
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent intent) { invoked.add(intent.getStringExtra("command")); }
    };
    private Context context;
    private BridgeListener listener;
    private ServiceController<BridgeListener> controller;
    private ShadowNotificationListenerService active;
    private long time = System.currentTimeMillis() - 1000;

    @Before public void connect() {
        context = RuntimeEnvironment.getApplication();
        var settings = PhoneState.config(context).edit().clear().putBoolean("probe_only", false);
        for (String source : ALL) settings.putBoolean(source, true);
        settings.commit();
        listener = new BridgeListener(Preview::decode, (unused, packet, current) -> {
            if (current.getAsBoolean()) packets.add(packet);
        });
        controller = ServiceController.of(listener, new Intent()).create();
        listener.onListenerConnected();
        active = Shadow.extract(listener);
        context.registerReceiver(receiver, new IntentFilter(ACTION), Context.RECEIVER_NOT_EXPORTED);
    }

    @After public void disconnect() {
        context.unregisterReceiver(receiver);
        controller.destroy();
    }

    @Test public void ringingSummaryNamesTheCallerAndClearsOnRemovalForEverySource() throws Exception {
        for (String source : ALL) {
            StatusBarNotification ringing = post(source, CALL_ID, ringing(source, "Lan", "Lan"));
            Packet card = next("call");
            assertEquals(source, "Lan", card.sender);
            assertFalse(source, card.callToken.isEmpty());
            listener.onNotificationRemoved(ringing);
            assertEquals(card.id, next("clear").id);
        }
        assertQuiet();
    }

    @Test public void buttonsOfARingingSummaryReachTheSource() throws Exception {
        post(WHATSAPP, CALL_ID, ringing(WHATSAPP, "Lan", "Lan"));
        assertEquals(Packet.ACCEPTED, control(next("call").callToken, Packet.ANSWER));
        assertInvoked(Packet.ANSWER);
        post(BUSINESS, CALL_ID, ringing(BUSINESS, "Lan", "Lan"));
        assertEquals(Packet.ACCEPTED, control(next("call").callToken, Packet.DECLINE));
        assertInvoked(Packet.DECLINE);
    }

    @Test public void answeredCallOnTheSameIdClearsTheCard() throws Exception {
        post(WHATSAPP, CALL_ID, ringing(WHATSAPP, "Lan", "Lan"));
        String card = next("call").id;
        post(WHATSAPP, CALL_ID, call(WHATSAPP, "Lan").setStyle(Notification.CallStyle.forOngoingCall(
                person("Lan"), action(WHATSAPP, 1, "hangup"))).build());
        assertEquals(card, next("clear").id);
        assertQuiet();
    }

    @Test public void ringingSummaryThatBecomesAPlainSummaryClearsTheCard() throws Exception {
        post(WHATSAPP, CALL_ID, ringing(WHATSAPP, "Lan", "Lan"));
        String card = next("call").id;
        post(WHATSAPP, CALL_ID, call(WHATSAPP, "Lan").build());
        assertEquals(card, next("clear").id);
        assertQuiet();
    }

    @Test public void onlyTheExplicitIncomingTypeRingsFromASummary() throws Exception {
        for (String source : ALL) {
            PendingIntent hangUp = action(source, 1, "hangup"), answer = action(source, 2, Packet.ANSWER);
            // Plain call with two actions: category, text and full-screen intent do not prove the direction.
            post(source, 1, call(source, "Incoming call from Lan").setFullScreenIntent(answer, true)
                    .addAction(new Notification.Action.Builder(null, "Decline", hangUp).build())
                    .addAction(new Notification.Action.Builder(null, "Answer", answer).build()).build());
            post(source, 2, call(source, "Lan").setStyle(
                    Notification.CallStyle.forOngoingCall(person("Lan"), hangUp)).build());
            post(source, 3, call(source, "Lan").setStyle(
                    Notification.CallStyle.forScreeningCall(person("Lan"), hangUp, answer)).build());
            post(source, 4, call(source, "Lan").setCategory(Notification.CATEGORY_MISSED_CALL).build());
        }
        assertQuiet();
    }

    @Test public void messageSummariesStayIgnoredForEverySource() throws Exception {
        for (String source : ALL) {
            post(source, 5, new Notification.Builder(context, "chat").setCategory(Notification.CATEGORY_MESSAGE)
                    .setGroup("chats").setGroupSummary(true).setContentTitle("Lan").setContentText("Hai tin mới")
                    .addAction(reply(source, 9, "summary")).build());
        }
        assertQuiet();
    }

    @Test public void appNameAndGenericTextAreNeverTheCaller() throws Exception {
        String[] generic = {"WhatsApp", "WhatsApp Business", "Incoming voice call", "WhatsApp video call",
                "Cuộc gọi thoại đến", "Cuộc gọi video đến", "\u200eWhatsApp", ""};
        for (String source : new String[]{WHATSAPP, BUSINESS}) {
            for (String text : generic) {
                assertEquals(source + " title: " + text, "", caller(source, null, text));
                assertEquals(source + " person: " + text, "Lan", caller(source, text, "Lan"));
            }
        }
    }

    @Test public void callerComesFromThePersonAndElseFromTheTitle() throws Exception {
        assertEquals("Lan", caller(WHATSAPP, "Lan", "Tên ở tiêu đề"));
        assertEquals("Lan", caller(WHATSAPP, null, "Lan"));
        assertEquals("Martin Callahan", caller(WHATSAPP, null, "Martin Callahan"));
        String number = "\u202a+00 000 000 000\u202c";
        assertEquals("Lan", caller(WHATSAPP, number, "Lan"));
        assertEquals(number, caller(WHATSAPP, number, "WhatsApp"));
    }

    @Test public void missedCallKeepsItsOwnReplyAndNeverTakesOverTheChat() throws Exception {
        // Same id and title as the chat, without an identity: the closest a missed call can come to it.
        post(WHATSAPP, 7, new Notification.Builder(context, "chat").setCategory(Notification.CATEGORY_MESSAGE)
                .setContentTitle("Lan").setContentText("Tin cũ").addAction(reply(WHATSAPP, 3, "chat")).build());
        Packet chat = next("msg");
        post(WHATSAPP, 7, missed());
        Packet missed = next("msg");
        assertNotEquals(chat.id, missed.id);
        assertNotEquals(chat.scope, missed.scope);
        assertEquals(Packet.UNAVAILABLE, reply(chat.replyToken));
        assertEquals(Packet.ACCEPTED, reply(missed.replyToken));
        assertInvoked("missed");

        post(WHATSAPP, 7, new Notification.Builder(context, "chat").setCategory(Notification.CATEGORY_MESSAGE)
                .setContentTitle("Lan").setContentText("Tin mới").addAction(reply(WHATSAPP, 3, "chat")).build());
        Packet later = next("msg");
        assertNotEquals(missed.id, later.id);
        assertNotEquals(missed.scope, later.scope);
        assertEquals(Packet.ACCEPTED, reply(later.replyToken));
        assertInvoked("chat");
    }

    @Test public void rejectedCallEndsWithAClearAndASeparateMissedCard() throws Exception {
        StatusBarNotification ringing = post(WHATSAPP, CALL_ID, ringing(WHATSAPP, "Lan", "Lan"));
        Packet card = next("call");
        post(WHATSAPP, 1, missed());
        Packet missed = next("msg");
        listener.onNotificationRemoved(ringing);
        assertEquals(card.id, next("clear").id);
        assertNotEquals(card.id, missed.id);
        assertEquals("", missed.callToken);
        assertQuiet();
    }

    /** The texts are the ones Zalo itself uses; its category is "call" in every state. */
    @Test public void zaloPlainCallRingsOnlyWithItsRingingText() throws Exception {
        for (String text : new String[]{"Đang gọi đến", "Đang gọi video đến", "Incoming voice call", "Incoming video call",
                Normalizer.normalize("Đang gọi đến", Normalizer.Form.NFD)}) {
            for (String next : new String[]{"Đang gọi...", "Đang gọi video...", "Calling...", "Đang trong cuộc gọi"}) {
                post(ZALO, CALL_ID, plain("Lan", text));
                Packet card = next("call");
                assertEquals(text, "Lan", card.sender);
                assertEquals("", card.callToken);
                post(ZALO, CALL_ID, plain("Lan", next));
                assertEquals(next, card.id, next("clear").id);
            }
        }
        assertQuiet();
    }

    @Test public void zaloOutgoingOngoingEndedAndMissedCallsNeverRing() throws Exception {
        int id = 100;
        for (String text : new String[]{"Đang gọi...", "Đang gọi video...", "Calling...", "Đang trong cuộc gọi",
                "Đang diễn ra", "In progress", "Cuộc gọi nhỡ", "Missed call from Lan", "Đã kết thúc", ""}) {
            post(ZALO, id++, plain("Lan", text));
            post(ZALO, id++, Notification.Builder.recoverBuilder(context, plain("Lan", text))
                    .setFullScreenIntent(action(ZALO, 1, "open"), true).build());
        }
        // The person's name must not stand in for the call text.
        post(ZALO, id++, plain("Đang gọi đến", "Đang gọi..."));
        post(ZALO, id++, plain("Cuộc gọi nhóm Zalo", "Đang gọi..."));
        post(ZALO, id++, new Notification.Builder(context, "calls").setContentTitle("Lan")
                .setContentText("Đang gọi đến").build());
        post(ZALO, id++, Notification.Builder.recoverBuilder(context, plain("Lan", "Đang gọi đến"))
                .setCategory(Notification.CATEGORY_MISSED_CALL).build());
        post(ZALO, id, Notification.Builder.recoverBuilder(context, plain("Lan", "Đang gọi đến")).setStyle(
                Notification.CallStyle.forOngoingCall(person("Lan"), action(ZALO, 1, "hangup"))).build());
        assertQuiet();
    }

    @Test public void zaloGroupCallNamesTheInviter() throws Exception {
        post(ZALO, 1, plain("Cuộc gọi nhóm", "Lan mời bạn vào"));
        assertEquals("Lan", next("call").sender);
        post(ZALO, 2, plain("Group call", "Lan invites you to join"));
        assertEquals("Lan", next("call").sender);
        Notification styled = ringing(ZALO, "Cuộc gọi nhóm", "Cuộc gọi nhóm");
        styled.extras.putCharSequence(Notification.EXTRA_TEXT, "Lan mời bạn vào");
        post(ZALO, 3, styled);
        assertEquals("Lan", next("call").sender);
        // An invitation outside a call is not a ring.
        post(ZALO, 4, plain("Nhóm lớp", "Lan mời bạn vào"));
        assertQuiet();
    }

    @Test public void zaloCallStyleWithoutANameShowsNoPlaceholder() throws Exception {
        assertEquals("Lan", caller(ZALO, "Lan", "Lan"));
        assertEquals("", caller(ZALO, "___", ""));
        assertEquals("", caller(ZALO, "Zalo", "Zalo"));
    }

    @Test public void telegramNamesThePersonAndNeverItsCallTitle() throws Exception {
        for (String source : new String[]{TELEGRAM, "org.telegram.messenger.web"}) {
            assertEquals("Lan", caller(source, "Lan", "Telegram Call"));
            for (String title : new String[]{"Telegram Call", "Telegram Video Call", "Cuộc gọi Telegram"}) {
                assertEquals(title, "", caller(source, "___", title));
            }
        }
    }

    @Test public void telegramOngoingOutgoingAndMissedCallsNeverRing() throws Exception {
        // Outgoing and answered calls: a plain service notification without category or style.
        Notification.Builder ongoing = new Notification.Builder(context, "other").setOngoing(true)
                .setContentTitle("Ongoing Telegram call").setContentText("Lan").setShowWhen(false)
                .addAction(new Notification.Action.Builder(null, "End call", action(TELEGRAM, 1, "end")).build());
        ongoing.setFlag(Notification.FLAG_FOREGROUND_SERVICE, true);
        post(TELEGRAM, 201, ongoing.build());
        post(TELEGRAM, 202, plain("Telegram Call", "Lan"));
        assertQuiet();

        StatusBarNotification ringing = post(TELEGRAM, 202, ringing(TELEGRAM, "Lan", "Telegram Call"));
        String card = next("call").id;
        post(TELEGRAM, 201, ongoing.build());
        listener.onNotificationRemoved(ringing);
        assertEquals(card, next("clear").id);

        // A missed call is a line in the chat, so its reply belongs to that chat.
        post(TELEGRAM, 1, new Notification.Builder(context, "chat").setCategory(Notification.CATEGORY_MESSAGE)
                .setContentTitle("Lan").setStyle(new Notification.MessagingStyle(person("Chủ máy"))
                        .addMessage("Missed Call", System.currentTimeMillis(), person("Lan")))
                .addAction(reply(TELEGRAM, 3, "chat")).build());
        Packet missed = next("msg");
        assertEquals("Missed Call", missed.text);
        assertEquals(Packet.ACCEPTED, reply(missed.replyToken));
        assertInvoked("chat");
        assertQuiet();
    }

    private Notification plain(String title, String text) {
        return new Notification.Builder(context, "calls").setCategory(Notification.CATEGORY_CALL)
                .setOngoing(true).setContentTitle(title).setContentText(text).build();
    }

    private Notification missed() {
        return new Notification.Builder(context, "individual_chat_defaults_2").setContentTitle("Lan")
                .setCategory(Notification.CATEGORY_MISSED_CALL).setContentText("Cuộc gọi thoại nhỡ")
                .addAction(new Notification.Action.Builder(null, "Gọi lại", action(WHATSAPP, 5, "callback")).build())
                .addAction(reply(WHATSAPP, 6, "missed")).build();
    }

    private String caller(String source, String person, String title) throws InterruptedException {
        StatusBarNotification sbn = post(source, CALL_ID, ringing(source, person, title));
        Packet card = next("call");
        listener.onNotificationRemoved(sbn);
        assertEquals(card.id, next("clear").id);
        return card.sender;
    }

    /** Flags, category, channel and action count as measured on the S24. */
    private Notification ringing(String source, String person, String title) {
        Notification notification = call(source, title).setStyle(Notification.CallStyle.forIncomingCall(
                person("placeholder"), action(source, 1, Packet.DECLINE), action(source, 2, Packet.ANSWER))).build();
        if (person == null) notification.extras.remove(Notification.EXTRA_CALL_PERSON);
        else notification.extras.putParcelable(Notification.EXTRA_CALL_PERSON, person(person));
        notification.extras.putCharSequence(Notification.EXTRA_TITLE, title);
        assertTrue((notification.flags & Notification.FLAG_GROUP_SUMMARY) != 0);
        return notification;
    }

    private Notification.Builder call(String source, String title) {
        Notification.Builder builder = new Notification.Builder(context, "voip_notification_4")
                .setCategory(Notification.CATEGORY_CALL).setContentTitle(title).setWhen(time - 100)
                .setOngoing(true).setGroup("calls").setGroupSummary(true);
        builder.setFlag(Notification.FLAG_FOREGROUND_SERVICE | Notification.FLAG_HIGH_PRIORITY, true);
        return builder;
    }

    private static Person person(String name) { return new Person.Builder().setName(name).build(); }

    private Notification.Action reply(String owner, int request, String command) {
        PendingIntent intent = pending(owner, request, command, PendingIntent.FLAG_MUTABLE);
        return new Notification.Action.Builder(null, "Trả lời", intent)
                .setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY)
                .addRemoteInput(new RemoteInput.Builder("text").build()).build();
    }

    private PendingIntent action(String owner, int request, String command) {
        return pending(owner, request, command, PendingIntent.FLAG_IMMUTABLE);
    }

    private PendingIntent pending(String owner, int request, String command, int flags) {
        // The package in the action keeps the intents of different sources apart.
        PendingIntent intent = PendingIntent.getBroadcast(context, owner.hashCode() + request,
                new Intent(ACTION).setPackage(context.getPackageName()).putExtra("command", command), flags);
        shadowOf(intent).setCreatorPackage(owner);
        shadowOf(intent).setCreatorUid(UID);
        return intent;
    }

    private StatusBarNotification post(String source, int id, Notification notification) {
        StatusBarNotification sbn = new StatusBarNotification(source, source, id, null, UID, 42, 0, notification,
                UserHandle.getUserHandleForUid(UID), time++);
        listener.cancelAllNotifications();
        active.addActiveNotification(sbn);
        listener.onNotificationPosted(sbn);
        return sbn;
    }

    private Packet next(String kind) throws InterruptedException {
        Packet packet = packets.poll(3, TimeUnit.SECONDS);
        assertNotNull("no " + kind + " packet arrived", packet);
        assertEquals(kind, packet.kind);
        return packet;
    }

    private void assertInvoked(String command) {
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(command, invoked.poll());
        assertNull(invoked.poll());
    }

    private void assertQuiet() throws InterruptedException {
        // The answer comes after every earlier event of the listener.
        assertEquals(Packet.UNAVAILABLE, reply("barrier"));
        assertTrue("unexpected packet", packets.isEmpty());
    }

    private String reply(String token) throws InterruptedException {
        BlockingQueue<String> result = new LinkedBlockingQueue<>();
        BridgeListener.reply(new Packet("reply", token, "", "", "test", System.currentTimeMillis(), null), result::add);
        return result.poll(5, TimeUnit.SECONDS);
    }

    private String control(String token, String command) throws InterruptedException {
        BlockingQueue<String> result = new LinkedBlockingQueue<>();
        BridgeListener.controlCall(new Packet(Packet.CALL_ACTION, token, "", "", command,
                System.currentTimeMillis(), null), result::add);
        return result.poll(5, TimeUnit.SECONDS);
    }
}
