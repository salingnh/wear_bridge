package vn.nam.wearbridge;

import java.util.UUID;

/** One message as the watch knows it: its packet id, what was last sent for it and its open reply. */
final class MessageSlot {
    static final class Delivery {
        volatile boolean started;
    }

    final String id = UUID.randomUUID().toString();
    long sourceTime;
    SenderId sender;
    volatile long revision;
    Integer fingerprint;
    Delivery delivery;
    String replyToken = "";
    /** The notification whose action the token stands for. */
    SourceItem owner;
    ReplyTarget reply;
    long postTime, replyUntil, replySourceTime;
    SenderId replySender;
    String replyText;
    boolean replyHasPreview;

    MessageSlot(long sourceTime, SenderId sender) {
        this.sourceTime = sourceTime;
        this.sender = sender;
    }

    synchronized long advance() { return ++revision; }

    synchronized boolean startDelivery(long expectedRevision, Delivery attempt) {
        if (revision != expectedRevision) return false;
        attempt.started = true;
        return true;
    }
}
