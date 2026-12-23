package vn.nam.wearbridge;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** What is known about one notification of a source app while it is posted. */
final class SourceItem {
    /** Packet id of its call. */
    final String id = UUID.randomUUID().toString();
    boolean ringing;
    volatile long callTime;
    Integer callFingerprint;
    CallActions.Control callControl;
    boolean callActionUsed;

    volatile Conversation conversation = new Conversation();
    String conversationKey;
    String title;
    boolean missedCall;
    volatile long messageEpoch;
    /** Managed by {@link ImageQueue}. */
    final Map<MessageSlot, Runnable> pendingPreviews = new HashMap<>();

    long now() { return conversation.now(); }

    synchronized void advanceMessageEpoch() { messageEpoch++; }

    synchronized boolean startMessage(long epoch, MessageSlot slot, long revision, MessageSlot.Delivery delivery) {
        return messageEpoch == epoch && slot.startDelivery(revision, delivery);
    }
}
