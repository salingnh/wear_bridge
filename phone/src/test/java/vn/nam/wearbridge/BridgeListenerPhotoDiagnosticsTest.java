package vn.nam.wearbridge;

import android.app.Notification;
import android.app.Notification.MessagingStyle.Message;
import android.app.Person;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.UserHandle;
import android.service.notification.StatusBarNotification;
import java.io.ByteArrayInputStream;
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
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class BridgeListenerPhotoDiagnosticsTest {
    private static final String SOURCE = "com.zing.zalo";
    private static final Person SENDER = new Person.Builder().setName("Synthetic sender").setKey("fixture").build();
    private static final String CAPTION = "Synthetic caption";
    private static final String FALLBACK = CAPTION + "\nMở ảnh trên điện thoại.";
    private static final Uri IMAGE = Uri.parse("content://wearbridge.diagnostics.fixture/image");
    private final BlockingQueue<Packet> sent = new LinkedBlockingQueue<>();
    private Context context;
    private ServiceController<BridgeListener> controller;
    private BridgeListener listener;
    private long time;

    @Before public void createListener() {
        context = RuntimeEnvironment.getApplication();
        time = System.currentTimeMillis();
        PhoneState.config(context).edit().putBoolean(SOURCE, true).putBoolean("probe_only", false).commit();
        listener = new BridgeListener(Preview::decode, (unused, packet, stillCurrent) -> {
            if (stillCurrent.getAsBoolean()) sent.add(packet);
        });
        controller = ServiceController.of(listener, new Intent()).create();
        listener.onListenerConnected();
    }

    @After public void destroyListener() {
        if (controller != null) controller.destroy();
    }

    @Test public void noTypedAttachmentLeavesDiagnosticAndCaptionAsTextOnly() throws Exception {
        assertTextOnly(post(notification(caption())), "không thấy", CAPTION);
    }

    @Test public void nonmatchingHistoricalImageIsReportedWithoutBeingReadOrSent() throws Exception {
        shadowOf(context.getContentResolver()).registerInputStreamSupplier(IMAGE, () -> {
            fail("an image from another message must not be opened");
            return null;
        });
        Message old = new Message("Synthetic old message", time - 10, SENDER).setData("image/png", IMAGE);
        assertTextOnly(post(notification(old, caption())), "bỏ qua phần ảnh khác", CAPTION);
    }

    @Test public void unsupportedMimeIsReportedWithoutChangingTextOnlyFallback() throws Exception {
        assertTextOnly(post(notification(caption().setData("application/octet-stream", IMAGE))),
                "kiểu ảnh/tệp không hỗ trợ", CAPTION);
    }

    @Test public void unsupportedImageUriSchemeKeepsTheImageFallback() throws Exception {
        Uri unhandled = Uri.parse("fixture-image:synthetic");
        assertTextOnly(post(notification(caption().setData("image/png", unhandled))),
                "kiểu ảnh/tệp không hỗ trợ", FALLBACK);
    }

    @Test public void deniedUriReportsOnlyTheStatusAndKeepsTheImageFallback() throws Exception {
        denyImage();
        assertTextOnly(post(notification(caption().setData("image/png", IMAGE))),
                "URI không có quyền đọc", FALLBACK);
    }

    @Test public void invalidImageDataIsNotReportedAsPermissionDenied() throws Exception {
        shadowOf(context.getContentResolver()).registerInputStreamSupplier(IMAGE,
                () -> new ByteArrayInputStream(new byte[]{1, 2, 3, 4}));
        assertTextOnly(post(notification(caption().setData("image/png", IMAGE))),
                "lỗi đọc/giải mã/kích thước", FALLBACK);
    }

    @Test public void readableBigPictureStillWinsOverUriFailure() throws Exception {
        denyImage();
        Notification notification = notification(caption().setData("image/png", IMAGE));
        Bitmap bitmap = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888);
        try {
            bitmap.eraseColor(Color.GREEN);
            notification.extras.putParcelable(Notification.EXTRA_PICTURE, bitmap);
            Packet packet = post(notification);
            assertNotNull(packet.jpeg);
            assertEquals(CAPTION, packet.text);
            assertDiagnostic("đọc được");
        } finally {
            bitmap.recycle();
        }
    }

    private void denyImage() {
        shadowOf(context.getContentResolver()).registerInputStreamSupplier(IMAGE, () -> {
            throw new SecurityException("synthetic exception containing " + IMAGE);
        });
    }

    private Packet post(Notification notification) throws InterruptedException {
        listener.onNotificationPosted(new StatusBarNotification(SOURCE, SOURCE, 1, null, 10_123, 42, 0,
                notification, UserHandle.getUserHandleForUid(10_123), time));
        Packet packet = sent.poll(8, TimeUnit.SECONDS);
        assertNotNull("no relay packet arrived", packet);
        return packet;
    }

    private static void assertTextOnly(Packet packet, String status, String body) {
        assertNull(packet.jpeg);
        assertEquals(body, packet.text);
        assertDiagnostic(status);
    }

    private static void assertDiagnostic(String status) {
        assertEquals("Zalo · chữ: có · ảnh: " + status + " · trả lời: không thấy", PhoneState.lastProbe);
    }

    private Notification notification(Message... messages) {
        Notification.MessagingStyle style = new Notification.MessagingStyle(
                new Person.Builder().setName("Fixture receiver").build());
        for (Message message : messages) style.addMessage(message);
        return new Notification.Builder(context, "fixture").setCategory(Notification.CATEGORY_MESSAGE)
                .setStyle(style).build();
    }

    private Message caption() {
        return new Message(CAPTION, time, SENDER);
    }
}
