package vn.nam.wearbridge;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.TaskCompletionSource;
import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.Wearable;
import com.google.android.gms.wearable.WearableListenerService;
import java.util.function.Consumer;
import org.json.JSONException;

public final class PhoneReceiver extends WearableListenerService {
    @Override public void onMessageReceived(MessageEvent message) {
        if (!Packet.REPLY_PATH.equals(message.getPath())) return;
        handleAction(message.getData(), data -> {
            if (data.length == 0) return;
            Wearable.getMessageClient(getApplicationContext()).sendMessage(message.getSourceNodeId(), Packet.PATH, data)
                    .addOnFailureListener(error ->
                            PhoneState.lastWatchAction = "Không gửi được kết quả thao tác về đồng hồ.");
        });
    }

    @Override public Task<byte[]> onRequest(String node, String path, byte[] data) {
        if (!Packet.ACTION_REQUEST_PATH.equals(path)) return super.onRequest(node, path, data);
        TaskCompletionSource<byte[]> response = new TaskCompletionSource<>();
        handleAction(data, response::setResult);
        return response.getTask();
    }

    private void handleAction(byte[] data, Consumer<byte[]> response) {
        final Packet request;
        try {
            request = Packet.decodeActionPacket(data, System.currentTimeMillis());
        } catch (JSONException ignored) {
            reject(response);
            return;
        }
        if (request == null) {
            reject(response);
            return;
        }
        boolean call = Packet.CALL_ACTION.equals(request.kind);
        if (!call && !"reply".equals(request.kind)) {
            reject(response);
            return;
        }
        PhoneState.lastWatchAction = call ? "Đã nhận thao tác cuộc gọi từ đồng hồ."
                : "Đã nhận câu trả lời từ đồng hồ.";
        Consumer<String> result = status -> {
            PhoneState.lastWatchAction = switch (status) {
                case Packet.ACCEPTED -> "Đã gửi thao tác đến ứng dụng gốc.";
                case Packet.UNAVAILABLE -> "Bỏ qua thao tác: thông báo đã đổi hoặc hết hiệu lực.";
                default -> "Không gửi được thao tác đến ứng dụng gốc.";
            };
            String kind = call ? Packet.CALL_RECEIPT : "receipt";
            Packet receipt = new Packet(kind, request.id, "", "", status, System.currentTimeMillis(), null);
            byte[] encoded;
            try {
                encoded = receipt.encode();
            } catch (JSONException ignored) {
                reject(response);
                return;
            }
            response.accept(encoded);
        };
        if (call) BridgeListener.controlCall(request, CallDiagnostics.receive(this, request.text), result);
        else BridgeListener.reply(request, result);
    }

    private static void reject(Consumer<byte[]> response) {
        PhoneState.lastWatchAction = "Yêu cầu từ đồng hồ sai định dạng.";
        response.accept(new byte[0]);
    }
}
