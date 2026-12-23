package vn.nam.wearbridge;

import android.app.Notification;
import android.app.Person;
import android.os.Bundle;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.UUID;

/** Turns message notifications into packets for the watch. Runs on the listener's event thread. */
final class MessageRelay {
    private record Message(BridgeListener.Post post, long time, long epoch, String name, String body,
            long sourceTime, SenderId senderId, ReplyTarget reply,
            String conversation, boolean direct, byte[] avatar) {}

    private final BridgeListener listener;
    private final ImageQueue.Reader imageReader;
    private final ImageQueue images = new ImageQueue();
    /** Outlives the source notifications, but never the process. Keys are digests. */
    private final LinkedHashMap<String, Conversation> conversations = new LinkedHashMap<>(40, .75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, Conversation> entry) {
            return size() > 128;
        }
    };

    MessageRelay(BridgeListener listener, ImageQueue.Reader imageReader) {
        this.listener = listener;
        this.imageReader = imageReader;
    }

    void stop() {
        images.stop();
    }

    /** Drops pictures still being read and closes the reply that this notification opened. */
    void invalidate(SourceItem item) {
        item.advanceMessageEpoch();
        images.cancelAll(item);
        MessageSlot latest = item.conversation.latest;
        if (latest != null && latest.owner == item) {
            latest.replyToken = "";
            latest.reply = null;
            latest.delivery = null;
        }
    }

    void handle(SourceItem item, BridgeListener.Post post, String title, String body) {
        Notification notification = post.sbn().getNotification();
        Bundle extras = notification.extras;
        MessageHistory.Newest newest = MessageHistory.newest(extras);
        Notification.MessagingStyle.Message message = newest.message();
        ReplyTarget reply = ReplyTarget.find(notification);
        if (message == null && reply == null && !looksLikeMessage(post.source(), notification)) {
            invalidate(item);
            return;
        }
        if (message != null) {
            Conversation known = conversations.get(Conversation.key(post.sbn(), message));
            if (MessageHistory.isOwn(message, extras, known == null ? item.conversation : known)) {
                afterOwnMessage(item, post, reply);
                return;
            }
        }
        joinConversation(item, post, message, title);
        for (var earlier : MessageHistory.unseenBefore(message, extras, item.conversation)) {
            // A picture outside the messages array belongs to the newest message only.
            forward(item, post, earlier.message(), null, title, "",
                    Preview.source(Bundle.EMPTY, earlier.message(), earlier.preceding()), Preview.NONE);
        }
        forward(item, post, message, reply, title, body, Preview.source(extras, message, newest.preceding()),
                Preview.missing(message, newest.hasOtherImage()));
    }

    private static boolean looksLikeMessage(PhoneState.Source source, Notification notification) {
        Bundle extras = notification.extras;
        return "android.app.Notification$MessagingStyle".equals(extras.getString(Notification.EXTRA_TEMPLATE))
                || Notification.CATEGORY_MESSAGE.equals(notification.category)
                || extras.containsKey(Notification.EXTRA_PICTURE) || extras.containsKey("android.pictureIcon")
                || source == PhoneState.Source.FACEBOOK && (notification.flags & Notification.FLAG_ONGOING_EVENT) == 0;
    }

    /** An own message does not answer for the watch: the last incoming one stays open while its action is the same. */
    private void afterOwnMessage(SourceItem item, BridgeListener.Post post, ReplyTarget reply) {
        MessageSlot slot = item.conversation.latest;
        var incoming = MessageHistory.newestIncoming(post.sbn().getNotification().extras, item.conversation);
        if (slot != null && slot.owner == item && !slot.replyToken.isEmpty() && slot.replySourceTime > 0
                && incoming != null && incoming.getTimestamp() == slot.replySourceTime
                && MessageHistory.senderId(incoming).equals(slot.replySender)
                && reply != null && reply.matches(slot.reply)) {
            slot.postTime = post.sbn().getPostTime();
        } else {
            invalidate(item);
        }
    }

    /** Finds the conversation of this post. Without proof that it is a known one, the post gets its own. */
    private void joinConversation(SourceItem item, BridgeListener.Post post,
            Notification.MessagingStyle.Message message, String title) {
        Notification notification = post.sbn().getNotification();
        String key = Conversation.key(post.sbn(), message);
        // Some sources count unread messages in the title.
        String shared = Packet.crop(notification.extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE), 120);
        String name = SenderId.digest((shared.isEmpty() ? title : shared).replaceFirst("\\s*\\(\\d[^)]*\\)$", ""));
        MessageSlot latest = item.conversation.latest;
        boolean same = latest == null ? key == null : key != null ? key.equals(item.conversationKey)
                : item.conversationKey == null
                        && (name.equals(item.title) || MessageHistory.contains(notification.extras, latest));
        item.title = name;
        // A missed call has its own action, so it must not share a card or a reply with the chat.
        boolean missedCall = message == null && Notification.CATEGORY_MISSED_CALL.equals(notification.category);
        same &= item.missedCall == missedCall;
        item.missedCall = missedCall;
        if (same) return;
        invalidate(item);
        item.conversationKey = key;
        item.conversation = key == null ? new Conversation()
                : conversations.computeIfAbsent(key, unused -> new Conversation());
        MessageSlot known = item.conversation.latest;
        // A message without a time cannot be told apart from an earlier one.
        if (known != null && known.sourceTime == 0) item.conversation.latest = null;
    }

    private void forward(SourceItem item, BridgeListener.Post post, Notification.MessagingStyle.Message source,
            ReplyTarget reply, String title, String body, Preview.Source picture, Preview missing) {
        Notification notification = post.sbn().getNotification();
        Bundle extras = notification.extras;
        long sourceTime = MessageHistory.sourceTime(source);
        SenderId senderId = MessageHistory.senderId(source);
        MessageSlot slot = item.conversation.observe(sourceTime, senderId);
        if (slot == null) return;
        long revision = slot.advance();
        images.cancel(item, slot);
        if (source != null && source.getText() != null) body = Packet.crop(source.getText(), 500);
        Person sender = source == null ? null : source.getSenderPerson();
        String senderName = sender == null ? "" : Packet.crop(sender.getName(), 120);
        if (!senderName.isEmpty()) item.conversation.peer = senderName;
        String name = senderName.isEmpty() ? title : senderName;
        if (name.equalsIgnoreCase(post.source().label)) name = "";
        boolean group = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION);
        String conversation = group ? Packet.crop(extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE), 120) : "";
        boolean direct = source != null && MessageHistory.isDirect(extras);
        Message message = new Message(post, item.now(), item.messageEpoch, name, body, sourceTime, senderId,
                reply, conversation, direct, listener.avatar(notification, sender, source == null || direct));
        if (picture == null) {
            publish(item, slot, revision, message, missing);
            return;
        }
        boolean queued = images.add(item, slot, () -> {
            Preview preview = canUsePicture(item, slot, revision, message) ? read(picture) : null;
            listener.enqueue(() -> {
                if (!isCurrent(item, slot, revision, message)) return;
                images.finished(item, slot);
                if (preview != null && canUsePicture(item, slot, revision, message)) {
                    publish(item, slot, revision, message, preview);
                }
            });
        });
        if (!queued) publish(item, slot, revision, message, Preview.BUSY);
    }

    private boolean isCurrent(SourceItem item, MessageSlot slot, long revision, Message message) {
        return item.messageEpoch == message.epoch() && slot.revision == revision
                && listener.isSession(message.post());
    }

    private boolean canUsePicture(SourceItem item, MessageSlot slot, long revision, Message message) {
        return isCurrent(item, slot, revision, message) && !listener.missedPostsSince(message.post())
                && message.time() + Packet.MESSAGE_TTL > System.currentTimeMillis();
    }

    private Preview read(Preview.Source source) {
        try {
            return imageReader.decode(listener.getApplicationContext(), source);
        } catch (RuntimeException e) {
            return Preview.UNREADABLE;
        }
    }

    private void publish(SourceItem item, MessageSlot slot, long revision, Message message, Preview image) {
        BridgeListener.Post post = message.post();
        if (!listener.allowed(post)) return;
        String body = message.body();
        boolean latest = item.conversation.latest == slot;
        if (latest) {
            PhoneState.lastProbe = post.source().label + " · chữ: " + (body.isEmpty() ? "không thấy" : "có")
                    + " · ảnh: " + image.status + " · trả lời: " + (message.reply() == null ? "không thấy" : "có");
        }
        if (image.imageHint && image.bytes == null) {
            String fallback = "Mở ảnh trên điện thoại.";
            body = body.isEmpty() ? fallback : Packet.crop(body, 480 - fallback.length()) + "\n" + fallback;
        }
        ReplyTarget reply = latest ? message.reply() : null;
        // Skipping the newest message would leave the card on an older one whose reply no longer works.
        if (body.isEmpty() && image.bytes == null && reply != null && message.sourceTime() > 0) {
            body = "Mở tin nhắn trên điện thoại.";
        }
        if (body.isEmpty() && image.bytes == null) {
            slot.replyToken = "";
            return;
        }

        if (!listener.forwarding(post)) {
            slot.fingerprint = null;
            slot.replyToken = "";
            slot.reply = null;
            return;
        }

        int fingerprint = Objects.hash(message.name(), body, Arrays.hashCode(image.bytes),
                reply == null ? null : reply.intent());
        String replyText = reply == null ? null
                : SenderId.digest(message.name().length() + ":" + message.name() + body);
        long postTime = post.sbn().getPostTime();
        boolean sameAction = reply == null ? slot.reply == null : reply.matches(slot.reply);
        boolean unchanged = sameAction && Objects.equals(slot.fingerprint, fingerprint)
                && Objects.equals(slot.replyText, replyText) && slot.replyHasPreview == (image.bytes != null);
        boolean verifiedReply = reply != null && sameAction && !slot.replyToken.isEmpty()
                && message.time() < slot.replyUntil && message.sourceTime() > 0
                && message.sourceTime() == slot.replySourceTime && message.senderId().hasIdentity()
                && message.senderId().equals(slot.replySender) && replyText.equals(slot.replyText)
                && reply.input().getExtras().isEmpty();
        if (unchanged && slot.delivery != null && slot.delivery.started) {
            if (reply == null || slot.postTime == postTime) return;
            if (verifiedReply) {
                slot.postTime = postTime;
                return;
            }
            // The visible card needs a fresh token for this unverified Android repost.
        }

        // A picture added to an already published message can keep its open reply and original expiry.
        boolean keepReply = verifiedReply && (unchanged || (!slot.replyHasPreview && image.bytes != null));
        slot.fingerprint = fingerprint;
        if (reply == null) slot.replyToken = "";
        else if (!keepReply) {
            slot.replyToken = UUID.randomUUID().toString();
            slot.replyUntil = message.time() + Packet.MESSAGE_TTL;
        }
        slot.owner = item;
        slot.postTime = postTime;
        slot.replySourceTime = message.sourceTime();
        slot.replySender = message.senderId();
        slot.reply = reply;
        slot.replyText = replyText;
        slot.replyHasPreview = image.bytes != null;
        MessageSlot.Delivery delivery = new MessageSlot.Delivery();
        slot.delivery = delivery;
        listener.send(new Packet("msg", slot.id, post.source().label, message.name(), body,
                message.time(), image.bytes, slot.replyToken, item.conversation.scope)
                .withConversation(item.conversation.displayIdentity(message.senderId()), message.conversation(), message.direct())
                .withAvatar(message.avatar()).withRequestResponse(),
                () -> listener.forwarding(post)
                        && (image.bytes == null || !listener.missedPostsSince(post))
                        && item.startMessage(message.epoch(), slot, revision, delivery));
    }
}
