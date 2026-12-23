package vn.nam.wearbridge;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.Toast;

/** What the accessibility service does and does not do. Only a tap on "Đồng ý" leads on to the settings. */
public final class CallerConsentActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout box = WatchUi.screen(this);
        WatchUi.heading(this, box, "Dịch vụ trợ năng");
        WatchUi.paragraph(this, box, "Wear Bridge dùng dịch vụ trợ năng chỉ để hiện **tên người gọi và tên ứng dụng** trên đầu màn hình cuộc gọi.");
        WatchUi.section(this, box, "Dịch vụ không");
        WatchUi.paragraph(this, box, "• đọc nội dung màn hình\n• nhận thao tác chạm hay phím bấm\n• bấm nút thay bạn\n• gửi dữ liệu đi");
        WatchUi.paragraph(this, box, "Tên lấy từ thông báo cuộc gọi mà điện thoại chuyển sang. Bạn có thể tắt dịch vụ trong Trợ năng bất cứ lúc nào.");
        if (CallerBannerService.switchedOn(this)) {
            WatchUi.row(this, box, "Đóng", "", this::finish);
            return;
        }
        WatchUi.action(this, box, "Đồng ý", WatchUi.MINT, () -> {
            openAccessibility(this);
            finish();
        });
        WatchUi.row(this, box, "Để sau", "", this::finish).setGravity(Gravity.CENTER);
    }

    /** Neither Watch8 nor stock Wear OS has a page for a single service, so this opens the whole list. */
    static void openAccessibility(Activity activity) {
        try {
            activity.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (ActivityNotFoundException | SecurityException refused) {
            Toast.makeText(activity, "Hãy mở Cài đặt của đồng hồ, rồi chọn Trợ năng.", Toast.LENGTH_LONG).show();
        }
    }
}
