package vn.nam.wearbridge;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

/** Everything used to find a fault: what was last read, sent and received, and test data in debug builds. */
public final class TestActivity extends Activity {
    private TextView status;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout box = Ui.column(this, 22);
        Ui.text(this, box, "Kiểm tra và chẩn đoán", 24);
        status = Ui.text(this, box, "", 15);
        Ui.button(this, box, "Làm mới trạng thái", this::refresh);
        Ui.button(this, box, "Kiểm tra đồng hồ ở gần", () -> PhoneState.nodes(this, nodes -> {
            long count = nodes.stream().filter(node -> node.isNearby()).count();
            PhoneState.lastRoute = "Số đồng hồ gần có app: " + count + ". Cần đúng 1 để gửi.";
            refresh();
        }, () -> {
            PhoneState.lastRoute = "Không có kết nối Data Layer.";
            refresh();
        }));
        Switch probe = new Switch(this);
        probe.setText("Chỉ chẩn đoán, không chuyển tin thật");
        probe.setChecked(PhoneState.probeOnly(this));
        probe.setOnCheckedChangeListener((button, checked) -> PhoneState.setProbeOnly(this, checked));
        box.addView(probe);
        NotificationFixture.addControls(this, box);
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        boolean allowed = getSystemService(NotificationManager.class)
                .isNotificationListenerAccessGranted(new ComponentName(this, BridgeListener.class));
        status.setText("Quyền đọc: " + (allowed ? "đã bật" : "chưa bật") + "\n"
                + PhoneState.lastProbe + "\n" + PhoneState.lastRoute + "\n" + PhoneState.lastWatchAction
                + "\n" + PhoneState.lastCallCheck);
    }
}
