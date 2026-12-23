package vn.nam.wearbridge;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Intent;
import android.service.notification.StatusBarNotification;
import java.util.LinkedHashMap;

/** Carries out replies and call buttons from the watch, at most once each. Runs on the listener's event thread. */
final class WatchActions {
    private record AcceptedReply(String text, long until) {}

    private final BridgeListener listener;
    private final LinkedHashMap<String, AcceptedReply> acceptedReplies = new LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, AcceptedReply> entry) {
            return size() > 128;
        }
    };

    WatchActions(BridgeListener listener) {
        this.listener = listener;
    }

    String reply(Packet request) {
        long now = System.currentTimeMillis();
        AcceptedReply accepted = acceptedReplies.get(request.id);
        if (accepted != null && accepted.until() > now) {
            // A retry of the same text was already sent. Other text was not, so it must not be reported as sent.
            return accepted.text().equals(SenderId.digest(request.text)) ? Packet.ACCEPTED : Packet.UNAVAILABLE;
        }
        if (!listener.isConnected() || request.expires() <= now) return Packet.UNAVAILABLE;
        try {
            for (StatusBarNotification sbn : listener.getActiveNotifications()) {
                SourceItem item = listener.item(sbn);
                MessageSlot slot = item == null ? null : item.conversation.latest;
                if (slot == null || slot.owner != item || !request.id.equals(slot.replyToken)
                        || slot.postTime != sbn.getPostTime() || slot.replyUntil <= now
                        || !listener.forwarding(sbn)) continue;
                Notification active = sbn.getNotification();
                if (active == null || active.extras == null) continue;
                // The owner may have written since; the reply still belongs to the last incoming message.
                var incoming = MessageHistory.newestIncoming(active.extras, item.conversation);
                if (slot.replySourceTime != MessageHistory.sourceTime(incoming)
                        || !slot.replySender.equals(MessageHistory.senderId(incoming))) continue;
                ReplyTarget reply = ReplyTarget.find(active);
                if (reply == null || !reply.matches(slot.reply)) return Packet.UNAVAILABLE;
                Intent answer = reply.filledWith(request.text);
                if (!listener.isConnected() || !listener.forwarding(sbn)) return Packet.UNAVAILABLE;
                reply.intent().send(listener, 0, answer);
                acceptedReplies.put(request.id, new AcceptedReply(SenderId.digest(request.text), slot.replyUntil));
                item.conversation.sent(request.text);
                return Packet.ACCEPTED;
            }
            return Packet.UNAVAILABLE;
        } catch (PendingIntent.CanceledException | RuntimeException e) {
            return Packet.FAILED;
        }
    }

    String controlCall(Packet request) {
        long now = System.currentTimeMillis();
        if (!listener.isConnected()) return unavailableCall("Truy cập thông báo đã ngắt.");
        if (request.expires() <= now) return unavailableCall("Yêu cầu từ Watch8 đã hết hạn.");
        if (!Packet.isCallAction(request.text)) return unavailableCall("Nút gọi không hợp lệ.");
        try {
            for (StatusBarNotification sbn : listener.getActiveNotifications()) {
                SourceItem item = listener.item(sbn);
                CallActions.Control control = item == null ? null : item.callControl;
                if (control == null || !control.token().equals(request.id)) continue;
                if (!item.ringing || item.callActionUsed) {
                    return unavailableCall("Cuộc gọi đã đổi trạng thái hoặc đã có thao tác.");
                }
                if (item.callTime + Packet.RING_TTL <= now) {
                    return unavailableCall("Thẻ gọi trên Watch8 đã hết hạn.");
                }
                CallActions actions = CallActions.from(sbn);
                if (!listener.isConnected() || !listener.forwarding(sbn)) {
                    return unavailableCall("Nguồn gọi hoặc truy cập thông báo đã tắt.");
                }
                if (!control.matches(sbn.getPostTime(), actions)) {
                    return unavailableCall("Thông báo đang reo hoặc nút nguồn không còn khớp.");
                }
                // A tap authorizes at most one source action, even if its outcome cannot be confirmed.
                item.callActionUsed = true;
                item.callControl = null;
                actions.send(listener, Packet.ANSWER.equals(request.text));
                PhoneState.lastCallCheck = "Nút gọi Watch8: đã chuyển đến ứng dụng gốc.";
                return Packet.ACCEPTED;
            }
            return unavailableCall("Không còn thông báo đang reo khớp với thẻ Watch8.");
        } catch (PendingIntent.CanceledException | RuntimeException e) {
            PhoneState.lastCallCheck = "Nút gọi Watch8: không chuyển được thao tác đến ứng dụng gốc.";
            return Packet.FAILED;
        }
    }

    static String unavailableCall(String reason) {
        PhoneState.lastCallCheck = "Nút gọi Watch8: " + reason;
        return Packet.UNAVAILABLE;
    }
}
