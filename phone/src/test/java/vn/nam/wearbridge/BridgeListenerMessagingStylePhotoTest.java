package vn.nam.wearbridge;

import android.app.Notification;
import android.app.Notification.MessagingStyle.Message;
import android.app.Person;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Bundle;
import android.os.Parcelable;
import android.os.UserHandle;
import android.service.notification.StatusBarNotification;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class BridgeListenerMessagingStylePhotoTest {
    private static final String SOURCE = "com.facebook.orca";
    private static final String CAPTION = "Synthetic caption";
    private static final String SENDER = "Synthetic sender";
    private static final Uri OTHER_IMAGE = Uri.parse("content://wear-bridge.fixture/preceding");
    private static final Uri OWN_IMAGE = Uri.parse("content://wear-bridge.fixture/own");
    private static final Person SENDER_WITH_KEY = person(SENDER, "synthetic-1", null);
    private final BlockingQueue<Packet> sent = new LinkedBlockingQueue<>();
    private final AtomicInteger precedingReads = new AtomicInteger();
    private final AtomicInteger ownReads = new AtomicInteger();
    private Context context;
    private ServiceController<BridgeListener> controller;
    private BridgeListener listener;
    private long time;

    @Before public void createListener() {
        context = RuntimeEnvironment.getApplication();
        time = System.currentTimeMillis();
        PhoneState.config(context).edit().putBoolean(SOURCE, true).putBoolean("probe_only", false).commit();
        provideImage(OTHER_IMAGE, Color.RED, precedingReads);
        provideImage(OWN_IMAGE, Color.BLUE, ownReads);
        listener = new BridgeListener(Preview::decode, (unused, packet, stillCurrent) -> {
            if (stillCurrent.getAsBoolean()) sent.add(packet);
        });
        controller = ServiceController.of(listener, new Intent()).create();
        listener.onListenerConnected();
    }

    @After public void destroyListener() {
        if (controller != null) controller.destroy();
    }

    @Test public void precedingImageAndCaptionWithSameKeyAndTimestampReachThePacket() throws Exception {
        Person pictureSender = person("Photo fallback sender", "synthetic-1", null);
        Packet packet = post(notification(image(OTHER_IMAGE, time, pictureSender), caption(time, SENDER_WITH_KEY)));
        assertCaption(packet, SENDER);
        assertColor(Color.RED, packet);
        assertTrue(precedingReads.get() > 0);
    }

    @Test public void equalPersonUriCanIdentifyPartsWithNoKeys() throws Exception {
        Person sender = person(SENDER, null, "mailto:synthetic@example.invalid");
        Packet packet = post(notification(image(OTHER_IMAGE, time, sender), caption(time, sender)));
        assertCaption(packet, SENDER);
        assertColor(Color.RED, packet);
    }

    @Test public void differentKeysDoNotMatchEvenWithSameDisplayNameAndUri() throws Exception {
        String contact = "mailto:synthetic@example.invalid";
        Person imageSender = person(SENDER, "synthetic-1", contact);
        Person captionSender = person(SENDER, "synthetic-2", contact);
        assertTextOnly(post(notification(image(OTHER_IMAGE, time, imageSender), caption(time, captionSender))));
    }

    @Test public void conflictingPersonUrisAreAmbiguousEvenWithSameKey() throws Exception {
        Person imageSender = person(SENDER, "synthetic-1", "mailto:first@example.invalid");
        Person captionSender = person(SENDER, "synthetic-1", "mailto:second@example.invalid");
        assertTextOnly(post(notification(image(OTHER_IMAGE, time, imageSender), caption(time, captionSender))));
    }

    @Test public void displayNameAloneDoesNotMatchTwoParts() throws Exception {
        Person sender = person(SENDER, null, null);
        assertTextOnly(post(notification(image(OTHER_IMAGE, time, sender), caption(time, sender))));
    }

    @Test public void earlierPhotoInTheSamePostIsSentAsItsOwnMessage() throws Exception {
        Notification both = notification(image(OTHER_IMAGE, time - 1, SENDER_WITH_KEY), caption(time, SENDER_WITH_KEY));
        Packet first = post(both);
        Packet second = next();
        Packet text = CAPTION.equals(first.text) ? first : second, photo = text == first ? second : first;
        assertCaption(text, SENDER);
        assertNull(text.jpeg);
        assertColor(Color.RED, photo);
        assertNotEquals(text.id, photo.id);
        assertTrue(photo.time < text.time);
        assertEquals("", photo.replyToken);
        listener.onNotificationPosted(statusBar(both));
        assertNull("a repost must not send either message again", sent.poll(400, TimeUnit.MILLISECONDS));
    }

    @Test public void onlyMessagesNewerThanTheLastOneSeenAreAdded() throws Exception {
        Message seen = new Message("Một", time - 30, SENDER_WITH_KEY);
        assertEquals("Một", post(notification(seen)).text);
        Message missed = new Message("Hai", time - 20, SENDER_WITH_KEY);
        Message own = new Message("Của tôi", time - 10, (Person) null);
        assertEquals("Hai", post(notification(seen, missed, own, new Message("Ba", time, SENDER_WITH_KEY))).text);
        assertEquals("Ba", next().text);
        assertNull(sent.poll(400, TimeUnit.MILLISECONDS));
    }

    @Test public void oldHistoryInTheFirstPostIsNotReplayed() throws Exception {
        Message old = new Message("Cũ", time - Packet.MESSAGE_TTL - 1_000, SENDER_WITH_KEY);
        assertEquals("Mới", post(notification(old, new Message("Mới", time, SENDER_WITH_KEY))).text);
        assertNull(sent.poll(400, TimeUnit.MILLISECONDS));
    }

    @Test public void avatarPrefersThePersonAndUsesTheLargeIconOnlyOneToOne() throws Exception {
        Icon red = Icon.createWithBitmap(bitmap(Color.RED)), blue = Icon.createWithBitmap(bitmap(Color.BLUE));
        assertAvatar(Color.RED, post(withLargeIcon(blue, false, SENDER_WITH_KEY.toBuilder().setIcon(red).build(), time)));
        assertAvatar(Color.BLUE, post(withLargeIcon(blue, false, SENDER_WITH_KEY, time + 1)));
        assertNull(post(withLargeIcon(blue, true, SENDER_WITH_KEY, time + 2)).avatar);
        Icon unreadable = Icon.createWithContentUri(OWN_IMAGE);
        assertAvatar(Color.BLUE, post(withLargeIcon(blue, false,
                SENDER_WITH_KEY.toBuilder().setIcon(unreadable).build(), time + 3)));
        assertEquals("URI avatars must not block call handling", 0, ownReads.get());
    }

    private Notification withLargeIcon(Icon icon, boolean group, Person sender, long at) {
        Notification.MessagingStyle style = new Notification.MessagingStyle(person("Receiver", "receiver", null))
                .setGroupConversation(group).addMessage("Tin " + at, at, sender);
        if (group) style.setConversationTitle("Nhóm thử");
        return new Notification.Builder(context, "fixture").setCategory(Notification.CATEGORY_MESSAGE)
                .setLargeIcon(icon).setStyle(style).build();
    }

    private static void assertAvatar(int expected, Packet packet) {
        assertNotNull(packet.avatar);
        assertTrue(packet.avatar.length <= Packet.MAX_AVATAR);
        int pixel = BitmapFactory.decodeByteArray(packet.avatar, 0, packet.avatar.length).getPixel(40, 40);
        assertEquals(Color.red(expected), Color.red(pixel), 12);
        assertEquals(Color.blue(expected), Color.blue(pixel), 12);
    }

    @Test public void olderImageBehindAnotherPartIsNotReused() throws Exception {
        assertTextOnly(post(notification(image(OTHER_IMAGE, time, SENDER_WITH_KEY),
                new Message("Intervening message", time, SENDER_WITH_KEY), caption(time, SENDER_WITH_KEY))));
    }

    @Test public void ignoredInvalidPartDoesNotCreateFalseAdjacency() throws Exception {
        Notification notification = notification(image(OTHER_IMAGE, time, SENDER_WITH_KEY),
                caption(time, SENDER_WITH_KEY));
        Parcelable[] parts = notification.extras.getParcelableArray(Notification.EXTRA_MESSAGES);
        notification.extras.putParcelableArray(Notification.EXTRA_MESSAGES,
                new Parcelable[]{parts[0], new Bundle(), parts[1]});
        assertTextOnly(post(notification));
    }

    @Test public void latestMessageKeepsItsOwnImageWhenAnotherPartHasAnImage() throws Exception {
        Packet packet = post(notification(image(OTHER_IMAGE, time, SENDER_WITH_KEY),
                caption(time, SENDER_WITH_KEY).setData("image/png", OWN_IMAGE)));
        assertCaption(packet, SENDER);
        assertColor(Color.BLUE, packet);
        assertEquals(0, precedingReads.get());
        assertTrue(ownReads.get() > 0);
    }

    @Test public void existingBigPictureStillTakesPrecedenceOverGroupedFallback() throws Exception {
        Notification notification = notification(image(OTHER_IMAGE, time, SENDER_WITH_KEY),
                caption(time, SENDER_WITH_KEY));
        Bitmap picture = bitmap(Color.BLUE);
        try {
            notification.extras.putParcelable(Notification.EXTRA_PICTURE, picture);
            Packet packet = post(notification);
            assertCaption(packet, SENDER);
            assertColor(Color.BLUE, packet);
            assertEquals(0, precedingReads.get());
        } finally {
            picture.recycle();
        }
    }

    private Packet post(Notification notification) throws InterruptedException {
        listener.onNotificationPosted(statusBar(notification));
        return next();
    }

    private StatusBarNotification statusBar(Notification notification) {
        return new StatusBarNotification(SOURCE, SOURCE, 1, null, 10_123, 42, 0,
                notification, UserHandle.getUserHandleForUid(10_123), time);
    }

    private Packet next() throws InterruptedException {
        Packet packet = sent.poll(8, TimeUnit.SECONDS);
        assertNotNull("no relay packet arrived", packet);
        assertEquals("msg", packet.kind);
        return packet;
    }

    private Notification notification(Message... messages) {
        Notification.MessagingStyle style = new Notification.MessagingStyle(person("Receiver", "receiver", null));
        for (Message message : messages) style.addMessage(message);
        return new Notification.Builder(context, "fixture").setCategory(Notification.CATEGORY_MESSAGE)
                .setStyle(style).build();
    }

    private static Person person(String name, String key, String uri) {
        return new Person.Builder().setName(name).setKey(key).setUri(uri).build();
    }

    private static Message caption(long time, Person person) {
        return new Message(CAPTION, time, person);
    }

    private static Message image(Uri uri, long time, Person person) {
        return new Message("Image fallback text", time, person).setData("image/png", uri);
    }

    private void assertTextOnly(Packet packet) {
        assertCaption(packet, SENDER);
        assertNull(packet.jpeg);
        assertEquals(0, precedingReads.get());
    }

    private static void assertCaption(Packet packet, String sender) {
        assertEquals(CAPTION, packet.text);
        assertEquals(sender, packet.sender);
    }

    private void provideImage(Uri uri, int color, AtomicInteger reads) {
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        Bitmap image = bitmap(color);
        try {
            assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, png));
        } finally {
            image.recycle();
        }
        byte[] bytes = png.toByteArray();
        shadowOf(context.getContentResolver()).registerInputStreamSupplier(uri, () -> {
            reads.incrementAndGet();
            return new ByteArrayInputStream(bytes);
        });
    }

    private static Bitmap bitmap(int color) {
        Bitmap bitmap = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(color);
        return bitmap;
    }

    private static void assertColor(int expected, Packet packet) {
        assertNotNull("no decoded preview in packet", packet.jpeg);
        Bitmap bitmap = BitmapFactory.decodeByteArray(packet.jpeg, 0, packet.jpeg.length);
        assertNotNull("preview is not decodable as an image", bitmap);
        try {
            int pixel = bitmap.getPixel(12, 12);
            assertEquals(Color.red(expected), Color.red(pixel), 8);
            assertEquals(Color.green(expected), Color.green(pixel), 8);
            assertEquals(Color.blue(expected), Color.blue(pixel), 8);
        } finally {
            bitmap.recycle();
        }
    }
}
