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
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.common.api.CommonStatusCodes;
import com.google.android.gms.wearable.Wearable;
import java.util.concurrent.ConcurrentHashMap;
import org.json.JSONException;

public final class WatchReplyReceiver extends BroadcastReceiver {
    private static final String INPUT = "reply_text";
    private static final String CALL_TIMEOUT = "Hết thời gian chờ phản hồi từ S24.";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ConcurrentHashMap<String, Object> PENDING = new ConcurrentHashMap<>();
    static volatile String lastCallStatus = "Chưa bấm nút cuộc gọi.";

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
                .putExtra("node", node).putExtra("expires", packet.expires())
                .putExtra("rpc", packet.requestResponse);
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE);
    }

    @Override public void onReceive(Context context, Intent intent) {
        String node = intent.getStringExtra("node");
        Uri identity = intent.getData();
        String action = intent.getAction();
        boolean call = Packet.isCallAction(action);
        Bundle results = call ? null : RemoteInput.getResultsFromIntent(intent);
        String text = call ? action : results == null ? "" : Packet.crop(results.getCharSequence(INPUT), 500);
        if (node == null || identity == null || text.isEmpty()) {
            if (call) callTapFailed(context, action, "Thiếu dữ liệu, chưa gửi.");
            return;
        }
        String id = identity.getSchemeSpecificPart();
        String key = node + ":" + id;
        long now = System.currentTimeMillis();
        if (intent.getLongExtra("expires", 0) <= now) {
            if (call) callTapFailed(context, action, "Đã hết hạn trên Watch trước khi gửi.");
            else status(context, key, false, "Thông báo đã hết hạn.");
            return;
        }
        Packet request = new Packet(call ? Packet.CALL_ACTION : "reply", id, "", "", text, now, null);
        final byte[] data;
        try {
            data = request.encode();
        } catch (JSONException e) {
            if (call) callTapFailed(context, action, "Không thể đóng gói yêu cầu.");
            else status(context, key, false, "Không thể đóng gói yêu cầu.");
            return;
        }

        Context app = context.getApplicationContext();
        Object attempt = new Object();
        if (PENDING.putIfAbsent(key, attempt) != null) return;
        status(app, key, call, call ? tapped(action) + "Đang gửi yêu cầu…"
                : "Đang chuyển câu trả lời đến điện thoại…");
        PendingResult async = goAsync();
        if (intent.getBooleanExtra("rpc", false)) {
            requestAction(app, node, key, request, data, attempt, async);
            return;
        }
        Runnable finish = async::finish;
        MAIN.postDelayed(finish, 7_000);
        MAIN.postDelayed(() -> {
            if (PENDING.remove(key, attempt)) {
                status(app, key, call, call ? tapped(action) + CALL_TIMEOUT
                        : "Chưa có xác nhận. Kiểm tra ứng dụng gốc trước khi thử lại.");
            }
        }, 12_000);
        Wearable.getMessageClient(app).sendMessage(node, Packet.REPLY_PATH, data).addOnCompleteListener(task -> {
            if (!task.isSuccessful() && PENDING.remove(key, attempt)) {
                status(app, key, call, call ? tapped(action) + "Lỗi gửi yêu cầu đến S24."
                        : "Chưa chuyển được yêu cầu đến điện thoại.");
            }
            if (MAIN.hasCallbacks(finish)) {
                MAIN.removeCallbacks(finish);
                finish.run();
            }
        });
    }

    private static void requestAction(Context context, String node, String key, Packet request,
            byte[] data, Object attempt, PendingResult async) {
        boolean call = Packet.CALL_ACTION.equals(request.kind);
        Runnable timeout = () -> {
            try {
                if (PENDING.remove(key, attempt)) {
                    status(context, key, call, call ? tapped(request.text) + CALL_TIMEOUT
                            : "Chưa nhận được kết quả từ S24. Kiểm tra ứng dụng gốc trước khi thử lại.");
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
                        String text = receipt == null ? "Không nhận được kết quả hợp lệ từ S24."
                                : receiptText(receipt);
                        if (call && !task.isSuccessful()) {
                            text = task.getException() instanceof ApiException error
                                    && error.getStatusCode() == CommonStatusCodes.TIMEOUT
                                    ? CALL_TIMEOUT : "Lỗi gửi yêu cầu hoặc nhận phản hồi từ S24.";
                        }
                        status(context, key, call, call ? tapped(request.text) + text : text);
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
            PENDING.remove(key);
            boolean call = Packet.CALL_RECEIPT.equals(packet.kind);
            status(context, key, call, receiptText(packet));
        });
    }

    private static String receiptText(Packet packet) {
        if (Packet.CALL_RECEIPT.equals(packet.kind)) {
            return switch (packet.text) {
                case Packet.ACCEPTED -> "S24 phản hồi: đã gửi thao tác, chưa xác nhận kết nối.";
                case Packet.UNAVAILABLE -> "S24 phản hồi: thao tác không còn hợp lệ. Xem lý do trên S24.";
                default -> "S24 phản hồi: thao tác lỗi. Xem lý do trên S24.";
            };
        }
        return switch (packet.text) {
            case Packet.ACCEPTED -> "Điện thoại đã chuyển câu trả lời cho ứng dụng gốc.";
            case Packet.UNAVAILABLE -> "Nguồn đã đổi, bị tắt hoặc thông báo đã hết hiệu lực.";
            default -> "Điện thoại không thực hiện được thao tác.";
        };
    }

    private static String tapped(String action) {
        return Packet.ANSWER.equals(action) ? "Đã bấm Nhận. " : "Đã bấm Từ chối. ";
    }

    static void callTapFailed(Context context, String action, String reason) {
        status(context, "", true, tapped(action) + reason);
    }

    private static void status(Context context, String key, boolean call, String text) {
        if (call) lastCallStatus = text;
        else WatchReceiver.last = text;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (!manager.areNotificationsEnabled()) return;
        WatchReceiver.channels(context);
        Notification notification = new Notification.Builder(context, WatchReceiver.REPLY_STATUS)
                .setSmallIcon(R.drawable.ic_bridge).setContentTitle(call ? "Chẩn đoán cuộc gọi" : "Trả lời nhanh").setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text)).setOnlyAlertOnce(true)
                .setLocalOnly(true).setAutoCancel(true).setTimeoutAfter(30_000).build();
        manager.notify(call ? "call-diagnostic" : "reply:" + key, 2, notification);
    }
}
