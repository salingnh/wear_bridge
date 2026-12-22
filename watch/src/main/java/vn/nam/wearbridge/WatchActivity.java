package vn.nam.wearbridge;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.pm.PackageManager;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Switch;
import java.util.UUID;
import org.json.JSONException;

public final class WatchActivity extends Activity {
    private TextView status;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        WatchReceiver.channels(this);
        LinearLayout box = Ui.column(this, 23);
        Ui.text(this, box, "Wear Bridge", 19);
        status = Ui.text(this, box, "", 14);
        Ui.button(this, box, "Cho phép thông báo", () -> {
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 3);
            else refresh();
        });
        Switch priority = new Switch(this);
        priority.setText("Ưu tiên tin nhắn");
        priority.setMinHeight(Ui.px(this, 48));
        priority.setChecked(WatchReceiver.priorityMessages(this));
        priority.setOnCheckedChangeListener((button, checked) -> WatchReceiver.setPriorityMessages(this, checked));
        box.addView(priority);
        Ui.button(this, box, "Làm mới", this::refresh);
        Ui.text(this, box, "Gửi một tin giả từ Wear Bridge trên điện thoại để thử.", 13);
        if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            Ui.button(this, box, "Thử ảnh trên đồng hồ", this::showLocalPreview);
        }
    }
    private void showLocalPreview() {
        Packet sample = new Packet("msg", UUID.randomUUID().toString(), "Kiểm thử đồng hồ",
                "Minh · Liên hệ thử", "Ảnh kiểm thử trên đồng hồ", System.currentTimeMillis(), DemoImage.jpeg());
        try {
            WatchReceiver.show(this, "local_test", sample.encode());
            refresh();
        } catch (JSONException e) {
            status.setText("Không thể đóng gói ảnh thử.");
        }
    }
    @Override protected void onResume() { super.onResume(); refresh(); }
    @Override public void onRequestPermissionsResult(int r, String[] p, int[] g) {
        super.onRequestPermissionsResult(r,p,g);
        refresh();
    }
    private void refresh() {
        if (status == null) return;
        boolean allowed = getSystemService(NotificationManager.class).areNotificationsEnabled();
        status.setText((allowed ? "Thông báo: đã bật" : "Thông báo: chưa bật") + "\n" + WatchReceiver.last);
    }
}
