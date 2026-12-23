package vn.nam.wearbridge;

import android.app.*;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.TaskCompletionSource;
import com.google.android.gms.wearable.*;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;

public final class WatchReceiver extends WearableListenerService {
    static final String MSG = "relay_messages_v1", MSG_HIGH = "relay_messages_high_v1", CALL = "relay_calls_v2";
    private static final String CALL_V1 = "relay_calls_v1";
    private static final long[] RING = {0, 700, 400, 700, 400, 700};
    static final String REPLY_STATUS = "relay_reply_status";
    static volatile String last = "Chưa nhận sự kiện.";
    /** Time of the newest packet per card, so a late one cannot replace it. */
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
        // A channel's vibration is fixed once created, so the longer pattern needs a new channel.
        NotificationChannel previous = nm.getNotificationChannel(CALL_V1);
        NotificationChannel calls = new NotificationChannel(CALL, "Cuộc gọi chuyển tiếp",
                previous == null ? NotificationManager.IMPORTANCE_HIGH : previous.getImportance());
        calls.setVibrationPattern(RING);
        if (previous != null) {
            calls.enableVibration(previous.shouldVibrate());
            calls.setSound(previous.getSound(), previous.getAudioAttributes());
        }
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
        if (previous != null) nm.deleteNotificationChannel(CALL_V1);
    }
    /** The phone's choice of how the name looks. It also arrives here after the watch was away. */
    @Override public void onDataChanged(DataEventBuffer events) {
        for (DataEvent event : events) if (event.getType() == DataEvent.TYPE_CHANGED) keepStyle(this, event.getDataItem());
    }

    static void keepStyle(Context context, DataItem item) {
        String node = item.getUri().getHost();
        if (node == null || node.isEmpty() || !CapStyle.PATH.equals(item.getUri().getPath())) return;
        CapStyle.decode(item.getData()).save(settings(context));
    }

    /** Reads the choice again, in case it came before this version of the app. A call never waits for it. */
    static void refreshStyle(Context context) {
        Context app = context.getApplicationContext();
        Wearable.getDataClient(app).getDataItems(new Uri.Builder().scheme(PutDataRequest.WEAR_URI_SCHEME).path(CapStyle.PATH).build())
                .addOnSuccessListener(items -> {
                    for (DataItem item : items) keepStyle(app, item);
                    items.release();
                });
    }

    @Override public Task<byte[]> onRequest(String node, String path, byte[] data) {
        if (!CapStyle.TRY_PATH.equals(path)) return super.onRequest(node, path, data);
        TaskCompletionSource<byte[]> answer = new TaskCompletionSource<>();
        Context app = getApplicationContext();
        new Handler(Looper.getMainLooper()).post(() ->
                answer.setResult(CallBanner.tryOut(app, CapStyle.decode(data)).getBytes(StandardCharsets.UTF_8)));
        return answer.getTask();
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
                nm.cancel(id, CallCard.CARD_ID); CallBanner.hide(id); last = "Đã nhận trạng thái kết thúc."; return;
            }
            if ("call".equals(p.kind)) CallBanner.endTryOut();
            if (!nm.areNotificationsEnabled()) { last = "Đã nhận dữ liệu, chưa được phép hiện thông báo."; return; }
            channels(context);
            if ("msg".equals(p.kind)) {
                MessageInbox.post(context, nm, source, p, replyAction(context, source, p));
                last = p.jpeg == null ? "Đã nhận tin chữ." : "Đã nhận tin kèm ảnh.";
                return;
            }
            long remaining = p.ringsUntil() - System.currentTimeMillis();
            if (remaining <= 0) return;
            CallCard.post(context, nm, id, source, p, remaining);
            CallBanner.show(context, id, p);
            last = "Đã nhận cuộc gọi.";
            refreshStyle(context);
        } catch (IllegalArgumentException | SecurityException ignored) {
            last = "Wear OS từ chối đăng thông báo.";
        } catch (Exception ignored) { last = "Bỏ qua sự kiện không hợp lệ."; }
    }

    static boolean priorityMessages(Context context) {
        return settings(context).getBoolean("priority_messages", false);
    }

    static void setPriorityMessages(Context context, boolean enabled) {
        settings(context).edit().putBoolean("priority_messages", enabled).apply();
    }

    static SharedPreferences settings(Context context) {
        return context.getSharedPreferences("watch_notifications", Context.MODE_PRIVATE);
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
