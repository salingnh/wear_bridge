package vn.nam.wearbridge;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

public final class PhoneActivity extends Activity {
    private TextView status;
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout box = Ui.column(this, 22);
        Ui.text(this, box, "Wear Bridge", 28);
        Ui.text(this, box, "Nguồn thông báo", 19);
        Ui.text(this, box, "Bật nguồn cần chuyển, cấp quyền Truy cập thông báo rồi tắt chế độ chỉ chẩn đoán để nhận tin thật trên đồng hồ.", 15);
        for (PhoneState.Source source : PhoneState.Source.values()) {
            if (source != PhoneState.Source.FIXTURE) source(box, source);
        }
        Ui.button(this, box, "Mở cài đặt Truy cập thông báo",
                () -> startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        Switch probe = new Switch(this);
        probe.setText("Chỉ chẩn đoán, không chuyển tin thật");
        probe.setChecked(PhoneState.probeOnly(this));
        probe.setOnCheckedChangeListener((b, checked) ->
                PhoneState.config(this).edit().putBoolean("probe_only", checked).apply());
        box.addView(probe);
        Switch telecom = new Switch(this);
        telecom.setText("Thử cuộc gọi Messenger qua Telecom (Wear Bridge)");
        telecom.setChecked(PhoneState.config(this).getBoolean(PhoneState.MESSENGER_TELECOM, false));
        telecom.setOnCheckedChangeListener((button, checked) ->
                PhoneState.config(this).edit().putBoolean(PhoneState.MESSENGER_TELECOM, checked).apply());
        box.addView(telecom);
        status = Ui.text(this, box, "", 15);
        Ui.button(this, box, "Làm mới trạng thái", this::refresh);
        Ui.button(this, box, "Kiểm tra đồng hồ ở gần", () -> PhoneState.nodes(this, nodes -> {
            long count = nodes.stream().filter(x -> x.isNearby()).count();
            PhoneState.lastRoute = "Số đồng hồ gần có app: " + count + ". Cần đúng 1 để gửi.";
            refresh();
        }, () -> { PhoneState.lastRoute = "Không có kết nối Data Layer."; refresh(); }));
        NotificationFixture.addControls(this, box);
        Ui.text(this, box, "Nếu ảnh chat không đọc được, mở ảnh trên điện thoại và chọn Chia sẻ → Wear Bridge, nếu ứng dụng nguồn cung cấp Chia sẻ.", 14);
    }
    private void source(LinearLayout box, PhoneState.Source source) {
        Switch toggle = new Switch(this);
        toggle.setText(source.label);
        toggle.setChecked(PhoneState.enabled(this, source));
        toggle.setOnCheckedChangeListener((b, checked) -> PhoneState.config(this).edit().putBoolean(source.packages[0], checked).apply());
        box.addView(toggle);
    }
    @Override protected void onResume() { super.onResume(); refresh(); }
    private void refresh() {
        if (status == null) return;
        NotificationManager nm = getSystemService(NotificationManager.class);
        boolean allowed = nm.isNotificationListenerAccessGranted(new ComponentName(this, BridgeListener.class));
        status.setText("Quyền đọc: " + (allowed ? "đã bật" : "chưa bật") + "\n"
                + PhoneState.lastProbe + "\n" + PhoneState.lastRoute + "\n" + PhoneState.lastWatchAction + "\n"
                + PhoneState.lastCallCheck + "\n" + PhoneState.lastTelecom + "\n" + PhoneState.lastTelecomCaller);
    }
}
