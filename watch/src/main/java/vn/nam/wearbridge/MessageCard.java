package vn.nam.wearbridge;

import android.app.Notification;
import android.app.Person;
import android.content.Context;
import android.net.Uri;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Builds the tray card for one source app; entries arrive newest first. */
final class MessageCard {
    static final String PHOTO = "Ảnh";

    static Notification.MessagingStyle style(Context context, List<MessageInbox.Entry> entries, boolean singleThread) {
        Packet latest = entries.get(0).packet();
        Notification.MessagingStyle style = new Notification.MessagingStyle(
                new Person.Builder().setName("Bạn").setKey("self").build());
        boolean group = !singleThread || !latest.direct && !latest.conversation.isEmpty();
        // Wear OS cuts a one-to-one title to a single line and draws no subtext. The group layout
        // wraps the title and labels each run of messages once, which leaves room for the source app.
        style.setConversationTitle(title(entries, singleThread, group)).setGroupConversation(true);
        Map<String, Person> people = new HashMap<>();
        for (int i = Math.min(entries.size(), MessageInbox.CARD_HISTORY) - 1; i >= 0; i--) {
            MessageInbox.Entry entry = entries.get(i);
            Packet packet = entry.packet();
            Person sender = people.computeIfAbsent(personKey(entry), key -> person(key, packet, singleThread, group));
            Uri photo = PreviewProvider.uri(context, entry);
            String text = packet.text.isEmpty() && photo == null ? PHOTO : packet.text;
            var message = new Notification.MessagingStyle.Message(text, packet.time, sender);
            if (photo != null) message.setData("image/jpeg", photo);
            style.addMessage(message);
        }
        return style;
    }

    private static String title(List<MessageInbox.Entry> entries, boolean singleThread, boolean group) {
        Packet latest = entries.get(0).packet();
        String app = latest.app.isEmpty() ? "Tin nhắn" : latest.app;
        if (!singleThread) {
            long threads = entries.stream().map(MessageInbox.Entry::thread).distinct().count();
            return app + " · " + threads + " cuộc trò chuyện";
        }
        return group ? latest.conversation + " · " + app : name(latest);
    }

    private static Person person(String key, Packet packet, boolean singleThread, boolean group) {
        String name = name(packet), shown = name;
        if (!group && !packet.app.isEmpty()) shown = packet.app;
        else if (!singleThread && !packet.conversation.isEmpty()) shown = name + " · " + packet.conversation;
        return new Person.Builder().setKey(key).setName(shown).setIcon(Avatar.icon(packet.avatar, name)).build();
    }

    private static String name(Packet packet) {
        return packet.sender.isEmpty() ? "Không rõ người gửi" : packet.sender;
    }

    /** Same-name people in a group stay apart when the source did not identify them. */
    private static String personKey(MessageInbox.Entry entry) {
        Packet packet = entry.packet();
        String person = !packet.senderIdentity.isEmpty() ? packet.senderIdentity
                : packet.conversation.isEmpty() ? packet.sender : packet.id;
        return entry.thread() + ":" + person + ":" + packet.sender;
    }
}
