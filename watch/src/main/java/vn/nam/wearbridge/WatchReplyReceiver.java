package vn.nam.wearbridge;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import com.google.android.gms.wearable.Wearable;
import java.util.concurrent.ConcurrentHashMap;
import org.json.JSONException;

public final class WatchReplyReceiver extends BroadcastReceiver {
    private static final String INPUT = "reply_text", CARD = "card";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ConcurrentHashMap<String, Attempt> PENDING = new ConcurrentHashMap<>();

    /** Compared by identity: two attempts can carry the same text. */
    private static final class Attempt {
        final String text;
        Attempt(String text) { this.text = text; }
    }

    static Notification.Action action(Context context, String node, Packet packet) {
        Uri identity = Uri.fromParts("wearbridge", packet.replyToken, null);
        Intent intent = new Intent(context, WatchReplyReceiver.class).setData(identity)
                .putExtra("node", node).putExtra("expires", packet.expires())
                .putExtra("rpc", packet.requestResponse);
        // A retained token keeps the expiry from the first card, including replies already open.
        PendingIntent pending = PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_MUTABLE);
        RemoteInput input = new RemoteInput.Builder(INPUT).setLabel("Nhập câu trả lời")
                .setChoices(new String[]{"Đã nhận", "Cảm ơn!", "Mình trả lời sau nhé"}).build();
        return new Notification.Action.Builder(null, "Trả lời nhanh", pending)
                .addRemoteInput(input).setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY)
                .setAllowGeneratedReplies(false).build();
    }

    static PendingIntent callAction(Context context, String node, Packet packet, String action) {
        Uri identity = Uri.fromParts("wearbridge", packet.callToken, null);
        Intent intent = new Intent(context, WatchReplyReceiver.class).setData(identity).setAction(action)
                .putExtra("node", node).putExtra("expires", packet.ringsUntil())
                .putExtra("rpc", packet.requestResponse).putExtra(CARD, node + ":" + packet.id);
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE);
    }

    @Override public void onReceive(Context context, Intent intent) {
        String node = intent.getStringExtra("node");
        Uri identity = intent.getData();
        String action = intent.getAction();
        boolean call = Packet.isCallAction(action);
        Bundle results = call ? null : RemoteInput.getResultsFromIntent(intent);
        String text = call ? action : results == null ? "" : Packet.crop(results.getCharSequence(INPUT), 500);
        if (node == null || identity == null || text.isEmpty()) return;
        String id = identity.getSchemeSpecificPart();
        String key = node + ":" + id;
        if (call && intent.hasExtra(CARD)) CallBanner.pressed(intent.getStringExtra(CARD));
        long now = System.currentTimeMillis();
        if (intent.getLongExtra("expires", 0) <= now) {
            status(context, key, call, "Thông báo đã hết hạn.");
            return;
        }
        Packet request = new Packet(call ? Packet.CALL_ACTION : "reply", id, "", "", text, now, null);
        final byte[] data;
        try {
            data = request.encode();
        } catch (JSONException e) {
            status(context, key, call, "Không thể đóng gói yêu cầu.");
            return;
        }

        Context app = context.getApplicationContext();
        Attempt attempt = new Attempt(text);
        if (PENDING.putIfAbsent(key, attempt) != null) return;
        status(app, key, call, call ? "Đang chuyển thao tác cuộc gọi…" : "Đang chuyển câu trả lời đến điện thoại…");
        PendingResult async = goAsync();
        if (intent.getBooleanExtra("rpc", false)) {
            requestAction(app, node, key, request, data, attempt, async);
            return;
        }
        Runnable finish = async::finish;
        MAIN.postDelayed(finish, 7_000);
        MAIN.postDelayed(() -> {
            if (PENDING.remove(key, attempt)) {
                finish(app, key, id, call, attempt, "", "Chưa có xác nhận. Kiểm tra ứng dụng gốc trước khi thử lại.");
            }
        }, 12_000);
        Wearable.getMessageClient(app).sendMessage(node, Packet.REPLY_PATH, data).addOnCompleteListener(task -> {
            if (!task.isSuccessful() && PENDING.remove(key, attempt)) {
                finish(app, key, id, call, attempt, "", "Chưa chuyển được yêu cầu đến điện thoại.");
            }
            if (MAIN.hasCallbacks(finish)) {
                MAIN.removeCallbacks(finish);
                finish.run();
            }
        });
    }

    private static void requestAction(Context context, String node, String key, Packet request,
            byte[] data, Attempt attempt, PendingResult async) {
        boolean call = Packet.CALL_ACTION.equals(request.kind);
        Runnable timeout = () -> {
            try {
                if (PENDING.remove(key, attempt)) {
                    finish(context, key, request.id, call, attempt, "",
                            "Chưa nhận được kết quả từ điện thoại. Kiểm tra ứng dụng gốc trước khi thử lại.");
                }
            } finally {
                async.finish();
            }
        };
        MAIN.postDelayed(timeout, 8_000);
        Wearable.getMessageClient(context).sendRequest(node, Packet.ACTION_REQUEST_PATH, data)
                .addOnCompleteListener(MAIN::post, task -> {
                    if (!PENDING.remove(key, attempt)) return;
                    MAIN.removeCallbacks(timeout);
                    try {
                        Packet receipt = task.isSuccessful()
                                ? actionResponse(request, task.getResult(), System.currentTimeMillis()) : null;
                        String text = receipt == null ? "Không nhận được kết quả hợp lệ từ điện thoại."
                                : receiptText(receipt);
                        finish(context, key, request.id, call, attempt, receipt == null ? "" : receipt.text, text);
                    } finally {
                        async.finish();
                    }
                });
    }

    static Packet actionResponse(Packet request, byte[] data, long now) {
        try {
            Packet receipt = Packet.decodeActionPacket(data, now);
            String expected = Packet.CALL_ACTION.equals(request.kind) ? Packet.CALL_RECEIPT : "receipt";
            return receipt != null && expected.equals(receipt.kind) && request.id.equals(receipt.id)
                    ? receipt : null;
        } catch (JSONException ignored) {
            return null;
        }
    }

    static void receipt(Context context, String node, Packet packet) {
        MAIN.post(() -> {
            String key = node + ":" + packet.id;
            Attempt attempt = PENDING.remove(key);
            boolean call = Packet.CALL_RECEIPT.equals(packet.kind);
            if (attempt == null) status(context, key, call, receiptText(packet));
            else finish(context, key, packet.id, call, attempt, packet.text, receiptText(packet));
        });
    }

    /** The card itself shows an accepted reply, so a second notification would only repeat it. */
    private static void finish(Context context, String key, String id, boolean call, Attempt attempt, String result,
            String text) {
        String node = key.substring(0, key.length() - id.length() - 1);
        boolean onCard = !call && MessageInbox.settle(context, node, id, attempt.text, result);
        if (!onCard || !Packet.ACCEPTED.equals(result)) {
            status(context, key, call, text);
            return;
        }
        WatchReceiver.last = text;
        context.getSystemService(NotificationManager.class).cancel("reply:" + key, 2);
    }

    private static String receiptText(Packet packet) {
        return switch (packet.text) {
            case Packet.ACCEPTED -> Packet.CALL_RECEIPT.equals(packet.kind)
                    ? "Điện thoại đã chuyển thao tác cho ứng dụng gọi."
                    : "Điện thoại đã chuyển câu trả lời cho ứng dụng gốc.";
            case Packet.UNAVAILABLE -> "Nguồn đã đổi, bị tắt hoặc thông báo đã hết hiệu lực.";
            default -> "Điện thoại không thực hiện được thao tác.";
        };
    }

    private static void status(Context context, String key, boolean call, String text) {
        WatchReceiver.last = text;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (!manager.areNotificationsEnabled()) return;
        WatchReceiver.channels(context);
        Notification notification = new Notification.Builder(context, WatchReceiver.REPLY_STATUS)
                .setSmallIcon(R.drawable.ic_bridge).setContentTitle(call ? "Thao tác cuộc gọi" : "Trả lời nhanh").setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text)).setOnlyAlertOnce(true)
                .setLocalOnly(true).setAutoCancel(true).setTimeoutAfter(30_000).build();
        manager.notify("reply:" + key, 2, notification);
    }
}
