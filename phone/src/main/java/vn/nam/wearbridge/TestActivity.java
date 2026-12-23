package vn.nam.wearbridge;

import android.app.Activity;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Everything used to find a fault: what was last read, sent and received, and test data in debug builds. */
public final class TestActivity extends Activity {
    private TextView status;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout box = PhoneUi.screen(this, "Kiểm tra và chẩn đoán");
        PhoneUi.section(this, box, "Lần gần nhất");
        LinearLayout last = PhoneUi.card(this, box);
        PhoneUi.padded(this, last);
        status = PhoneUi.text(this, last, "", 15, R.color.text);
        PhoneUi.secondary(this, box, "Làm mới trạng thái", this::refresh);
        PhoneUi.secondary(this, box, "Kiểm tra đồng hồ ở gần", () -> PhoneState.nodes(this, nodes -> {
            long count = nodes.stream().filter(node -> node.isNearby()).count();
            PhoneState.lastRoute = "Số đồng hồ gần có app: " + count + ". Cần đúng 1 để gửi.";
            refresh();
        }, () -> {
            PhoneState.lastRoute = "Không có kết nối Data Layer.";
            refresh();
        }));
        PhoneUi.secondary(this, box, "Mở cài đặt quyền đọc thông báo", () -> PhoneState.openAccessSettings(this));
        PhoneUi.section(this, box, "Chế độ");
        PhoneUi.toggle(this, PhoneUi.card(this, box), "Chỉ chẩn đoán, không chuyển tin thật", PhoneState.probeOnly(this),
                (button, checked) -> PhoneState.setProbeOnly(this, checked));
        NotificationFixture.addControls(this, box);
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        status.setText("Quyền đọc: " + (PhoneState.canRead(this) ? "đã bật" : "chưa bật") + "\n"
                + PhoneState.lastProbe + "\n" + PhoneState.lastRoute + "\n" + PhoneState.lastWatchAction
                + "\n" + PhoneState.lastCallCheck);
    }
}
