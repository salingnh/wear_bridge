package vn.nam.wearbridge;

import android.app.Notification;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** One chat. The watch only sees random ids; what identifies it on the phone is kept as digests. */
final class Conversation {
    private static final class SentReply {
        final String text;
        final long time = System.currentTimeMillis();
        long sourceTime;

        SentReply(String text) { this.text = text; }
    }

    final String scope = UUID.randomUUID().toString();
    volatile MessageSlot latest;
    /** Name on the last incoming message. */
    String peer;
    private long lastTime;
    private final Map<SenderId, String> displayIdentities = new LinkedHashMap<>();
    private final List<SenderId> previousSenders = new ArrayList<>();
    private final List<SentReply> sentReplies = new ArrayList<>();

    /** Returns null when nothing proves which chat a message belongs to. */
    static String key(StatusBarNotification sbn, Notification.MessagingStyle.Message message) {
        if (message == null) return null;
        Notification notification = sbn.getNotification();
        SenderId peer = MessageHistory.senderId(message);
        boolean knownPeer = MessageHistory.isDirect(notification.extras) && peer.hasIdentity();
        String shortcut = notification.getShortcutId();
        boolean hasShortcut = shortcut != null && !shortcut.isBlank();
        if (!hasShortcut && !knownPeer) return null;
        // The same person can also have a second chat, such as a secret one, so a peer needs the notification key too.
        return SenderId.digest(sbn.getUser().hashCode() + "\n" + sbn.getPackageName() + "\n"
                + (hasShortcut ? "shortcut\n" + shortcut : "key\n" + sbn.getKey())
                + (knownPeer ? "\n" + peer.key() + "\n" + peer.uri() : ""));
    }

    void sent(String text) {
        sentReplies.add(new SentReply(SenderId.digest(text)));
        if (sentReplies.size() > 8) sentReplies.remove(0);
    }

    /** Each reply from the watch accounts for one message, however often the source repeats it. */
    boolean isSentReply(Notification.MessagingStyle.Message message) {
        String text = SenderId.digest(Packet.crop(message.getText(), 500));
        long time = message.getTimestamp();
        for (SentReply reply : sentReplies) {
            if (reply.text.equals(text) && reply.sourceTime == time) return true;
        }
        for (SentReply reply : sentReplies) {
            // Sources may round the time down to a second.
            if (reply.sourceTime == 0 && reply.text.equals(text) && time >= reply.time - 1_000
                    && time <= reply.time + 60_000) {
                reply.sourceTime = time;
                return true;
            }
        }
        return false;
    }

    /** The current time, but always later than the last packet of this chat. */
    long now() { return lastTime = Math.max(System.currentTimeMillis(), lastTime + 1); }

    String displayIdentity(SenderId sender) {
        if (!sender.hasIdentity()) return "";
        String identity = displayIdentities.computeIfAbsent(sender, unused -> UUID.randomUUID().toString());
        if (displayIdentities.size() > 32) displayIdentities.remove(displayIdentities.keySet().iterator().next());
        return identity;
    }

    /** Finds or opens the slot of a message. Returns null for one that is older or cannot be told apart. */
    MessageSlot observe(long time, SenderId sender) {
        if (latest == null) return latest = new MessageSlot(time, sender);
        if (time == 0) return previousSenders.isEmpty() ? latest : null;
        if (latest.sourceTime == 0) {
            latest.sourceTime = time;
            latest.sender = sender;
            return latest;
        }
        if (time < latest.sourceTime) return null;
        if (time > latest.sourceTime) {
            previousSenders.clear();
            return latest = new MessageSlot(time, sender);
        }
        for (SenderId previous : previousSenders) {
            // With multiple proven senders at the same time, an ambiguous replay must stay out.
            if (!sender.distinctFrom(previous)) return null;
        }
        if (!sender.distinctFrom(latest.sender)) {
            if (!latest.sender.hasIdentity()) latest.sender = sender;
            return latest;
        }
        if (previousSenders.size() >= 16) return null;
        previousSenders.add(latest.sender);
        return latest = new MessageSlot(time, sender);
    }
}
