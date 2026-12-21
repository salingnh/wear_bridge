package vn.nam.wearbridge;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Person;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.UserHandle;
import android.service.notification.StatusBarNotification;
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
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
public final class BridgeListenerOttSourcesTest {
    private static final String VIBER = "com.viber.voip";
    private static final String KAKAO = "com.kakao.talk";
    private static final String WHATSAPP = "com.whatsapp";
    private static final String BUSINESS = "com.whatsapp.w4b";
    private static final String TELEGRAM = "org.telegram.messenger";
    private static final String TELEGRAM_WEB = "org.telegram.messenger.web";
    private static final String SENDER = "테스트 사용자";
    private static final String BODY = "안녕하세요, 테스트 메시지입니다 👋";
    private static final byte[] TEST_IMAGE = {1, 2, 3};
    private final BlockingQueue<Packet> sent = new LinkedBlockingQueue<>();
    private Context context;
    private ServiceController<BridgeListener> controller;
    private BridgeListener listener;
    private long postTime = System.currentTimeMillis();

    @Before public void connectListener() {
        context = RuntimeEnvironment.getApplication();
        PhoneState.config(context).edit().clear().putBoolean("probe_only", false).commit();
        PhoneState.lastProbe = "no event";
        listener = new BridgeListener((unused, source) -> source.picture() == null ? Preview.UNREADABLE
                : new Preview("đọc được", TEST_IMAGE, true), (unused, packet, stillCurrent) -> {
            if (stillCurrent.getAsBoolean()) sent.add(packet);
        });
        controller = ServiceController.of(listener, new Intent()).create();
        listener.onListenerConnected();
    }

    @After public void disconnectListener() {
        controller.destroy();
    }

    @Test public void exactPackagesAreIndependentAndOptIn() throws Exception {
        assertEquals(PhoneState.Source.VIBER, PhoneState.Source.from(VIBER));
        assertEquals(PhoneState.Source.KAKAOTALK, PhoneState.Source.from(KAKAO));
        assertNull(PhoneState.Source.from(VIBER + ".test"));
        assertNull(PhoneState.Source.from(KAKAO + ".test"));
        post(VIBER, 1, message().build());
        post(KAKAO, 2, message().build());
        assertQuiet();

        PhoneState.config(context).edit().putBoolean(VIBER, true).putBoolean(KAKAO + ".test", true).commit();
        post(KAKAO, 2, message().build());
        post(KAKAO + ".test", 3, message().build());
        post(VIBER, 1, message().build());
        assertEquals("Viber", next("msg").app);
        assertQuiet();

        PhoneState.config(context).edit().putBoolean(VIBER, false).putBoolean(KAKAO, true).commit();
        post(VIBER, 1, message().build());
        post(KAKAO, 2, message().build());
        assertEquals("KakaoTalk", next("msg").app);
        assertQuiet();
    }

    @Test public void diagnosticModeReportsFlagsWithoutForwardingOrShowingPrivateText() throws Exception {
        PhoneState.config(context).edit().putBoolean(KAKAO, true).putBoolean("probe_only", true).commit();
        post(KAKAO, 1, message().build());
        assertQuiet();
        assertEquals("KakaoTalk · chữ: có · ảnh: không thấy · trả lời: không thấy", PhoneState.lastProbe);
    }

    @Test public void koreanMessagingStyleTextRoundTripsAndRepeatedPostIsSuppressed() throws Exception {
        enableSources();
        Notification notification = new Notification.Builder(context, "ott-test")
                .setStyle(messagingStyle(new Notification.MessagingStyle.Message(BODY, 100, person(SENDER))))
                .build();
        post(KAKAO, 1, notification);
        Packet original = next("msg");
        Packet decoded = Packet.decode(original.encode(), System.currentTimeMillis());
        assertNotNull(decoded);
        assertEquals("KakaoTalk", decoded.app);
        assertEquals(SENDER, decoded.sender);
        assertEquals(BODY, decoded.text);
        assertNull(decoded.jpeg);
        assertEquals("", decoded.replyToken);
        post(KAKAO, 1, notification);
        assertQuiet();
    }

    @Test public void replyRequiresAnActionWithUsableFreeFormRemoteInput() throws Exception {
        enableSources();
        PendingIntent mutable = replyIntent(PendingIntent.FLAG_MUTABLE);
        int reply = Notification.Action.SEMANTIC_ACTION_REPLY;
        int none = Notification.Action.SEMANTIC_ACTION_NONE;

        post(VIBER, 1, message().addAction(action("Respond", reply, mutable, true, false)).build());
        assertFalse(next("msg").replyToken.isEmpty());
        post(KAKAO, 2, message().addAction(action("답장", none, mutable, true, false)).build());
        assertFalse(next("msg").replyToken.isEmpty());

        post(KAKAO, 3, message().addAction(new Notification.Action.Builder(null, "답장", mutable)
                .setSemanticAction(reply).build()).build());
        assertEquals("", next("msg").replyToken);
        post(KAKAO, 4, message().addAction(action("답장", reply, mutable, false, false)).build());
        assertEquals("", next("msg").replyToken);
        post(KAKAO, 5, message().addAction(action("답장", reply, mutable, true, true)).build());
        assertEquals("", next("msg").replyToken);
        post(KAKAO, 6, message().addAction(action("답장", reply,
                replyIntent(PendingIntent.FLAG_IMMUTABLE), true, false)).build());
        assertEquals("", next("msg").replyToken);
    }

    @Test public void imagePreviewOrFallbackRequiresAnActualImageSignal() throws Exception {
        enableSources();
        String photoText = "사진을 보냈습니다";
        post(KAKAO, 1, message().setContentText(photoText).build());
        Packet text = next("msg");
        assertNull(text.jpeg);
        assertEquals(photoText, text.text);

        Bitmap picture = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888);
        post(VIBER, 2, message().setStyle(new Notification.BigPictureStyle().bigPicture(picture)).build());
        assertArrayEquals(TEST_IMAGE, next("msg").jpeg);

        Notification.MessagingStyle.Message photo = new Notification.MessagingStyle.Message(
                photoText, 100, person(SENDER)).setData("image/jpeg", Uri.parse("content://fixture/unreadable"));
        post(KAKAO, 3, message().setStyle(messagingStyle(photo)).build());
        Packet fallback = next("msg");
        assertNull(fallback.jpeg);
        assertEquals(photoText + "\nMở ảnh trên điện thoại.", fallback.text);
    }

    @Test public void onlyExplicitIncomingCallTypeProducesAnAlert() throws Exception {
        enableSources();
        for (String source : new String[]{VIBER, KAKAO}) {
            post(source, 1, call(0));
            post(source, 2, call(Notification.CallStyle.CALL_TYPE_ONGOING));
            post(source, 3, call(Notification.CallStyle.CALL_TYPE_SCREENING));
            post(source, 4, new Notification.Builder(context, "ott-test")
                    .setContentTitle("Incoming call from fixture")
                    .setFullScreenIntent(replyIntent(PendingIntent.FLAG_IMMUTABLE), true).build());
        }
        assertQuiet();

        Notification incoming = call(Notification.CallStyle.CALL_TYPE_INCOMING);
        incoming.extras.putParcelable(Notification.EXTRA_CALL_PERSON, person(SENDER));
        StatusBarNotification active = post(KAKAO, 5, incoming);
        Packet named = next("call");
        assertEquals("KakaoTalk", named.app);
        assertEquals(SENDER, named.sender);
        assertEquals("", named.replyToken);
        post(KAKAO, 5, incoming);
        listener.onNotificationRemoved(active);
        assertEquals(named.id, next("clear").id);

        post(VIBER, 5, call(Notification.CallStyle.CALL_TYPE_INCOMING));
        Packet anonymous = next("call");
        assertEquals("Viber", anonymous.app);
        assertEquals("", anonymous.sender);
        post(VIBER, 5, call(Notification.CallStyle.CALL_TYPE_ONGOING));
        assertEquals(anonymous.id, next("clear").id);
        assertQuiet();
    }

    @Test public void waveTwoSourcesStartDisabledAndRouteOnlyTheirOwnPackages() throws Exception {
        assertEquals(PhoneState.Source.WHATSAPP, PhoneState.Source.from(WHATSAPP));
        assertEquals(PhoneState.Source.WHATSAPP_BUSINESS, PhoneState.Source.from(BUSINESS));
        assertEquals(PhoneState.Source.TELEGRAM, PhoneState.Source.from(TELEGRAM));
        assertEquals(PhoneState.Source.TELEGRAM, PhoneState.Source.from(TELEGRAM_WEB));
        assertNull(PhoneState.Source.from("com.whatsapp.clone"));
        assertNull(PhoneState.Source.from("org.telegram.messenger.web.test"));
        assertNull(PhoneState.Source.from("org.thunderdog.challegram"));
        postWaveTwoMessages();
        assertQuiet();

        PhoneState.config(context).edit().putBoolean(WHATSAPP, true).commit();
        postWaveTwoMessages();
        assertEquals("WhatsApp", next("msg").app);
        assertQuiet();

        PhoneState.config(context).edit().putBoolean(WHATSAPP, false).putBoolean(BUSINESS, true).commit();
        postWaveTwoMessages();
        assertEquals("WhatsApp Business", next("msg").app);
        assertQuiet();

        PhoneState.config(context).edit().putBoolean(BUSINESS, false).putBoolean(TELEGRAM, true).commit();
        postWaveTwoMessages();
        Packet play = next("msg");
        Packet direct = next("msg");
        assertEquals("Telegram", play.app);
        assertEquals("Telegram", direct.app);
        assertNotEquals(play.id, direct.id);
        assertQuiet();

        PhoneState.config(context).edit().putBoolean(TELEGRAM, false).commit();
        postWaveTwoMessages();
        assertQuiet();
    }

    @Test public void waveTwoCallsRequireStructuredIncomingEvidenceAndClearOnRemoval() throws Exception {
        enableWaveTwoSources();
        PendingIntent tap = replyIntent(PendingIntent.FLAG_IMMUTABLE);
        for (String pkg : new String[]{WHATSAPP, BUSINESS, TELEGRAM, TELEGRAM_WEB}) {
            post(pkg, 1, new Notification.Builder(context, "ott-test").setCategory(Notification.CATEGORY_CALL)
                    .setContentTitle("Incoming call from fixture").setFullScreenIntent(tap, true).build());
            post(pkg, 2, call(Notification.CallStyle.CALL_TYPE_ONGOING));
        }
        assertQuiet();

        Notification incoming = new Notification.Builder(context, "ott-test")
                .setStyle(Notification.CallStyle.forIncomingCall(person(SENDER), tap, tap)).build();
        for (String pkg : new String[]{WHATSAPP, BUSINESS, TELEGRAM, TELEGRAM_WEB}) {
            StatusBarNotification active = post(pkg, 3, incoming);
            Packet alert = next("call");
            assertEquals(PhoneState.Source.from(pkg).label, alert.app);
            assertEquals(SENDER, alert.sender);
            assertEquals("", alert.replyToken);
            listener.onNotificationRemoved(active);
            assertEquals(alert.id, next("clear").id);
        }
        assertQuiet();
    }

    @Test public void waveTwoReplyTokenRequiresUsableRemoteInput() throws Exception {
        enableWaveTwoSources();
        int reply = Notification.Action.SEMANTIC_ACTION_REPLY;
        Notification.Action usable = action("Reply", reply, replyIntent(PendingIntent.FLAG_MUTABLE), true, false);
        Notification.Action immutable = action("Reply", reply, replyIntent(PendingIntent.FLAG_IMMUTABLE), true, false);
        post(WHATSAPP, 1, message().addAction(usable).build());
        assertFalse(next("msg").replyToken.isEmpty());
        post(BUSINESS, 1, message().addAction(immutable).build());
        assertEquals("", next("msg").replyToken);
        post(TELEGRAM, 1, message().build());
        assertEquals("", next("msg").replyToken);
    }

    private void postWaveTwoMessages() {
        for (String pkg : new String[]{WHATSAPP, BUSINESS, TELEGRAM, TELEGRAM_WEB}) {
            post(pkg, 1, message().build());
        }
    }

    private void enableWaveTwoSources() {
        PhoneState.config(context).edit().putBoolean(WHATSAPP, true).putBoolean(BUSINESS, true)
                .putBoolean(TELEGRAM, true).commit();
    }

    private void enableSources() {
        PhoneState.config(context).edit().putBoolean(VIBER, true).putBoolean(KAKAO, true).commit();
    }

    private Packet next(String kind) throws InterruptedException {
        Packet packet = sent.poll(8, TimeUnit.SECONDS);
        assertNotNull("no " + kind + " packet arrived", packet);
        assertEquals(kind, packet.kind);
        return packet;
    }

    private void assertQuiet() throws InterruptedException {
        // An expired request drains earlier listener events without touching any PendingIntent.
        BlockingQueue<String> result = new LinkedBlockingQueue<>();
        BridgeListener.reply(new Packet("reply", "barrier", "", "", "test", 0, null), result::add);
        assertEquals(Packet.UNAVAILABLE, result.poll(8, TimeUnit.SECONDS));
        assertTrue("unexpected packet", sent.isEmpty());
    }

    private Notification.Builder message() {
        return new Notification.Builder(context, "ott-test").setCategory(Notification.CATEGORY_MESSAGE)
                .setContentTitle(SENDER).setContentText(BODY);
    }

    private static Notification.MessagingStyle messagingStyle(Notification.MessagingStyle.Message message) {
        return new Notification.MessagingStyle(person("로컬 사용자")).addMessage(message);
    }

    private static Person person(String name) {
        return new Person.Builder().setName(name).build();
    }

    private Notification call(int type) {
        Notification notification = new Notification.Builder(context, "ott-test")
                .setCategory(Notification.CATEGORY_CALL).setContentTitle("수신 전화").build();
        notification.extras.putInt(Notification.EXTRA_CALL_TYPE, type);
        return notification;
    }

    private PendingIntent replyIntent(int flags) {
        return PendingIntent.getBroadcast(context, 0, new Intent("vn.nam.wearbridge.OTT_TEST")
                .setPackage(context.getPackageName()), flags);
    }

    private static Notification.Action action(String label, int semantic, PendingIntent intent,
            boolean freeForm, boolean requiresAuth) {
        return new Notification.Action.Builder(null, label, intent).setSemanticAction(semantic)
                .setAuthenticationRequired(requiresAuth).addRemoteInput(new RemoteInput.Builder("text")
                        .setAllowFreeFormInput(freeForm).setChoices(new String[]{"확인"}).build()).build();
    }

    private StatusBarNotification post(String pkg, int id, Notification notification) {
        StatusBarNotification sbn = new StatusBarNotification(pkg, pkg, id, null, 10_123, 42, 0, notification,
                UserHandle.getUserHandleForUid(10_123), postTime++);
        listener.onNotificationPosted(sbn);
        return sbn;
    }
}
