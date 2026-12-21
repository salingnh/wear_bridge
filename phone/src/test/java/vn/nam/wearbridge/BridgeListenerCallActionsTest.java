package vn.nam.wearbridge;

import android.app.ActivityOptions;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.PendingIntent;
import android.app.Person;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.os.Looper;
import android.os.UserHandle;
import android.service.notification.StatusBarNotification;
import com.google.android.gms.tasks.Tasks;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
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
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowNotificationListenerService;
import org.robolectric.shadows.ShadowPendingIntent;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static vn.nam.wearbridge.CallDiagnostics.Outcome.*;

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
    private CallDiagnostics.Attempt diagnosis;
    private final CountDownLatch readingImage = new CountDownLatch(1);
    private final CountDownLatch releaseImage = new CountDownLatch(1);
    private long time = System.currentTimeMillis() - 1000;

    @Before public void connect() {
        context = RuntimeEnvironment.getApplication();
        PhoneState.config(context).edit().putBoolean("probe_only", false).putBoolean(ZALO, true)
                .putBoolean(MESSENGER, true).putBoolean(TELEGRAM, true).commit();
        listener = new BridgeListener((unused, image) -> {
            readingImage.countDown();
            try {
                assertTrue(releaseImage.await(8, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return Preview.UNREADABLE;
        }, (unused, packet, current) -> {
            if (current.getAsBoolean()) packets.add(packet);
        });
        controller = ServiceController.of(listener, new Intent()).create();
        listener.onListenerConnected();
        active = Shadow.extract(listener);
        context.registerReceiver(receiver, new IntentFilter(ACTION), Context.RECEIVER_NOT_EXPORTED);
    }

    @After public void disconnect() {
        releaseImage.countDown();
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
        assertTrue(CallDiagnostics.latestLabel().contains("Đã nhận nút Từ chối"));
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
        assertEquals(SENT, diagnosis.result.outcome());
        assertEquals("broadcast", diagnosis.result.action().type());
        assertEquals(Packet.UNAVAILABLE, control(card.callToken, Packet.DECLINE));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Packet.ANSWER, invoked.poll());
        assertNull(invoked.poll());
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

    @Test public void changedStartTimeRejectsOldControlEvenWithReusedActions() throws Exception {
        StatusBarNotification original = call(MESSENGER, MESSENGER, 12, 1);
        Packet card = publish(original);
        StatusBarNotification changed = repost(original, original.getNotification().when + 1);
        replaceActive(changed);
        assertEquals(Packet.UNAVAILABLE, control(card.callToken, Packet.ANSWER));
        assertEquals(SOURCE_CHANGED, diagnosis.result.outcome());
        assertNotEquals(card.callToken, publish(changed).callToken);
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(invoked.poll());
    }

    @Test public void sourceDisabledAndPhoneExpiryKeepTheirRejectionWhileImageIsDecoding() throws Exception {
        StatusBarNotification incoming = call(MESSENGER, MESSENGER, 13, 1);
        Packet card = publish(incoming);
        Notification image = new Notification.Builder(context, "source-messages").setContentText("Fixture")
                .setStyle(new Notification.BigPictureStyle()
                        .bigPicture(Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888))).build();
        listener.onNotificationPosted(new StatusBarNotification(MESSENGER, MESSENGER, 14, null,
                SOURCE_UID, 42, 0, image, UserHandle.getUserHandleForUid(SOURCE_UID), time++));
        assertTrue(readingImage.await(5, TimeUnit.SECONDS));

        PhoneState.config(context).edit().putBoolean(MESSENGER, false).commit();
        assertEquals(Packet.UNAVAILABLE, control(card.callToken, Packet.ANSWER));
        assertEquals(SOURCE_DISABLED, diagnosis.result.outcome());
        PhoneState.config(context).edit().putBoolean(MESSENGER, true).commit();
        assertEquals(Packet.UNAVAILABLE, control("stale-token", Packet.ANSWER));
        assertEquals(CONTROL_UNAVAILABLE, diagnosis.result.outcome());
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(invoked.poll());
        // System.currentTimeMillis() on the event executor is independent of the looper clock.
        Map<String, ?> states = ReflectionHelpers.getField(listener, "items");
        ReflectionHelpers.setField(states.get(incoming.getKey()), "callTime", card.time - Packet.CALL_TTL);
        assertEquals(Packet.UNAVAILABLE, control(card.callToken, Packet.ANSWER));
        assertEquals(EXPIRED, diagnosis.result.outcome());
        assertEquals(1L, releaseImage.getCount());
    }

    @Test public void withdrawnActiveNotificationHasNoActionEvenBeforeRemovalCallback() throws Exception {
        StatusBarNotification original = call(MESSENGER, MESSENGER, 15, 1);
        Packet card = publish(original);
        listener.cancelAllNotifications();
        assertEquals(Packet.UNAVAILABLE, control(card.callToken, Packet.ANSWER));
        assertEquals(SOURCE_GONE, diagnosis.result.outcome());
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(invoked.poll());
    }

    @Test public void canceledPendingIntentReportsMetadataWithoutAllowingReplay() throws Exception {
        StatusBarNotification incoming = call(MESSENGER, MESSENGER, 16, 1);
        Notification notification = incoming.getNotification();
        PendingIntent answer = (PendingIntent) notification.extras.get(Notification.EXTRA_ANSWER_INTENT);
        notification.actions = new Notification.Action[]{new Notification.Action.Builder(
                (android.graphics.drawable.Icon) null, "Fixture action", answer).setAuthenticationRequired(true).build()};
        Packet card = publish(incoming);
        shadowOf(context.getSystemService(KeyguardManager.class)).setKeyguardLocked(true);
        answer.cancel();
        assertEquals(Packet.FAILED, control(card.callToken, Packet.ANSWER));
        assertEquals(CANCELED, diagnosis.result.outcome());
        assertEquals("broadcast", diagnosis.result.action().type());
        assertEquals("có", diagnosis.result.action().authentication());
        String report = diagnosis.label();
        assertTrue(report.contains("đang khóa"));
        assertFalse(report.contains(card.callToken));
        assertFalse(report.contains("Fixture"));
        assertEquals(Packet.UNAVAILABLE, control(card.callToken, Packet.ANSWER));
        assertEquals(CONTROL_UNAVAILABLE, diagnosis.result.outcome());
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(invoked.poll());
    }

    @Test @Config(shadows = FailingPendingIntent.class)
    public void runtimeSendErrorIsDistinctAndStillConsumesTheControl() throws Exception {
        Packet card = publish(call(MESSENGER, MESSENGER, 17, 1));
        assertEquals(Packet.FAILED, control(card.callToken, Packet.ANSWER));
        assertEquals(SEND_FAILED, diagnosis.result.outcome());
        assertFalse(diagnosis.label().contains("private exception"));
        assertEquals(Packet.UNAVAILABLE, control(card.callToken, Packet.ANSWER));
        assertEquals(CONTROL_UNAVAILABLE, diagnosis.result.outcome());
        assertNull(invoked.poll());
    }

    @Implements(PendingIntent.class)
    public static final class FailingPendingIntent extends ShadowPendingIntent {
        @Implementation @Override protected void send() {
            throw new SecurityException("private exception");
        }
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
        diagnosis = new CallDiagnostics.Attempt(context, command);
        BridgeListener.controlCall(new Packet(Packet.CALL_ACTION, token, "", "", command,
                System.currentTimeMillis(), null), diagnosis, result::add);
        return result.poll(5, TimeUnit.SECONDS);
    }
}
