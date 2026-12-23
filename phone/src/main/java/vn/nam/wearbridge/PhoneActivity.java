package vn.nam.wearbridge;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.Switch;

public final class PhoneActivity extends Activity {
    private LinearLayout diagnosticNotice;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout box = Ui.column(this, 22);
        Ui.text(this, box, "Wear Bridge", 28);
        diagnosticNotice = new LinearLayout(this);
        diagnosticNotice.setOrientation(LinearLayout.VERTICAL);
        box.addView(diagnosticNotice, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Ui.text(this, diagnosticNotice, "Đang tạm dừng. Chế độ chỉ chẩn đoán đang bật nên không có gì đến đồng hồ.", 16);
        Ui.button(this, diagnosticNotice, "Bật chuyển thông báo", () -> {
            PhoneState.setProbeOnly(this, false);
            refresh();
        });
        Ui.text(this, box, "Nguồn thông báo", 19);
        Ui.text(this, box, "Bật nguồn cần chuyển và cấp quyền Truy cập thông báo để nhận tin trên đồng hồ.", 15);
        for (PhoneState.Source source : PhoneState.Source.values()) {
            if (source != PhoneState.Source.FIXTURE) source(box, source);
        }
        Ui.button(this, box, "Mở cài đặt Truy cập thông báo",
                () -> startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        Ui.text(this, box, "Nếu ảnh chat không đọc được, mở ảnh trên điện thoại và chọn Chia sẻ → Wear Bridge, nếu ứng dụng nguồn cung cấp Chia sẻ.", 14);
        Ui.button(this, box, "Kiểm tra và chẩn đoán", () -> startActivity(new Intent(this, TestActivity.class)));
    }

    private void source(LinearLayout box, PhoneState.Source source) {
        Switch toggle = new Switch(this);
        toggle.setText(source.label);
        toggle.setChecked(PhoneState.enabled(this, source));
        toggle.setOnCheckedChangeListener((button, checked) -> PhoneState.setEnabled(this, source, checked));
        box.addView(toggle);
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        diagnosticNotice.setVisibility(PhoneState.probeOnly(this) ? View.VISIBLE : View.GONE);
    }
}
