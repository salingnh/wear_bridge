package vn.nam.wearbridge;

import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Icon;
import android.net.Uri;
import com.google.android.gms.wearable.*;
import java.util.LinkedHashMap;
import java.util.List;

public final class WatchReceiver extends WearableListenerService {
    static final String MSG_HIGH = "relay_messages_high_v1";
    static final String MSG = "relay_messages_v1", CALL = "relay_calls_v1";
    static final String REPLY_STATUS = "relay_reply_status";
    static volatile String last = "Chưa nhận sự kiện.";
    // Keep only transient event IDs/timestamps in memory; no bodies or images in this map.
    private static final LinkedHashMap<String, Long> WATERMARK = new LinkedHashMap<String, Long>(40, .75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String,Long> e) { return size() > 160; }
    };
    private record ReplyPosition(long time, PendingIntent action) {}
    private static final LinkedHashMap<String, ReplyPosition> REPLIES = new LinkedHashMap<>(40, .75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, ReplyPosition> entry) {
            return size() > 160;
        }
    };
    static void channels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        NotificationChannel calls = new NotificationChannel(CALL, "Cuộc gọi chuyển tiếp", NotificationManager.IMPORTANCE_HIGH);
        calls.enableVibration(true);
        calls.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        NotificationChannel messages = new NotificationChannel(MSG, "Tin nhắn chuyển tiếp", NotificationManager.IMPORTANCE_DEFAULT);
        messages.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        NotificationChannel replies = new NotificationChannel(REPLY_STATUS, "Trạng thái trả lời",
                NotificationManager.IMPORTANCE_LOW);
        NotificationChannel priority = new NotificationChannel(MSG_HIGH, "Tin nhắn ưu tiên",
                NotificationManager.IMPORTANCE_HIGH);
        priority.enableVibration(true);
        priority.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        nm.createNotificationChannels(List.of(calls, messages, replies, priority));
    }
    @Override public void onMessageReceived(MessageEvent message) {
        if (!Packet.PATH.equals(message.getPath())) return;
        show(this, message.getSourceNodeId(), message.getData());
    }

    static synchronized void show(Context context, String source, byte[] data) {
        try {
            Packet p = Packet.decode(data, System.currentTimeMillis());
            if (p == null) return;
            if ("receipt".equals(p.kind) || Packet.CALL_RECEIPT.equals(p.kind)) {
                WatchReplyReceiver.receipt(context.getApplicationContext(), source, p);
                return;
            }
            if ("reply".equals(p.kind) || Packet.CALL_ACTION.equals(p.kind)) return;
            String id = source + ":" + p.id;
            long older = WATERMARK.getOrDefault(id, 0L);
            if (p.time < older || (p.time == older && !"clear".equals(p.kind))) return;
            WATERMARK.put(id, p.time);
            NotificationManager nm = context.getSystemService(NotificationManager.class);
            if ("clear".equals(p.kind)) {
                nm.cancel(id, 1); last = "Đã nhận trạng thái kết thúc."; return;
            }
            if (!nm.areNotificationsEnabled()) { last = "Đã nhận dữ liệu, chưa được phép hiện thông báo."; return; }
            channels(context);
            if ("msg".equals(p.kind)) {
                MessageInbox.post(context, nm, source, p, replyAction(context, source, p));
                last = p.jpeg == null ? "Đã nhận tin chữ." : "Đã nhận tin kèm ảnh.";
                return;
            }
            String title = p.sender.isEmpty() ? "Cuộc gọi đến" : p.sender;
            String line = p.sender.isEmpty() ? p.app : "Cuộc gọi đến";
            Intent detail = new Intent(context, CallActivity.class).setData(Uri.fromParts("wearbridge", id, null))
                    .putExtra("call_time", p.time);
            PendingIntent open = PendingIntent.getActivity(context, 0, detail,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification hidden = new Notification.Builder(context, CALL).setSmallIcon(R.drawable.ic_bridge)
                    .setContentTitle("Wear Bridge").setContentText("Có cuộc gọi đến").build();
            long remaining = p.expires() - System.currentTimeMillis();
            if (remaining <= 0) return;
            Notification.Builder n = new Notification.Builder(context, CALL).setSmallIcon(R.drawable.ic_bridge)
                    .setContentTitle(title).setContentText(line).setSubText(p.app)
                    .setWhen(p.time).setShowWhen(false).setContentIntent(open)
                    .setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(hidden)
                    .setCategory(Notification.CATEGORY_CALL).setLocalOnly(true)
                    .setOnlyAlertOnce(true).setTimeoutAfter(remaining);
            if (!p.callToken.isEmpty()) {
                PendingIntent answer = WatchReplyReceiver.callAction(context, source, p, Packet.ANSWER);
                PendingIntent decline = WatchReplyReceiver.callAction(context, source, p, Packet.DECLINE);
                n.setColor(0xff92e8cb);
                n.addAction(new Notification.Action.Builder(
                        Icon.createWithResource(context, android.R.drawable.sym_action_call), "Nhận", answer).build());
                n.addAction(new Notification.Action.Builder(
                        Icon.createWithResource(context, android.R.drawable.ic_menu_close_clear_cancel),
                        "Từ chối", decline).build());
            }
            nm.notify(id, 1, n.build());
            last = "Đã nhận cuộc gọi.";
        } catch (IllegalArgumentException | SecurityException ignored) {
            last = "Wear OS từ chối đăng thông báo.";
        } catch (Exception ignored) { last = "Bỏ qua sự kiện không hợp lệ."; }
    }

    static boolean priorityMessages(Context context) {
        return context.getSharedPreferences("watch_notifications", Context.MODE_PRIVATE)
                .getBoolean("priority_messages", false);
    }

    static void setPriorityMessages(Context context, boolean enabled) {
        context.getSharedPreferences("watch_notifications", Context.MODE_PRIVATE).edit()
                .putBoolean("priority_messages", enabled).apply();
    }

    private static Notification.Action replyAction(Context context, String source, Packet packet) {
        if (packet.scope.isEmpty()) {
            return packet.replyToken.isEmpty() ? null : WatchReplyReceiver.action(context, source, packet);
        }
        String scope = source + ":" + packet.scope;
        ReplyPosition previous = REPLIES.get(scope);
        if (previous != null && packet.time < previous.time()) return null;
        Notification.Action next = packet.replyToken.isEmpty() ? null
                : WatchReplyReceiver.action(context, source, packet);
        PendingIntent action = next == null ? null : next.actionIntent;
        // Revoking the old action never re-posts an already dismissed notification.
        if (previous != null && previous.action() != null && !previous.action().equals(action)) {
            previous.action().cancel();
        }
        REPLIES.put(scope, new ReplyPosition(packet.time, action));
        return next;
    }
    static Bitmap decodePreview(byte[] data) {
        return decodePreview(data, 1);
    }

    static Bitmap decodePreview(byte[] data, int sampleSize) {
        if (data == null) return null;
        BitmapFactory.Options options = new BitmapFactory.Options();
        try {
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, options);
            if (options.outWidth <= 0 || options.outHeight <= 0
                    || Math.max(options.outWidth, options.outHeight) > Packet.MAX_PREVIEW_EDGE) return null;
            options.inJustDecodeBounds = false;
            options.inSampleSize = sampleSize;
            return BitmapFactory.decodeByteArray(data, 0, data.length, options);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
