package vn.nam.wearbridge;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Person;
import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Looper;
import android.os.Process;
import android.service.notification.StatusBarNotification;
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
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowNotificationListenerService;
import org.robolectric.shadow.api.Shadow;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class BridgeListenerReplyEnrichmentTest {
    private static final String SRC = "com.facebook.orca";
    private static final String ACTION = "vn.nam.wearbridge.TEST_SOURCE_REPLY";
    private static final String INPUT = "synthetic_source_input";
    private static final String VALUE = "fixture";
    private final BlockingQueue<Packet> sent = new LinkedBlockingQueue<>();
    private final BlockingQueue<String> delivered = new LinkedBlockingQueue<>();
    private Context context;
    private BridgeListener listener;
    private ServiceController<BridgeListener> controller;
    private ShadowNotificationListenerService active;
    private final long time = System.currentTimeMillis() - 1_000;
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent intent) {
            Bundle result = RemoteInput.getResultsFromIntent(intent);
            if (result != null) delivered.add(result.getString(INPUT, "unexpected result key"));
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
        context.registerReceiver(receiver, new IntentFilter(ACTION), Context.RECEIVER_NOT_EXPORTED);
    }

    @After public void tearDown() {
        context.unregisterReceiver(receiver);
        controller.destroy();
    }

    @Test public void requestEndpointRepliesWhenWatchClockIsBehind() throws Exception {
        Packet card = publish(1, time, time, 1, "message");
        assertTrue(card.requestResponse);
        Packet action = new Packet("reply", card.replyToken, "", "", VALUE, System.currentTimeMillis() - 35_000, null);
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
        assertEquals("receipt", result.kind);
        assertEquals(card.replyToken, result.id);
        assertEquals(Packet.ACCEPTED, result.text);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(VALUE, delivered.poll());
        assertNull(delivered.poll());
    }

    @Test public void olderCardIsRejectedAfterNewerMessageAndNewCardStillWorks() throws Exception {
        Packet old = publish(1, time, time, 1, "first");
        Packet fresh = publish(1, time + 1, time + 1, 1, "second");
        assertNotEquals(old.id, fresh.id);
        assertNotEquals(old.replyToken, fresh.replyToken);
        assertEquals(Packet.UNAVAILABLE, reply(old.replyToken));
        assertEquals(Packet.ACCEPTED, reply(fresh.replyToken));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(VALUE, delivered.poll());
        assertNull(delivered.poll());
    }

    @Test public void photoEnrichmentPreservesTheOpenReplyAndItsRetrySendsOnlyOnce() throws Exception {
        Packet old = publish(1, time, time, 1, "first");
        Packet fresh = publish(1, time, time + 1, 1, "first", true);
        assertNotNull(fresh.jpeg);
        assertEquals(old.id, fresh.id);
        assertEquals(old.scope, fresh.scope);
        assertEquals(old.replyToken, fresh.replyToken);
        assertEquals(Packet.ACCEPTED, reply(old.replyToken));
        assertEquals(Packet.ACCEPTED, reply(fresh.replyToken));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(VALUE, delivered.poll());
        assertNull(delivered.poll());
    }

    @Test public void photoWithDifferentPendingIntentInvalidatesOldToken() throws Exception {
        Packet old = publish(1, time, time, 1, "first");
        Packet replacement = publish(1, time, time + 1, 2, "first", true);
        assertEquals(old.id, replacement.id);
        assertNotEquals(old.replyToken, replacement.replyToken);
        assertEquals(Packet.UNAVAILABLE, reply(old.replyToken));
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(delivered.poll());
    }

    @Test public void changedResultKeyIsRejectedEvenBeforeListenerProcessesTheUpdate() throws Exception {
        Packet old = publish(1, time, time, 1, "first");
        StatusBarNotification changed = notification(1, time, time, 1, "first", true, "other_input");
        replaceActive(changed);
        assertEquals(Packet.UNAVAILABLE, reply(old.replyToken));

        Packet replacement = publish(changed);
        assertNotEquals(old.replyToken, replacement.replyToken);
        assertEquals(Packet.UNAVAILABLE, reply(old.replyToken));
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(delivered.poll());
    }

    @Test public void fallbackRepostWithNewPostTimeReplacesTheReplyToken() throws Exception {
        StatusBarNotification first = fallbackNotification(time);
        Packet original = publish(first);
        listener.onNotificationPosted(first);
        assertEquals(Packet.UNAVAILABLE, reply("unknown-token"));
        assertNull(sent.poll());

        Packet updated = publish(fallbackNotification(time + 1));
        assertReplacement(original, updated);
        assertEquals(Packet.UNAVAILABLE, reply(original.replyToken));
        assertReplySentOnce(updated);
    }

    @Test public void repostWithOpaqueChangedReplyExtrasReplacesTheReplyToken() throws Exception {
        Packet original = publish(notification(1, time, time, 1, "first", false, INPUT, inputExtras("first")));
        Packet updated = publish(notification(1, time, time + 1, 1, "first", false, INPUT, inputExtras("second")));
        assertReplacement(original, updated);
        assertEquals(Packet.UNAVAILABLE, reply(original.replyToken));
        assertReplySentOnce(updated);
    }

    @Test public void retainedTokenCannotSendAfterSourceIsDisabledOrNotificationIsRemoved() throws Exception {
        Packet old = publish(1, time, time, 1, "first");
        StatusBarNotification photo = notification(1, time, time + 1, 1, "first", true, INPUT);
        assertEquals(old.replyToken, publish(photo).replyToken);
        PhoneState.config(context).edit().putBoolean(SRC, false).commit();
        assertEquals(Packet.UNAVAILABLE, reply(old.replyToken));
        PhoneState.config(context).edit().putBoolean(SRC, true).commit();

        listener.cancelAllNotifications();
        listener.onNotificationRemoved(photo);
        assertEquals(Packet.UNAVAILABLE, reply(old.replyToken));
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(delivered.poll());
    }

    private Packet publish(int id, long sourceTime, long postTime, int target, String body) throws Exception {
        return publish(id, sourceTime, postTime, target, body, false);
    }

    private Packet publish(int id, long sourceTime, long postTime, int target, String body, boolean photo) throws Exception {
        return publish(notification(id, sourceTime, postTime, target, body, photo, INPUT));
    }

    private StatusBarNotification notification(int id, long sourceTime, long postTime, int target,
            String body, boolean photo, String resultKey) {
        return notification(id, sourceTime, postTime, target, body, photo, resultKey, Bundle.EMPTY);
    }

    private StatusBarNotification notification(int id, long sourceTime, long postTime, int target,
            String body, boolean photo, String resultKey, Bundle extras) {
        Notification notification = new Notification.Builder(context, "fixture")
                .setStyle(new Notification.MessagingStyle(new Person.Builder().setName("Local").build())
                        .addMessage(body, sourceTime, new Person.Builder().setName("Peer").setKey("peer").build()))
                .addAction(replyAction(target, resultKey, extras)).build();
        if (photo) notification.extras.putParcelable(Notification.EXTRA_PICTURE,
                Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888));
        return postedNotification(id, notification, postTime);
    }

    private StatusBarNotification fallbackNotification(long postTime) {
        Notification notification = new Notification.Builder(context, "fixture")
                .setCategory(Notification.CATEGORY_MESSAGE).setContentText("plain fixture")
                .addAction(replyAction(1, INPUT, Bundle.EMPTY)).build();
        return postedNotification(1, notification, postTime);
    }

    private Notification.Action replyAction(int target, String resultKey, Bundle extras) {
        Intent intent = new Intent(ACTION).setPackage(context.getPackageName());
        PendingIntent callback = PendingIntent.getBroadcast(context, target, intent, PendingIntent.FLAG_MUTABLE);
        return new Notification.Action.Builder(null, "Synthetic reply", callback)
                .setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY)
                .addRemoteInput(new RemoteInput.Builder(resultKey).addExtras(extras).build()).build();
    }

    private static Bundle inputExtras(String value) {
        Bundle extras = new Bundle();
        extras.putString("fixture_option", value);
        return extras;
    }

    private static StatusBarNotification postedNotification(int id, Notification notification, long postTime) {
        return new StatusBarNotification(SRC, SRC, id, "test", 1, 1, 0,
                notification, Process.myUserHandle(), postTime);
    }

    private static void assertReplacement(Packet original, Packet updated) {
        assertEquals(original.text, updated.text);
        assertEquals(original.id, updated.id);
        assertEquals(original.scope, updated.scope);
        assertNotEquals(original.replyToken, updated.replyToken);
    }

    private void assertReplySentOnce(Packet updated) throws InterruptedException {
        assertEquals(Packet.ACCEPTED, reply(updated.replyToken));
        assertEquals(Packet.ACCEPTED, reply(updated.replyToken));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(VALUE, delivered.poll());
        assertNull(delivered.poll());
    }

    private Packet publish(StatusBarNotification sbn) throws InterruptedException {
        replaceActive(sbn);
        listener.onNotificationPosted(sbn);
        Packet packet = sent.poll(5, TimeUnit.SECONDS);
        assertNotNull(packet);
        assertFalse(packet.replyToken.isEmpty());
        return packet;
    }

    private void replaceActive(StatusBarNotification sbn) {
        listener.cancelAllNotifications();
        active.addActiveNotification(sbn);
    }

    private String reply(String token) throws InterruptedException {
        BlockingQueue<String> result = new LinkedBlockingQueue<>();
        BridgeListener.reply(new Packet("reply", token, "", "", VALUE, System.currentTimeMillis(), null),
                result::add);
        return result.poll(5, TimeUnit.SECONDS);
    }
}
