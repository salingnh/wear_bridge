package vn.nam.wearbridge;

import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.Wearable;
import com.google.android.gms.wearable.WearableListenerService;
import java.util.function.Consumer;
import org.json.JSONException;

public final class PhoneReceiver extends WearableListenerService {
    @Override public void onMessageReceived(MessageEvent message) {
        if (!Packet.REPLY_PATH.equals(message.getPath())) return;
        try {
            Packet request = Packet.decode(message.getData(), System.currentTimeMillis());
            if (request == null) return;
            boolean call = Packet.CALL_ACTION.equals(request.kind);
            if (!call && !"reply".equals(request.kind)) return;
            String node = message.getSourceNodeId();
            Consumer<String> result = status -> {
                String kind = call ? Packet.CALL_RECEIPT : "receipt";
                Packet receipt = new Packet(kind, request.id, "", "", status, System.currentTimeMillis(), null);
                try {
                    Wearable.getMessageClient(getApplicationContext()).sendMessage(node, Packet.PATH, receipt.encode());
                } catch (JSONException ignored) {
                    PhoneState.lastRoute = "Không thể đóng gói kết quả thao tác.";
                }
            };
            if (call) BridgeListener.controlCall(request, result);
            else BridgeListener.reply(request, result);
        } catch (JSONException ignored) {
            PhoneState.lastRoute = "Đã bỏ qua yêu cầu trả lời không hợp lệ.";
        }
    }
}
