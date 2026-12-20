package vn.nam.wearbridge;

import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.Wearable;
import com.google.android.gms.wearable.WearableListenerService;
import org.json.JSONException;

public final class PhoneReceiver extends WearableListenerService {
    @Override public void onMessageReceived(MessageEvent message) {
        if (!Packet.REPLY_PATH.equals(message.getPath())) return;
        try {
            Packet request = Packet.decode(message.getData(), System.currentTimeMillis());
            if (request == null || !"reply".equals(request.kind)) return;
            String node = message.getSourceNodeId();
            BridgeListener.reply(request, status -> {
                Packet receipt = new Packet("receipt", request.id, "", "", status, System.currentTimeMillis(), null);
                try {
                    Wearable.getMessageClient(getApplicationContext()).sendMessage(node, Packet.PATH, receipt.encode());
                } catch (JSONException ignored) {
                    PhoneState.lastRoute = "Không thể đóng gói trạng thái trả lời.";
                }
            });
        } catch (JSONException ignored) {
            PhoneState.lastRoute = "Đã bỏ qua yêu cầu trả lời không hợp lệ.";
        }
    }
}
