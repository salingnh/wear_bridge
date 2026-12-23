package vn.nam.wearbridge;

import android.app.ActivityOptions;
import android.app.Notification;
import android.app.PendingIntent;
import android.app.Person;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Looper;
import android.os.UserHandle;
import android.service.notification.StatusBarNotification;
import com.google.android.gms.tasks.Tasks;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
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
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.shadows.ShadowNotificationListenerService;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
public final class BridgeListenerCallActionsTest {
    private static final String ZALO = "com.zing.zalo";
    private static final String MESSENGER = "com.facebook.orca";
    private static final String TELEGRAM = "org.telegram.messenger";
    private static final String ACTION = "vn.nam.wearbridge.TEST_CALL_CONTROL";
    private static final int SOURCE_UID = 10200;
    private final BlockingQueue<Packet> packets = new LinkedBlockingQueue<>();
    private final BlockingQueue<String> invoked = new LinkedBlockingQueue<>();
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent intent) {
            invoked.add(intent.getStringExtra("command"));
        }
    };
    private Context context;
    private BridgeListener listener;
    private ServiceController<BridgeListener> controller;
    private ShadowNotificationListenerService active;
    private long time = System.currentTimeMillis() - 1000;

    @Before public void connect() {
        context = RuntimeEnvironment.getApplication();
        PhoneState.config(context).edit().putBoolean("probe_only", false).putBoolean(ZALO, true)
                .putBoolean(MESSENGER, true).putBoolean(TELEGRAM, true).commit();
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

    @Test public void genuineAnswerAndDeclineGoToTheirOwnCallsAcrossSources() throws Exception {
        assertExecutes(ZALO, Packet.ANSWER, 1);
        assertExecutes(MESSENGER, Packet.DECLINE, 2);
        assertExecutes(TELEGRAM, Packet.ANSWER, 3);
    }

    @Test @Config(sdk = 36)
    public void answerActivityRequestsOnlyVisibleLaunchOnAndroid16() {
        PendingIntent activity = PendingIntent.getActivity(context, 30, new Intent(ACTION),
                PendingIntent.FLAG_IMMUTABLE);
        ActivityOptions options = BridgeListener.callActivityOptions(true, activity);
        assertNotNull(options);
        assertEquals(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE,
                options.getPendingIntentBackgroundActivityStartMode());
        assertNull(BridgeListener.callActivityOptions(false, activity));
        assertNull(BridgeListener.callActivityOptions(true, action(MESSENGER, 31, Packet.ANSWER)));
    }

    @Test public void oldAndroidKeepsExistingCallLaunchBehavior() {
        PendingIntent activity = PendingIntent.getActivity(context, 32, new Intent(ACTION),
                PendingIntent.FLAG_IMMUTABLE);
        assertNull(BridgeListener.callActivityOptions(true, activity));
    }

    @Test public void requestEndpointDeclinesWhenWatchClockIsAhead() throws Exception {
        Packet card = publish(call(MESSENGER, MESSENGER, 9, 1));
        assertTrue(card.requestResponse);
        Packet action = new Packet(Packet.CALL_ACTION, card.callToken, "", "", Packet.DECLINE,
                System.currentTimeMillis() + 15_000, null);
        var response = new PhoneReceiver().onRequest("watch", Packet.ACTION_REQUEST_PATH, action.encode());
        byte[] data = CompletableFuture.supplyAsync(() -> {
            try {
                return Tasks.await(response, 5, TimeUnit.SECONDS);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        }).get(6, TimeUnit.SECONDS);
        Packet result = Packet.decode(data, System.currentTimeMillis());
        assertNotNull(result);
        assertEquals(Packet.CALL_RECEIPT, result.kind);
        assertEquals(card.callToken, result.id);
        assertEquals(Packet.ACCEPTED, result.text);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Packet.DECLINE, invoked.poll());
        assertNull(invoked.poll());
    }

    @Test public void missingAndForeignActionsLeaveTheCallAlertWithoutControls() throws Exception {
        StatusBarNotification missing = call(ZALO, ZALO, 4, 1);
        missing.getNotification().extras.remove(Notification.EXTRA_DECLINE_INTENT);
        assertEquals("", publish(missing).callToken);
        assertEquals("", publish(call(MESSENGER, "com.example.foreign", 5, 2)).callToken);
    }

    @Test public void sameRingingCallCanBeAnsweredBeforeRepostCallback() throws Exception {
        StatusBarNotification original = call(MESSENGER, MESSENGER, 10, 1);
        Packet card = publish(original);
        replaceActive(repost(original, original.getNotification().when));
        assertEquals(Packet.ACCEPTED, control(card.callToken, Packet.ANSWER));
        assertEquals(Packet.UNAVAILABLE, control(card.callToken, Packet.DECLINE));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Packet.ANSWER, invoked.poll());
        assertNull(invoked.poll());
    }

    @Test public void wearCardUsesMessengerTitleWhenCallerPersonIsMissing() throws Exception {
        StatusBarNotification source = call(MESSENGER, MESSENGER, 41, 1);
        source.getNotification().extras.remove(Notification.EXTRA_CALL_PERSON);
        source.getNotification().extras.putCharSequence(Notification.EXTRA_TITLE, "Minh Anh");
        Packet packet = publish(source);

        assertEquals("Minh Anh", packet.sender);
        assertFalse(packet.callToken.isEmpty());
    }

    @Test public void wearCardPrefersCallerPersonToMessengerTitle() throws Exception {
        StatusBarNotification source = call(MESSENGER, MESSENGER, 42, 1);
        source.getNotification().extras.putCharSequence(Notification.EXTRA_TITLE, "Tên ở tiêu đề");
        Packet packet = publish(source);

        assertEquals("Fixture", packet.sender);
    }

    @Test public void wearCardDoesNotDisplayGenericMessengerTitleAsCaller() throws Exception {
        StatusBarNotification source = call(MESSENGER, MESSENGER, 43, 1);
        source.getNotification().extras.remove(Notification.EXTRA_CALL_PERSON);
        source.getNotification().extras.putCharSequence(Notification.EXTRA_TITLE, "Cuộc gọi đến");
        Packet packet = publish(source);

        assertEquals("", packet.sender);
    }

    @Test public void sameUnnamedMessengerCallerWithStableKeyCanBeAnsweredAfterRepost() throws Exception {
        StatusBarNotification original = call(MESSENGER, MESSENGER, 44, 1);
        original.getNotification().extras.putParcelable(Notification.EXTRA_CALL_PERSON,
                new Person.Builder().setKey("fixture-id").build());
        Packet card = publish(original);
        replaceActive(repost(original, original.getNotification().when));

        assertEquals(Packet.ACCEPTED, control(card.callToken, Packet.ANSWER));
        assertEquals(Packet.UNAVAILABLE, control(card.callToken, Packet.DECLINE));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Packet.ANSWER, invoked.poll());
        assertNull(invoked.poll());
    }

    @Test public void sameTitleDoesNotIdentifyRepostedCallWithoutCallerPerson() throws Exception {
        StatusBarNotification original = call(MESSENGER, MESSENGER, 45, 1);
        original.getNotification().extras.remove(Notification.EXTRA_CALL_PERSON);
        original.getNotification().extras.putCharSequence(Notification.EXTRA_TITLE, "Minh Anh");
        Packet card = publish(original);
        replaceActive(repost(original, original.getNotification().when));

        assertEquals(Packet.UNAVAILABLE, control(card.callToken, Packet.ANSWER));
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(invoked.poll());
    }

    @Test public void wearCardUsesMessengerTitleInsteadOfNumericCallerLabel() throws Exception {
        StatusBarNotification source = call(MESSENGER, MESSENGER, 46, 1);
        source.getNotification().extras.putParcelable(Notification.EXTRA_CALL_PERSON,
                new Person.Builder().setName("1234567890000").setKey("fixture-id").build());
        source.getNotification().extras.putCharSequence(Notification.EXTRA_TITLE, "Minh Anh");
        Packet packet = publish(source);

        assertEquals("Minh Anh", packet.sender);
    }

    @Test public void sameRingingCallKeepsExistingCardAfterRepostCallback() throws Exception {
        StatusBarNotification original = call(MESSENGER, MESSENGER, 11, 1);
        Packet card = publish(original);
        StatusBarNotification update = repost(original, original.getNotification().when);
        replaceActive(update);
        listener.onNotificationPosted(update);
        assertEquals(Packet.ACCEPTED, control(card.callToken, Packet.DECLINE));
        assertNull(packets.poll());
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Packet.DECLINE, invoked.poll());
    }

    @Test public void buttonsWorkForALongRingButNotPastItsBound() throws Exception {
        StatusBarNotification longRing = call(MESSENGER, MESSENGER, 50, 1);
        Packet card = publish(longRing);
        startedAgo(longRing, 60_000);
        assertEquals(Packet.ACCEPTED, control(card.callToken, Packet.DECLINE));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Packet.DECLINE, invoked.poll());

        StatusBarNotification stale = call(MESSENGER, MESSENGER, 51, 1);
        Packet expired = publish(stale);
        startedAgo(stale, Packet.RING_TTL);
        assertEquals(Packet.UNAVAILABLE, control(expired.callToken, Packet.ANSWER));
        assertNull(invoked.poll());
    }

    private void startedAgo(StatusBarNotification sbn, long age) {
        Map<String, ?> items = ReflectionHelpers.getField(listener, "items");
        ReflectionHelpers.setField(items.get(sbn.getKey()), "callTime", System.currentTimeMillis() - age);
    }

    @Test public void changedStartTimeRejectsOldControlEvenWithReusedActions() throws Exception {
        StatusBarNotification original = call(MESSENGER, MESSENGER, 12, 1);
        Packet card = publish(original);
        StatusBarNotification changed = repost(original, original.getNotification().when + 1);
        replaceActive(changed);
        assertEquals(Packet.UNAVAILABLE, control(card.callToken, Packet.ANSWER));
        assertNotEquals(card.callToken, publish(changed).callToken);
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(invoked.poll());
    }

    @Test public void staleControlCannotDeclineARepostedOrRemovedCall() throws Exception {
        Packet previous = publish(call(ZALO, ZALO, 6, 1));
        StatusBarNotification updated = call(ZALO, ZALO, 6, 2);
        replaceActive(updated);
        assertEquals(Packet.UNAVAILABLE, control(previous.callToken, Packet.DECLINE));
        Packet current = publish(updated);
        assertNotEquals(previous.callToken, current.callToken);
        listener.onNotificationRemoved(updated);
        assertEquals("clear", next().kind);
        assertEquals(Packet.UNAVAILABLE, control(current.callToken, Packet.ANSWER));
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(invoked.poll());
    }

    private void assertExecutes(String source, String command, int id) throws Exception {
        Packet packet = publish(call(source, source, id, 1));
        assertFalse(packet.callToken.isEmpty());
        assertEquals(Packet.ACCEPTED, control(packet.callToken, command));
        assertEquals(Packet.UNAVAILABLE, control(packet.callToken, Packet.DECLINE));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(command, invoked.poll());
        assertNull(invoked.poll());
    }

    private StatusBarNotification call(String source, String owner, int id, int revision) {
        int request = id * 100 + revision * 2;
        Notification notification = new Notification.Builder(context, "source-calls")
                .setWhen(time - 100)
                .setStyle(Notification.CallStyle.forIncomingCall(new Person.Builder().setName("Fixture").build(),
                        action(owner, request, Packet.DECLINE), action(owner, request + 1, Packet.ANSWER)))
                .build();
        return new StatusBarNotification(source, source, id, null, SOURCE_UID, 42, 0, notification,
                UserHandle.getUserHandleForUid(SOURCE_UID), time++);
    }

    private StatusBarNotification repost(StatusBarNotification original, long when) {
        Notification updated = original.getNotification().clone();
        updated.when = when;
        return new StatusBarNotification(original.getPackageName(), original.getOpPkg(), original.getId(),
                original.getTag(), original.getUid(), 42, 0, updated, original.getUser(), time++);
    }

    private PendingIntent action(String owner, int request, String command) {
        Intent intent = new Intent(ACTION).setPackage(context.getPackageName()).putExtra("command", command);
        PendingIntent action = PendingIntent.getBroadcast(context, request, intent, PendingIntent.FLAG_IMMUTABLE);
        shadowOf(action).setCreatorPackage(owner);
        shadowOf(action).setCreatorUid(SOURCE_UID);
        return action;
    }

    private void replaceActive(StatusBarNotification sbn) {
        listener.cancelAllNotifications();
        active.addActiveNotification(sbn);
    }

    private Packet publish(StatusBarNotification sbn) throws InterruptedException {
        replaceActive(sbn);
        listener.onNotificationPosted(sbn);
        Packet packet = next();
        assertEquals("call", packet.kind);
        return packet;
    }

    private Packet next() throws InterruptedException {
        Packet packet = packets.poll(5, TimeUnit.SECONDS);
        assertNotNull(packet);
        return packet;
    }

    private String control(String token, String command) throws InterruptedException {
        BlockingQueue<String> result = new LinkedBlockingQueue<>();
        BridgeListener.controlCall(new Packet(Packet.CALL_ACTION, token, "", "", command,
                System.currentTimeMillis(), null), result::add);
        return result.poll(5, TimeUnit.SECONDS);
    }
}
