package vn.nam.wearbridge;

import android.app.Activity;
import android.app.NotificationManager;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shows what the watch last received, and posts sample cards in debug builds. */
public final class TestActivity extends Activity {
    private TextView status;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout box = WatchUi.screen(this);
        WatchUi.heading(this, box, "Kiểm tra và chẩn đoán");
        status = WatchUi.label(this, box, "", 14, true);
        WatchUi.row(this, box, "Làm mới", "", this::refresh);
        CardFixture.addControls(this, box, this::refresh);
        WatchUi.label(this, box, "Để thử cả đường truyền, gửi một tin giả từ Wear Bridge bản thử nghiệm trên điện thoại.", 13, true);
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        boolean allowed = getSystemService(NotificationManager.class).areNotificationsEnabled();
        status.setText((allowed ? "Thông báo: đã bật" : "Thông báo: chưa bật") + "\n" + WatchReceiver.last);
    }
}
