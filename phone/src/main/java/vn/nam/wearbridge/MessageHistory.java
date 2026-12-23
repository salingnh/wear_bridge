package vn.nam.wearbridge;

import android.app.Notification;
import android.app.Person;
import android.os.Bundle;
import android.os.Parcelable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Reads the messages that a MessagingStyle notification carries. */
final class MessageHistory {
    private static final int MAX_UNSEEN = 7;

    /** The newest message, the one listed right before it, and whether any other message holds a picture. */
    record Newest(Notification.MessagingStyle.Message message, Notification.MessagingStyle.Message preceding,
            boolean hasOtherImage) {}

    record Unseen(Notification.MessagingStyle.Message message, Notification.MessagingStyle.Message preceding) {}

    private static List<Notification.MessagingStyle.Message> messages(Bundle extras) {
        Parcelable[] history = extras.getParcelableArray(Notification.EXTRA_MESSAGES);
        return history == null ? List.of() : Notification.MessagingStyle.Message.getMessagesFromBundleArray(history);
    }

    private static int listed(Bundle extras) {
        Parcelable[] history = extras.getParcelableArray(Notification.EXTRA_MESSAGES);
        return history == null ? 0 : history.length;
    }

    /** The source says this is a chat with one person. */
    static boolean isDirect(Bundle extras) {
        return extras.containsKey(Notification.EXTRA_IS_GROUP_CONVERSATION)
                && !extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION);
    }

    static long sourceTime(Notification.MessagingStyle.Message message) {
        return message == null ? 0 : Math.max(0, message.getTimestamp());
    }

    static SenderId senderId(Notification.MessagingStyle.Message message) {
        return SenderId.from(message == null ? null : message.getSenderPerson());
    }

    static Newest newest(Bundle extras) {
        Notification.MessagingStyle.Message newest = null;
        Notification.MessagingStyle.Message preceding = null;
        Notification.MessagingStyle.Message previous = null;
        boolean hasOtherImage = false;
        var messages = messages(extras);
        for (var message : messages) {
            if (newest == null || message.getTimestamp() >= newest.getTimestamp()) {
                hasOtherImage |= Preview.imageUri(newest) != null;
                newest = message;
                preceding = previous;
            } else {
                hasOtherImage |= Preview.imageUri(message) != null;
            }
            previous = message;
        }
        // Parsing can skip invalid entries, so adjacency is reliable only if every part parsed.
        return new Newest(newest, messages.size() == listed(extras) ? preceding : null, hasOtherImage);
    }

    static Notification.MessagingStyle.Message newestIncoming(Bundle extras, Conversation known) {
        Notification.MessagingStyle.Message newest = null;
        for (var message : messages(extras)) {
            if ((newest == null || message.getTimestamp() >= newest.getTimestamp()) && !isOwn(message, extras, known)) {
                newest = message;
            }
        }
        return newest;
    }

    /** One post can carry several new messages, such as a photo followed by its text. */
    static List<Unseen> unseenBefore(Notification.MessagingStyle.Message newest, Bundle extras, Conversation known) {
        if (newest == null || listed(extras) < 2) return List.of();
        MessageSlot latest = known.latest;
        long after = latest == null ? System.currentTimeMillis() - Packet.MESSAGE_TTL : latest.sourceTime;
        if (after <= 0) return List.of();
        List<Unseen> unseen = new ArrayList<>();
        Notification.MessagingStyle.Message previous = null;
        for (var message : messages(extras)) {
            // An equal timestamp can be the photo half of the newest message, which is handled with its caption.
            if (message.getTimestamp() > after
                    && message.getTimestamp() < newest.getTimestamp()
                    && !isOwn(message, extras, known)) unseen.add(new Unseen(message, previous));
            previous = message;
        }
        unseen.sort(Comparator.comparingLong(entry -> entry.message().getTimestamp()));
        return unseen.subList(Math.max(0, unseen.size() - MAX_UNSEEN), unseen.size());
    }

    static boolean contains(Bundle extras, MessageSlot known) {
        if (known.sourceTime == 0 || !known.sender.hasIdentity()) return false;
        for (var message : messages(extras)) {
            if (message.getTimestamp() == known.sourceTime && known.sender.equals(senderId(message))) return true;
        }
        return false;
    }

    /**
     * MessagingStyle marks the local user with no sender, but sources also repeat a sent reply under the user's own
     * Person. WhatsApp gives neither side a key or URI, so then only names are left. A name counts only if the chat
     * partner has another one, because a contact can share the user's name.
     */
    static boolean isOwn(Notification.MessagingStyle.Message message, Bundle extras, Conversation known) {
        Person sender = message.getSenderPerson();
        if (sender == null) return true;
        Person self = extras.get(Notification.EXTRA_MESSAGING_PERSON) instanceof Person user ? user : null;
        SenderId id = SenderId.from(sender), own = SenderId.from(self);
        if (id.key() != null && own.key() != null || id.uri() != null && own.uri() != null) return !id.distinctFrom(own);
        String name = Packet.crop(sender.getName(), 120);
        String ownName = Packet.crop(self != null && self.getName() != null ? self.getName()
                : extras.getCharSequence(Notification.EXTRA_SELF_DISPLAY_NAME), 120);
        if (name.isEmpty()) return false;
        boolean named = name.equals(ownName);
        boolean otherName = known.peer != null ? !name.equals(known.peer) : hasOtherName(extras, name);
        if (named && otherName) return true;
        return (named || isDirect(extras) && otherName && !id.hasIdentity()) && known.isSentReply(message);
    }

    private static boolean hasOtherName(Bundle extras, String name) {
        for (var message : messages(extras)) {
            Person sender = message.getSenderPerson();
            if (sender != null && !name.equals(Packet.crop(sender.getName(), 120))) return true;
        }
        return false;
    }
}
