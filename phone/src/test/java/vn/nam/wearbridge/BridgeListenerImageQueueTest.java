package vn.nam.wearbridge;

import android.app.Notification;
import android.app.Person;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.UserHandle;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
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
public final class BridgeListenerImageQueueTest {
    private static final int TIMEOUT_SECONDS = 8;
    private static final String SOURCE = "com.facebook.orca";
    private static final byte[] TEST_IMAGE = {1, 2, 3};
    private static final int BLOCKED_IMAGE_WIDTH = 11;
    private final CountDownLatch readingImage = new CountDownLatch(1);
    private final CountDownLatch releaseImage = new CountDownLatch(1);
    private final BlockingQueue<Packet> sent = new LinkedBlockingQueue<>();
    private final BlockingQueue<Route> pendingRoutes = new LinkedBlockingQueue<>();
    private final List<Packet> observed = new ArrayList<>();
    private volatile boolean deferRoute;
    private Context context;
    private ServiceController<BridgeListener> controller;
    private BridgeListener listener;
    private long postTime = System.currentTimeMillis();

    private record Route(Packet packet, BooleanSupplier stillCurrent) {}

    @Before public void createListener() {
        context = RuntimeEnvironment.getApplication();
        PhoneState.config(context).edit().putBoolean(SOURCE, true).putBoolean("probe_only", false).commit();
        listener = new BridgeListener(this::decode, this::send);
        controller = ServiceController.of(listener, new Intent()).create();
        listener.onListenerConnected();
    }

    @After public void destroyListener() {
        releaseImage.countDown();
        if (controller != null) controller.destroy();
    }

    @Test public void hangupAndReplyProceedWhileImageWorkerAndQueueAreFull() throws Exception {
        StatusBarNotification incoming = incomingCall(1);
        listener.onNotificationPosted(incoming);
        Packet call = next("call");
        assertEquals("Lan", call.sender);

        StatusBarNotification blocked = image(2, "blocked image", BLOCKED_IMAGE_WIDTH);
        listener.onNotificationPosted(blocked);
        assertTrue("image task did not reach the decoder", readingImage.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        for (int i = 0; i < BridgeListener.PENDING_IMAGES; i++) {
            listener.onNotificationPosted(image(3 + i, "queued image " + i, 2));
        }
        listener.onNotificationPosted(image(10, "overflow", 2));
        Packet fallback = next("msg");
        assertEquals("overflow\nMở ảnh trên điện thoại.", fallback.text);
        assertNull(fallback.jpeg);
        assertTrue(PhoneState.lastProbe.contains(" · ảnh: bỏ qua do hàng đợi ảnh đầy · "));

        listener.onNotificationRemoved(incoming);
        Packet clear = next("clear");
        assertEquals(call.id, clear.id);
        assertTrue(clear.time > call.time);
        assertEquals("clear arrived before opening the image gate", 1L, releaseImage.getCount());

        BlockingQueue<String> receipts = new LinkedBlockingQueue<>();
        BridgeListener.reply(new Packet("reply", "missing", "", "", "test",
                System.currentTimeMillis(), null), receipts::add);
        assertEquals(Packet.UNAVAILABLE, receipts.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        assertEquals("reply check arrived before opening the image gate", 1L, releaseImage.getCount());

        listener.onNotificationRemoved(blocked);
        listener.onNotificationPosted(text(11, "control barrier"));
        assertEquals("control barrier", next("msg").text);
        releaseImage.countDown();
        for (int i = 0; i < BridgeListener.PENDING_IMAGES; i++) {
            Packet queued = next("msg");
            assertEquals("queued image " + i, queued.text);
            assertArrayEquals(TEST_IMAGE, queued.jpeg);
        }
        assertEquals(1L, observed.stream().filter(packet -> "call".equals(packet.kind)).count());
        assertTrue(observed.stream().noneMatch(packet -> packet.text.equals("blocked image")));
    }

    @Test public void delayedImageCannotReplaceNewerTextForTheSameNotification() throws Exception {
        listener.onNotificationPosted(image(20, "old image", BLOCKED_IMAGE_WIDTH));
        assertTrue(readingImage.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));

        listener.onNotificationPosted(text(20, "new text"));
        assertEquals("new text", next("msg").text);
        listener.onNotificationPosted(image(21, "image barrier", 2));
        releaseImage.countDown();

        Packet barrier = next("msg");
        assertEquals("image barrier", barrier.text);
        assertArrayEquals(TEST_IMAGE, barrier.jpeg);
        assertTrue(observed.stream().noneMatch(packet -> packet.text.equals("old image")));
    }

    @Test public void removedImageIsRejectedEvenAfterPacketWasPrepared() throws Exception {
        deferRoute = true;
        StatusBarNotification image = image(30, "image to remove", 2);
        listener.onNotificationPosted(image);
        Route pending = pendingRoutes.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertNotNull(pending);
        assertArrayEquals(TEST_IMAGE, pending.packet().jpeg);

        listener.onNotificationRemoved(image);
        listener.onNotificationPosted(text(31, "control barrier"));
        Route barrier = pendingRoutes.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertNotNull(barrier);
        assertEquals("control barrier", barrier.packet().text);
        assertTrue(barrier.stillCurrent().getAsBoolean());
        assertFalse(pending.stillCurrent().getAsBoolean());
    }

    @Test public void sameJpegInTwoMessageSendsGetsTwoIdsButReplaysKeepOneAlert() throws Exception {
        long time = System.currentTimeMillis();
        listener.onNotificationPosted(chat(40, time, true, 2));
        Packet first = next("msg");
        listener.onNotificationPosted(chat(40, time + 1, true, 2));
        Packet second = next("msg");
        assertArrayEquals(TEST_IMAGE, first.jpeg);
        assertArrayEquals(TEST_IMAGE, second.jpeg);
        assertNotEquals(first.id, second.id);
        assertEquals(first.scope, Packet.decode(second.encode(), System.currentTimeMillis()).scope);
        assertFalse(first.scope.isEmpty());

        listener.onNotificationPosted(chat(40, time + 1, true, 2));
        listener.onNotificationPosted(chat(40, time, true, 2));
        listener.onNotificationPosted(image(41, "replay barrier", 2));
        assertEquals("replay barrier", next("msg").text);
    }

    @Test public void sameMessageCanGainPhotoWithoutChangingId() throws Exception {
        long time = System.currentTimeMillis();
        listener.onNotificationPosted(chat(50, time, false, 2));
        Packet text = next("msg");
        listener.onNotificationPosted(chat(50, time, true, 2));
        Packet photo = next("msg");
        assertEquals(text.id, photo.id);
        assertNull(text.jpeg);
        assertArrayEquals(TEST_IMAGE, photo.jpeg);
        assertTrue(photo.time > text.time);
    }

    @Test public void twoObservedPhotoSendsSurviveABurstWithinImageQueueBounds() throws Exception {
        long time = System.currentTimeMillis();
        listener.onNotificationPosted(chat(60, time, true, BLOCKED_IMAGE_WIDTH));
        assertTrue(readingImage.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        listener.onNotificationPosted(chat(60, time + 1, true, 2));
        listener.onNotificationPosted(text(61, "control barrier"));
        assertEquals("control barrier", next("msg").text);

        releaseImage.countDown();
        Packet first = next("msg");
        Packet second = next("msg");
        assertArrayEquals(TEST_IMAGE, first.jpeg);
        assertArrayEquals(TEST_IMAGE, second.jpeg);
        assertNotEquals(first.id, second.id);
        assertTrue(first.time < second.time);
    }

    private Preview decode(Context unused, Preview.Source source) {
        Bitmap picture = (Bitmap) source.picture();
        if (picture.getWidth() == BLOCKED_IMAGE_WIDTH) {
            readingImage.countDown();
            try {
                assertTrue("test did not release the image task", releaseImage.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return Preview.UNREADABLE;
            }
        }
        return new Preview("đọc được", TEST_IMAGE, true);
    }

    private void send(Context unused, Packet packet, BooleanSupplier stillCurrent) {
        if (deferRoute) {
            pendingRoutes.add(new Route(packet, stillCurrent));
            return;
        }
        if (stillCurrent.getAsBoolean()) sent.add(packet);
    }

    private Packet next(String kind) throws InterruptedException {
        Packet event = sent.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertNotNull("no " + kind + " packet arrived", event);
        assertEquals(kind, event.kind);
        observed.add(event);
        return event;
    }

    private StatusBarNotification incomingCall(int id) {
        Notification notification = new Notification.Builder(context, "test")
                .setCategory(Notification.CATEGORY_CALL).setContentTitle("Lan")
                .setContentText("Cuộc gọi đến").build();
        notification.extras.putInt(Notification.EXTRA_CALL_TYPE, Notification.CallStyle.CALL_TYPE_INCOMING);
        notification.extras.putParcelable(Notification.EXTRA_CALL_PERSON, new Person.Builder().setName("Lan").build());
        return status(id, notification);
    }

    private StatusBarNotification image(int id, String body, int width) {
        Bitmap picture = Bitmap.createBitmap(width, 2, Bitmap.Config.ARGB_8888);
        return status(id, message(body).setStyle(new Notification.BigPictureStyle().bigPicture(picture)).build());
    }

    private StatusBarNotification text(int id, String body) {
        return status(id, message(body).build());
    }

    private StatusBarNotification chat(int id, long time, boolean photo, int width) {
        Person sender = new Person.Builder().setName("Synthetic sender").setKey("sender").build();
        Notification.MessagingStyle.Message latest = new Notification.MessagingStyle.Message(
                "Synthetic text", time, sender);
        if (photo) latest.setData("image/jpeg", Uri.parse("content://wearbridge.queue.fixture/photo"));
        Notification notification = message("Synthetic text").setStyle(new Notification.MessagingStyle(
                new Person.Builder().setName("Receiver").build()).addMessage(latest)).build();
        if (photo) notification.extras.putParcelable(Notification.EXTRA_PICTURE,
                Bitmap.createBitmap(width, 2, Bitmap.Config.ARGB_8888));
        return status(id, notification);
    }

    private Notification.Builder message(String body) {
        return new Notification.Builder(context, "test")
                .setCategory(Notification.CATEGORY_MESSAGE).setContentTitle("Minh").setContentText(body);
    }

    private StatusBarNotification status(int id, Notification notification) {
        return new StatusBarNotification(SOURCE, SOURCE, id, null, 10_123, 42, 0, notification,
                UserHandle.getUserHandleForUid(10_123), postTime++);
    }
}
