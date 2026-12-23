package vn.nam.wearbridge;

import android.app.Activity;
import android.os.Bundle;
import android.widget.LinearLayout;

/** What reading notifications means. Shown before the access settings; only a tap on "Đồng ý" leads on to them. */
public final class ConsentActivity extends Activity {
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout box = PhoneUi.screen(this, "Quyền đọc thông báo");
        PhoneUi.paragraph(this, box, "Wear Bridge đọc thông báo trên điện thoại để chuyển sang đồng hồ của bạn.");
        PhoneUi.section(this, box, "Đọc những gì");
        PhoneUi.paragraph(this, box, "Từ các ứng dụng bạn bật trong Wear Bridge:\n"
                + "• **tên người gửi hoặc người gọi**, có thể là số điện thoại\n"
                + "• **nội dung tin nhắn**\n"
                + "• **ảnh** trong thông báo và ảnh đại diện\n"
                + "• **trạng thái cuộc gọi**: đang reo hay đã kết thúc");
        PhoneUi.paragraph(this, box, "Android đưa thông báo của mọi ứng dụng cho Wear Bridge. Thông báo của ứng dụng bạn chưa bật "
                + "bị bỏ qua ngay, không được lưu hay chuyển đi.");
        PhoneUi.section(this, box, "Khi nào");
        PhoneUi.paragraph(this, box, "Bất cứ khi nào có thông báo mới, **kể cả khi Wear Bridge đang đóng**.");
        PhoneUi.section(this, box, "Chuyển đi đâu");
        PhoneUi.paragraph(this, box, "Sang đồng hồ đã ghép với điện thoại, **qua Google Play services**. Khi không có Bluetooth, "
                + "dữ liệu có thể đi qua máy chủ của Google. Wear Bridge không có máy chủ riêng.");
        PhoneUi.section(this, box, "Cách dừng");
        PhoneUi.paragraph(this, box, "Tắt từng ứng dụng trên màn chính của Wear Bridge, hoặc thu hồi quyền đọc thông báo "
                + "trong Cài đặt của Android.");
        if (PhoneState.canRead(this)) {
            PhoneUi.secondary(this, box, "Đóng", this::finish);
            return;
        }
        PhoneUi.primary(this, box, "Đồng ý", () -> {
            PhoneState.openAccessSettings(this);
            finish();
        });
        PhoneUi.secondary(this, box, "Để sau", this::finish);
    }
}
