package vn.nam.wearbridge;

import android.app.Notification;
import android.app.Person;
import android.content.Context;
import android.net.Uri;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Builds the tray card for one conversation; entries arrive newest first. */
final class MessageCard {
    static final String PHOTO = "Ảnh";

    static Notification.MessagingStyle style(Context context, List<MessageInbox.Entry> entries) {
        Packet latest = entries.get(0).packet();
        Notification.MessagingStyle style = new Notification.MessagingStyle(
                new Person.Builder().setName("Bạn").setKey("self").build());
        boolean group = !latest.direct && !latest.conversation.isEmpty();
        String app = latest.app.isEmpty() ? "Tin nhắn" : latest.app;
        // Wear OS cuts a one-to-one title to a single line and draws no subtext. The group layout
        // wraps the title and labels each run of messages once, which leaves room for the source app.
        style.setConversationTitle(group ? latest.conversation + " · " + app : name(latest)).setGroupConversation(true);
        Map<String, Person> people = new HashMap<>();
        for (int i = Math.min(entries.size(), MessageInbox.CARD_HISTORY) - 1; i >= 0; i--) {
            MessageInbox.Entry entry = entries.get(i);
            Packet packet = entry.packet();
            Person sender = people.computeIfAbsent(personKey(entry), key -> person(key, packet, group));
            Uri photo = PreviewProvider.uri(context, entry);
            String text = packet.text.isEmpty() && photo == null ? PHOTO : packet.text;
            var message = new Notification.MessagingStyle.Message(text, packet.time, sender);
            if (photo != null) message.setData("image/jpeg", photo);
            style.addMessage(message);
            if (!entry.sent().isEmpty()) style.addMessage(entry.sent(), packet.time, (Person) null);
        }
        return style;
    }

    private static Person person(String key, Packet packet, boolean group) {
        String name = name(packet), shown = !group && !packet.app.isEmpty() ? packet.app : name;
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
