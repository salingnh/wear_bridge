package vn.nam.wearbridge;

import android.app.Activity;
import android.content.Intent;
import android.widget.LinearLayout;

/** The only door from the rest of the app to this feature. src/noGrant has the same class without the feature. */
final class OverlayGrant {
    static final boolean AVAILABLE = true;

    /** A part of the privacy policy. docs/privacy/index.html has it between two "overlayFromPhone" comments. */
    static String[] privacy() {
        return new String[]{"Bật quyền từ điện thoại",
                "Màn Bật quyền từ điện thoại cần quyền truy cập mạng và quyền xem trạng thái mạng. Chỉ khi bạn mở màn đó, Wear Bridge tìm đồng hồ trong mạng Wi-Fi của bạn, rồi khi bạn nhập mã và bấm nút, kết nối thẳng tới đồng hồ qua Gỡ lỗi không dây của Android. Wear Bridge không dùng hai quyền này cho việc nào khác và không kết nối tới máy chủ nào.",
                "Qua kết nối đó, Wear Bridge kiểm tra thiết bị là đồng hồ có cài Wear Bridge, bật quyền hiển thị trên ứng dụng khác cho Wear Bridge, đọc lại kết quả rồi ngắt. Địa chỉ và mã ghép nối không được lưu. Khóa kết nối chỉ nằm trong bộ nhớ tạm và mất khi bạn đóng màn. Đồng hồ giữ tên Wear Bridge trong danh sách thiết bị đã ghép nối cho đến khi bạn xóa ở đó."};
    }

    static void open(Activity activity) {
        activity.startActivity(new Intent(activity, GrantActivity.class));
    }

    static void licences(Activity activity, LinearLayout box) {
        PhoneUi.link(activity, box, "Giấy phép thư viện", () -> activity.startActivity(new Intent(activity, LicencesActivity.class)));
    }
}
