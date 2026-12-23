package vn.nam.wearbridge;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.net.Uri;
import java.io.FileNotFoundException;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class MessageCardTest {
    private final String node = UUID.randomUUID().toString();
    private final String app = "App-" + node.substring(0, 8);
    private final String thread = UUID.randomUUID().toString();
    private final String lan = UUID.randomUUID().toString();
    private final long time = System.currentTimeMillis() - 100;
    private Context context;
    private NotificationManager manager;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        manager = context.getSystemService(NotificationManager.class);
        shadowOf(manager).setNotificationsEnabled(true);
    }

    @Test public void groupCardNamesTheConversationAndAppOnceAndOrdersOldestFirst() throws Exception {
        post("a", "Lan", "Một", 0, null, thread, lan, "Nhóm thử", false);
        post("b", "Lan", "Hai", 1, null, thread, lan, "Nhóm thử", false);
        post("c", "Quỳnh", "Ba", 2, null, thread, UUID.randomUUID().toString(), "Nhóm thử", false);
        assertEquals("Nhóm thử · " + app, title());
        assertEquals(List.of("Một", "Hai", "Ba"), texts());
        var messages = messages();
        // The system prints a name only where the person changes.
        assertEquals(messages.get(0).getSenderPerson(), messages.get(1).getSenderPerson());
        assertNotEquals(messages.get(1).getSenderPerson().getKey(), messages.get(2).getSenderPerson().getKey());
        assertEquals("Lan", messages.get(0).getSenderPerson().getName().toString());
        assertNotNull(messages.get(0).getSenderPerson().getIcon());
        assertNull(card().extras.getCharSequence(Notification.EXTRA_SUB_TEXT));
    }

    @Test public void unidentifiedPeopleWithTheSameGroupNameAreNotMerged() throws Exception {
        post("a", "Lan", "Một", 0, null, thread, "", "Nhóm thử", false);
        post("b", "Lan", "Hai", 1, null, thread, "", "Nhóm thử", false);
        assertNotEquals(messages().get(0).getSenderPerson().getKey(), messages().get(1).getSenderPerson().getKey());
    }

    @Test public void directCardNamesThePersonOnMessagesAndTheAppOnlyInTheTitle() throws Exception {
        String longName = "Nguyễn Hoàng Phương Uyên Trần Thị Thanh";
        post("a", longName, "Chào", 0, null, thread, lan, "", true);
        post("b", longName, "Đi nhé", 1, null, thread, lan, "", true);
        assertEquals("Nguyễn Hoàng… · " + app, title());
        assertEquals(1, messages().stream().map(m -> m.getSenderPerson()).distinct().count());
        assertEquals(longName, messages().get(0).getSenderPerson().getName().toString());
    }

    @Test public void titleKeepsTheAppVisibleAndShortensOnlyLongNames() {
        assertEquals("Minh Anh · Messenger", MessageCard.title("Minh Anh", "Messenger"));
        assertEquals("Nguyễn Minh Anh · WhatsApp", MessageCard.title("Nguyễn Minh Anh", "WhatsApp"));
        assertEquals("Nguyễn Hoàng… · WhatsApp", MessageCard.title("Nguyễn Hoàng Phương Uyên Trần Thị Thanh", "WhatsApp"));
        assertEquals("Lan · WhatsApp Business", MessageCard.title("Lan", "WhatsApp Business"));
        assertEquals("🌸".repeat(7) + "… · Zalo", MessageCard.title("🌸".repeat(20), "Zalo"));
    }

    @Test public void samePhotoSentTwiceIsShownTwiceWithItsCaption() throws Exception {
        byte[] jpeg = DemoImage.jpeg();
        post("a", "Lan", "", 0, jpeg, thread, lan, "", true);
        post("b", "Lan", "Chú thích", 1, jpeg, thread, lan, "", true);
        var messages = messages();
        assertEquals(2, messages.size());
        assertNotEquals(messages.get(0).getDataUri(), messages.get(1).getDataUri());
        assertEquals("image/jpeg", messages.get(0).getDataMimeType());
        assertEquals(List.of("", "Chú thích"), texts());
    }

    @Test public void photoLinkStopsWorkingWhenTheMessageExpiresOrIsUnknown() throws Exception {
        post("a", "Lan", "", 0, DemoImage.jpeg(), thread, lan, "", true);
        assertNotNull(MessageInbox.photo(node, "a", time));
        assertNull(MessageInbox.photo(node, "a", time + Packet.MESSAGE_TTL));
        var provider = Robolectric.setupContentProvider(PreviewProvider.class);
        Uri known = messages().get(0).getDataUri();
        assertThrows(FileNotFoundException.class, () -> provider.openFile(
                known.buildUpon().path(null).appendPath(node).appendPath("other").build(), "r"));
        assertThrows(FileNotFoundException.class, () -> provider.openFile(known, "rw"));
    }

    @Test public void initialUsesTheVietnameseGivenNameAndSurvivesOddNames() {
        assertEquals("A", Avatar.initial("Nguyễn Minh Anh"));
        assertEquals("Đ", Avatar.initial("đạt"));
        assertEquals("L", Avatar.initial("Lan 🌸"));
        assertEquals("?", Avatar.initial("  "));
        assertEquals("?", Avatar.initial("🌸"));
    }

    @Test public void newCallChannelKeepsWhatTheUserChoseOnTheOldOne() {
        manager.createNotificationChannel(new NotificationChannel("relay_calls_v1", "Cũ",
                NotificationManager.IMPORTANCE_LOW));
        WatchReceiver.channels(context);
        assertNull(manager.getNotificationChannel("relay_calls_v1"));
        assertEquals(NotificationManager.IMPORTANCE_LOW,
                manager.getNotificationChannel(WatchReceiver.CALL).getImportance());
    }

    @Test public void freshInstallGetsAHighPriorityVibratingCallChannel() {
        WatchReceiver.channels(context);
        assertEquals(NotificationManager.IMPORTANCE_HIGH,
                manager.getNotificationChannel(WatchReceiver.CALL).getImportance());
        assertTrue(manager.getNotificationChannel(WatchReceiver.CALL).shouldVibrate());
    }

    private void post(String id, String sender, String text, long offset, byte[] jpeg, String scope, String person,
            String conversation, boolean direct) throws Exception {
        Packet packet = new Packet("msg", id, app, sender, text, time + offset, jpeg, UUID.randomUUID().toString(), scope)
                .withConversation(person, conversation, direct);
        WatchReceiver.show(context, node, packet.encode());
    }

    private Notification card() {
        return Arrays.stream(manager.getActiveNotifications())
                .filter(entry -> MessageInbox.tag(node + ":" + thread).equals(entry.getTag())).findFirst().orElseThrow().getNotification();
    }

    private String title() {
        return card().extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE).toString();
    }

    private List<Notification.MessagingStyle.Message> messages() {
        return Notification.MessagingStyle.Message.getMessagesFromBundleArray(
                card().extras.getParcelableArray(Notification.EXTRA_MESSAGES));
    }

    private List<String> texts() {
        return messages().stream().map(message -> message.getText().toString()).collect(Collectors.toList());
    }
}
