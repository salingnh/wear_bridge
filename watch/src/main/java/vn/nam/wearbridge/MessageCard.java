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
    /** Characters that fit in one title line at font scale 1.3. */
    private static final int TITLE_LINE = 14;

    static Notification.MessagingStyle style(Context context, List<MessageInbox.Entry> entries) {
        Packet latest = entries.get(0).packet();
        Notification.MessagingStyle style = new Notification.MessagingStyle(
                new Person.Builder().setName("Bạn").setKey("self").build());
        boolean group = !latest.direct && !latest.conversation.isEmpty();
        String app = latest.app.isEmpty() ? "Tin nhắn" : latest.app;
        // Wear OS cuts a one-to-one title to a single line and draws no subtext. The group layout
        // wraps the title and labels each run of messages once, which leaves room for the source app.
        style.setConversationTitle(title(group ? latest.conversation : name(latest), app)).setGroupConversation(true);
        Map<String, Person> people = new HashMap<>();
        for (int i = Math.min(entries.size(), MessageInbox.CARD_HISTORY) - 1; i >= 0; i--) {
            MessageInbox.Entry entry = entries.get(i);
            Packet packet = entry.packet();
            Person sender = people.computeIfAbsent(personKey(entry), key -> person(key, packet));
            Uri photo = PreviewProvider.uri(context, entry);
            String text = packet.text.isEmpty() && photo == null ? PHOTO : packet.text;
            var message = new Notification.MessagingStyle.Message(text, packet.time, sender);
            if (photo != null) message.setData("image/jpeg", photo);
            style.addMessage(message);
            if (!entry.sent().isEmpty()) style.addMessage(entry.sent(), packet.time, (Person) null);
        }
        return style;
    }

    /** Wear OS cuts a title after two lines, so a long name gives up its last words to keep the app visible. */
    static String title(String name, String app) {
        String shown = name;
        while (!fitsTwoLines(shown + " · " + app)) {
            String kept = shown.endsWith("…") ? shown.substring(0, shown.length() - 1) : shown;
            int cut = kept.lastIndexOf(' ');
            if (cut <= 0) return Packet.crop(kept, TITLE_LINE) + (kept.length() > TITLE_LINE || kept != shown ? "…" : "") + " · " + app;
            shown = kept.substring(0, cut).trim() + "…";
        }
        return shown + " · " + app;
    }

    private static boolean fitsTwoLines(String title) {
        int lines = 1, used = 0;
        for (String word : title.split(" ")) {
            if (word.length() > TITLE_LINE) return false;
            if (used > 0 && used + 1 + word.length() > TITLE_LINE) {
                lines++;
                used = 0;
            }
            used += (used > 0 ? 1 : 0) + word.length();
        }
        return lines <= 2;
    }

    private static Person person(String key, Packet packet) {
        String name = name(packet);
        return new Person.Builder().setKey(key).setName(name).setIcon(Avatar.icon(packet.avatar, name)).build();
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
