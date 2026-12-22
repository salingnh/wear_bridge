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
import android.os.Looper;
import android.os.UserHandle;
import android.service.notification.StatusBarNotification;
import android.telecom.Connection;
import com.google.android.gms.tasks.Tasks;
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
import org.robolectric.shadows.ShadowSystemClock;
import java.time.Duration;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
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
    private final TestTelecom telecom = new TestTelecom();

    private static final class TestTelecom implements MessengerConnectionService.Platform {
        boolean permitted = true;
        String id;
        int adds, removals;

        @Override public boolean add(String id) {
            this.id = id;
            adds++;
            return permitted;
        }
        @Override public void unregister() { removals++; }
    }

    @Before public void connect() {
        context = RuntimeEnvironment.getApplication();
        PhoneState.config(context).edit().putBoolean("probe_only", false).putBoolean(ZALO, true)
                .putBoolean(MESSENGER, true).putBoolean(TELEGRAM, true).commit();
        listener = new BridgeListener(Preview::decode, (unused, packet, current) -> {
            if (current.getAsBoolean()) packets.add(packet);
        }, unused -> telecom);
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

    @Test public void telecomIsOffByDefaultAndIgnoresOtherSourcesAndForeignIntents() throws Exception {
        publish(call(MESSENGER, MESSENGER, 14, 1));
        assertEquals(0, telecom.adds);
        optIn();
        publish(call(ZALO, ZALO, 15, 1));
        publish(call(MESSENGER, ZALO, 16, 1));
        assertEquals(0, telecom.adds);
    }

    @Test public void telecomUsesMessengerTitleWhenCallerPersonIsMissing() throws Exception {
        optIn();
        StatusBarNotification source = call(MESSENGER, MESSENGER, 41, 1);
        source.getNotification().extras.remove(Notification.EXTRA_CALL_PERSON);
        source.getNotification().extras.putCharSequence(Notification.EXTRA_TITLE, "Minh Anh");
        Packet packet = publish(source);

        assertEquals("Minh Anh", MessengerConnectionService.attach(telecom.id).getCallerDisplayName());
        assertFalse(packet.callToken.isEmpty());
    }

    @Test public void telecomPrefersCallerPersonToMessengerTitle() throws Exception {
        optIn();
        StatusBarNotification source = call(MESSENGER, MESSENGER, 42, 1);
        source.getNotification().extras.putCharSequence(Notification.EXTRA_TITLE, "Tên ở tiêu đề");
        publish(source);

        assertEquals("Fixture", MessengerConnectionService.attach(telecom.id).getCallerDisplayName());
    }

    @Test public void telecomDoesNotDisplayGenericMessengerTitleAsCaller() throws Exception {
        optIn();
        StatusBarNotification source = call(MESSENGER, MESSENGER, 43, 1);
        source.getNotification().extras.remove(Notification.EXTRA_CALL_PERSON);
        source.getNotification().extras.putCharSequence(Notification.EXTRA_TITLE, "Cuộc gọi đến");
        publish(source);

        assertNull(MessengerConnectionService.attach(telecom.id).getCallerDisplayName());
    }

    @Test public void telecomFailurePreservesDataLayerAndRejectsLateServiceCallback() throws Exception {
        optIn();
        telecom.permitted = false;
        Packet card = publish(call(MESSENGER, MESSENGER, 14, 1));
        assertEquals(1, telecom.adds);
        assertEquals(1, telecom.removals);
        assertEquals(Connection.STATE_DISCONNECTED, MessengerConnectionService.attach(telecom.id).getState());
        assertEquals(Packet.ACCEPTED, control(card.callToken, Packet.ANSWER));
    }

    @Test public void telecomAsyncRejectionKeepsTheOriginalAction() throws Exception {
        optIn();
        Packet card = publish(call(MESSENGER, MESSENGER, 14, 1));
        MessengerConnectionService.reject(telecom.id);
        assertEquals(1, telecom.removals);
        assertEquals(Connection.STATE_DISCONNECTED, MessengerConnectionService.attach(telecom.id).getState());
        assertEquals(Packet.ACCEPTED, control(card.callToken, Packet.DECLINE));
    }

    @Test public void telecomRespectsSourceAuthenticationWhileLocked() throws Exception {
        optIn();
        StatusBarNotification source = call(MESSENGER, MESSENGER, 14, 1);
        Notification notification = source.getNotification();
        PendingIntent answer = (PendingIntent) notification.extras.get(Notification.EXTRA_ANSWER_INTENT);
        notification.actions = new Notification.Action[]{new Notification.Action.Builder(null, "Answer", answer)
                .setAuthenticationRequired(true).build()};
        KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
        shadowOf(keyguard).setKeyguardLocked(true);
        publish(source);
        Connection connection = MessengerConnectionService.attach(telecom.id);
        connection.onAnswer();
        control("", Packet.ANSWER);
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(invoked.poll());
        shadowOf(keyguard).setKeyguardLocked(false);
        connection.onAnswer();
        control("", Packet.ANSWER);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Packet.ANSWER, invoked.poll());
    }

    @Test public void telecomRepostAndAliasShareOneRegistrationAndOneAction() throws Exception {
        optIn();
        StatusBarNotification source = call(MESSENGER, MESSENGER, 14, 1);
        Packet first = publish(source);
        Connection connection = MessengerConnectionService.attach(telecom.id);
        assertEquals(Connection.STATE_RINGING, connection.getState());
        assertEquals("Fixture", connection.getCallerDisplayName());
        assertEquals(Connection.STATE_DISCONNECTED, MessengerConnectionService.attach(telecom.id).getState());
        StatusBarNotification update = repost(source, source.getNotification().when);
        replaceActive(update);
        listener.onNotificationPosted(update);
        StatusBarNotification alias = new StatusBarNotification(source.getPackageName(), source.getOpPkg(),
                15, null, SOURCE_UID, 42, 0, source.getNotification().clone(), source.getUser(), time++);
        active.addActiveNotification(alias);
        listener.onNotificationPosted(alias);
        Packet second = next();
        assertEquals(1, telecom.adds);
        connection.onAnswer();
        assertEquals(Packet.UNAVAILABLE, control(first.callToken, Packet.DECLINE));
        assertEquals(Packet.UNAVAILABLE, control(second.callToken, Packet.ANSWER));
        assertEquals(Connection.STATE_RINGING, connection.getState());
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Packet.ANSWER, invoked.poll());
        assertNull(invoked.poll());
    }

    @Test public void dataLayerWinsRaceAndRemovalDropsLateTelecomCallback() throws Exception {
        optIn();
        StatusBarNotification source = call(MESSENGER, MESSENGER, 14, 1);
        Packet card = publish(source);
        Connection connection = MessengerConnectionService.attach(telecom.id);
        assertEquals(Packet.ACCEPTED, control(card.callToken, Packet.DECLINE));
        connection.onAnswer();
        listener.onNotificationRemoved(source);
        assertEquals("clear", next().kind);
        assertEquals(Connection.STATE_DISCONNECTED, connection.getState());
        assertEquals(1, telecom.removals);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Packet.DECLINE, invoked.poll());
        assertNull(invoked.poll());
    }

    @Test public void removalWhileRingingClosesTelecomWithoutSendingDecline() throws Exception {
        optIn();
        StatusBarNotification source = call(MESSENGER, MESSENGER, 14, 1);
        publish(source);
        Connection connection = MessengerConnectionService.attach(telecom.id);
        listener.cancelAllNotifications();
        listener.onNotificationRemoved(source);
        assertEquals("clear", next().kind);
        assertEquals(Connection.STATE_DISCONNECTED, connection.getState());
        connection.onDisconnect();
        control("", Packet.ANSWER);
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(invoked.poll());
        assertEquals(1, telecom.removals);
    }

    @Test public void telecomClosesOnSwitchOffAndExpiry() throws Exception {
        optIn();
        Packet first = publish(call(MESSENGER, MESSENGER, 14, 1));
        Connection connection = MessengerConnectionService.attach(telecom.id);
        PhoneState.config(context).edit().putBoolean(PhoneState.MESSENGER_TELECOM, false).commit();
        shadowOf(Looper.getMainLooper()).idle();
        control("", Packet.ANSWER);
        assertEquals(Connection.STATE_DISCONNECTED, connection.getState());
        assertEquals(Packet.ACCEPTED, control(first.callToken, Packet.ANSWER));
        optIn();
        Packet second = publish(call(MESSENGER, MESSENGER, 15, 1));
        Connection expiring = MessengerConnectionService.attach(telecom.id);
        ShadowSystemClock.advanceBy(Duration.ofMillis(Packet.CALL_TTL + 1));
        shadowOf(Looper.getMainLooper()).idle();
        control("", Packet.ANSWER);
        assertEquals(Connection.STATE_DISCONNECTED, expiring.getState());
        assertEquals(2, telecom.removals);
        assertFalse(second.callToken.isEmpty());
    }

    @Test public void onlyCorrelatedOngoingSourceCanActivateAndSupplyHangup() throws Exception {
        optIn();
        StatusBarNotification source = call(MESSENGER, MESSENGER, 14, 1);
        Packet card = publish(source);
        Connection connection = MessengerConnectionService.attach(telecom.id);
        assertEquals(Packet.ACCEPTED, control(card.callToken, Packet.ANSWER));
        assertEquals(Connection.STATE_RINGING, connection.getState());
        Notification ongoing = new Notification.Builder(context, "source-calls")
                .setWhen(source.getNotification().when)
                .setStyle(Notification.CallStyle.forOngoingCall(
                        new Person.Builder().setName("Fixture").setKey("fixture-id").build(),
                        action(MESSENGER, 500, "hangup"))).build();
        StatusBarNotification update = new StatusBarNotification(MESSENGER, MESSENGER,
                14, null, SOURCE_UID, 42, 0, ongoing, source.getUser(), time++);
        replaceActive(update);
        listener.onNotificationPosted(update);
        assertEquals("clear", next().kind);
        assertEquals(Connection.STATE_ACTIVE, connection.getState());
        connection.onDisconnect();
        connection.onDisconnect();
        control("", Packet.ANSWER);
        assertEquals(Connection.STATE_DISCONNECTED, connection.getState());
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Packet.ANSWER, invoked.poll());
        assertEquals("hangup", invoked.poll());
        assertNull(invoked.poll());
    }

    private void optIn() {
        PhoneState.config(context).edit().putBoolean(PhoneState.MESSENGER_TELECOM, true).commit();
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

    @Test public void telecomAndWearCardUseMessengerTitleInsteadOfNumericCallerLabel() throws Exception {
        optIn();
        StatusBarNotification source = call(MESSENGER, MESSENGER, 46, 1);
        source.getNotification().extras.putParcelable(Notification.EXTRA_CALL_PERSON,
                new Person.Builder().setName("1234567890000").setKey("fixture-id").build());
        source.getNotification().extras.putCharSequence(Notification.EXTRA_TITLE, "Minh Anh");
        Packet packet = publish(source);

        assertEquals("Minh Anh", packet.sender);
        assertEquals("Minh Anh", MessengerConnectionService.attach(telecom.id).getCallerDisplayName());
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
                .setStyle(Notification.CallStyle.forIncomingCall(new Person.Builder().setName("Fixture").setKey("fixture-id").build(),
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
